package portalmaranata.dados

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import portalmaranata.dados.ClientePortal.Companion.parametro
import portalmaranata.seguranca.Dominios

data class ResultadoComunicados(val itens: List<Comunicado>, val semAcesso: List<String>, val falhas: List<String>)

class Repositorio(val cliente: ClientePortal) {

    suspend fun modulos(): List<Modulo> = cliente.lista("/meus-modulos").map(Modulo::de).filter { it.nome.isNotEmpty() }

    /** Cada fonte falha sozinha: ficar sem acesso a uma não esconde as outras. */
    suspend fun comunicados(): ResultadoComunicados = coroutineScope {
        val fontes = listOf(
            Triple("Comissão do Exterior", "/secretaria/cexterior/mensagem", Comunicado::daMensagem),
            Triple("Semente Preciosa", "/grupostrab/noticias/semente-preciosa-ultimasnoticias", Comunicado::daNoticia),
        )
        val semAcesso = mutableListOf<String>()
        val falhas = mutableListOf<String>()
        val itens = fontes.map { (nome, caminho, ler) ->
            async {
                nome to try {
                    Result.success(cliente.lista(caminho).filter { it.texto("ativo") !in setOf("0", "false") }.map(ler))
                } catch (e: SessaoExpirada) {
                    // Estas APIs também usam 401 para "sem acesso ao módulo"; a sessão é conferida abaixo.
                    Result.failure(e)
                } catch (e: ErroPortal) {
                    Result.failure(e)
                }
            }
        }.awaitAll().flatMap { (nome, r) ->
            r.getOrElse { e ->
                if ((e as ErroPortal).status in setOf(401, 403, 404)) semAcesso += nome else falhas += "$nome: ${e.message}"
                emptyList()
            }
        }
        if (semAcesso.size == fontes.size) modulos() // lança SessaoExpirada se o problema for a sessão
        ResultadoComunicados(
            itens.filter { it.titulo.isNotEmpty() || it.html.isNotEmpty() }.sortedByDescending { it.data }, semAcesso, falhas,
        )
    }

    suspend fun acessos(): List<Acesso> = try {
        cliente.lista("/sgi/sgi-acessos").mapNotNull(Acesso::de).sortedBy { it.nivel.codigo }
    } catch (e: ErroPortal) {
        if (e.status == 404) throw SemPermissao() else throw e
    }

    suspend fun info(a: Acesso): JSONObject =
        cliente.objeto("/sgi/${a.nivel.caminho}/${parametro(a.id)}/" + if (a.nivel == NivelIgreja.GRUPO) "grupo-info" else "info")

    suspend fun censo(a: Acesso) = cliente.lista("/sgi/rapi-censo/${a.nivel.codigo}/${parametro(a.id)}")
        .map { LinhaCenso(it.texto("categoria"), it.texto("membros"), it.texto("visitantes"), it.texto("total")) }

    suspend fun obreiros(a: Acesso) = cliente.lista("/sgi/rapi-funcoes/${a.nivel.codigo}/${parametro(a.id)}")
        .map { Contagem(it.texto("funcaoObreiro"), it.texto("total")) }

    suspend fun secretarios(a: Acesso) = cliente.lista("/sgi/rapi-secretarios/${a.nivel.codigo}/${parametro(a.id)}").map(::pessoa)

    suspend fun pastores(igreja: String) = cliente.lista("/sgi/igreja/${parametro(igreja)}/pastores-ungidos")
        .map { Pessoa(it.texto("obreiroId", "id"), it.texto("nomeObreiro", "nome"), it.texto("descricaoFuncao"), it.texto("email")) }

    suspend fun buscarMembros(a: Acesso, filtro: String) =
        cliente.lista("/sgi/${a.nivel.caminho}/${parametro(a.id)}/listagemgeral?Filtro=${parametro(filtro)}").map {
            Pessoa(it.texto("id"), it.texto("nome"), listOf(it.texto("igreja"), it.texto("polo"), it.texto("area"))
                .filter(String::isNotEmpty).joinToString(" · "), "")
        }

    suspend fun grupos(igreja: String) = cliente.lista("/sgi/igreja/${parametro(igreja)}/grupos")
        .map { Grupo(it.texto("grupoId", "id"), it.texto("nome"), it.texto("responsavel")) }

    suspend fun possiveisResponsaveis(igreja: String, filtro: String) =
        cliente.lista("/sgi/igreja/${parametro(igreja)}/responsaveis-ga?Filtro=${parametro(filtro)}").map(::pessoa)

    suspend fun criarGrupo(igreja: String, nome: String, responsavel: String) = cliente.enviar(
        "/sgi/igreja/novo-grupo/4/${parametro(igreja)}",
        JSONObject().put("descricao", nome.trim()).put("igrejaId", igreja).put("responsavelId", numero(responsavel)),
    )

    suspend fun trocarResponsavel(igreja: String, grupo: String, responsavel: String) = cliente.enviar(
        "/sgi/igreja/${parametro(igreja)}/atualiza-resp-ga?GrupoAssistenciaId=${parametro(grupo)}",
        JSONObject().put("responsavelId", numero(responsavel)),
    )

    suspend fun baixarGrupo(igreja: String, grupo: String) =
        cliente.enviar("/sgi/igreja/${parametro(igreja)}/baixa-ga?GrupoAssistenciaId=${parametro(grupo)}", JSONObject())

    suspend fun membros(grupo: String) = cliente.lista("/sgi/grupoassistencia/${parametro(grupo)}/listagem").map {
        Membro(it.texto("id", "membroId"), it.texto("nome"), it.texto("nomeSituacao"), it.texto("nomeCategoria"), data(it.texto("dataNascimento")))
    }.sortedBy { it.nome }

    suspend fun membro(grupo: String, membro: String) =
        cliente.objeto("/sgi/grupoassistencia/${parametro(grupo)}/membro/${parametro(membro)}")

    suspend fun funcoes(grupo: String, membro: String) =
        cliente.lista("/sgi/grupoassistencia/${parametro(grupo)}/funcao/${parametro(membro)}").map {
            Funcao(it.texto("funcao"), it.texto("igreja"), data(it.texto("dataLevantamento")).dia(), data(it.texto("dataBaixa")).dia())
        }

    suspend fun seminarios(grupo: String, membro: String) =
        cliente.lista("/sgi/membro/${parametro(grupo)}/seminarios/${parametro(membro)}").map {
            Seminario(data(it.texto("dataInicio")).dia(), it.texto("local"), it.texto("classe"))
        }

    /** Endereço para abrir um módulo no navegador interno; recusa qualquer destino fora do domínio da igreja. */
    suspend fun enderecoDoModulo(m: Modulo): String {
        val rota = Modulo.rotasV2[m.id]
        val url = when {
            m.versao == 1 -> cliente.objeto("/obter-url-v1?ModuloId=${m.id}").texto("url")
            rota != null -> "${Dominios.ORIGEM_PORTAL}/v2$rota"
            m.v2Ativo && m.urlV2.isNotEmpty() -> "${Dominios.ORIGEM_PORTAL}/v2/${m.urlV2.trimStart('/')}"
            else -> throw ErroPortal("Este módulo ainda está em desenvolvimento no portal.")
        }
        if (!Dominios.paginaPermitida(url)) throw ErroPortal("O portal indicou um endereço fora do domínio da igreja. O acesso foi bloqueado.")
        return url
    }

    private fun pessoa(o: JSONObject) = Pessoa(
        o.texto("id", "usuarioId"), o.texto("nome", "nomeObreiro"), o.texto("nomeNivel", "estado"), o.texto("email"),
    )

    /** O site envia o identificador como número quando ele é numérico. */
    private fun numero(id: String): Any = id.toLongOrNull() ?: id
}
