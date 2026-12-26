package portalmaranata.dados

import org.json.JSONArray
import org.json.JSONObject

/**
 * Descreve só o FORMATO das respostas (nomes de campos e tipos), nunca os valores.
 * Serve para completar a integração sem ninguém precisar entregar senha ou dado de membro.
 */
object RelatorioIntegracao {
    private val CAMPO = Regex("^[A-Za-z_][A-Za-z0-9_]{0,40}$")

    fun formato(v: Any?, nivel: Int = 0): String = when {
        v == null || v == JSONObject.NULL -> "nulo"
        nivel > 5 -> "…"
        v is JSONArray -> if (v.length() == 0) "lista vazia" else "lista de ${formato(v.opt(0), nivel + 1)}"
        v is JSONObject -> v.keys().asSequence().toList().sorted().joinToString(", ", "{", "}") { k ->
            if (CAMPO.matches(k)) "$k: ${formato(v.opt(k), nivel + 1)}" else "campo não exibido"
        }
        v is Boolean -> "sim/não"
        v is Number -> "número"
        else -> "texto"
    }

    suspend fun gerar(repo: Repositorio): String = buildString {
        appendLine("Relatório de integração - Portal Maranata")
        appendLine("Contém só nomes de campos. Nenhum nome, documento, contato ou senha.\n")
        suspend fun consultar(rotulo: String, caminho: String): Any? = try {
            repo.cliente.bruto(caminho).also { appendLine("[ok] $rotulo\n     ${formato(it)}\n") }
        } catch (e: ErroPortal) {
            appendLine("[${if (e.status == 0) "falha" else e.status}] $rotulo\n"); null
        }
        consultar("/meus-modulos", "/meus-modulos")
        runCatching { repo.modulos() }.getOrNull()?.forEach { appendLine("     módulo ${it.id}: ${it.nome} (versão ${it.versao})") }
        appendLine()
        consultar("/secretaria/cexterior/mensagem", "/secretaria/cexterior/mensagem")
        consultar("/grupostrab/noticias/semente-preciosa-ultimasnoticias", "/grupostrab/noticias/semente-preciosa-ultimasnoticias")
        consultar("/sgi/sgi-acessos", "/sgi/sgi-acessos")
        val acessos = runCatching { repo.acessos() }.getOrDefault(emptyList()).distinctBy { it.nivel }
        for (a in acessos) {
            val n = a.nivel; val id = ClientePortal.parametro(a.id)
            val info = if (n == NivelIgreja.GRUPO) "grupo-info" else "info"
            consultar("/sgi/${n.caminho}/{id}/$info", "/sgi/${n.caminho}/$id/$info")
            for (r in listOf("rapi-censo", "rapi-funcoes", "rapi-secretarios"))
                consultar("/sgi/$r/${n.codigo}/{id}", "/sgi/$r/${n.codigo}/$id")
            if (n == NivelIgreja.IGREJA) for (r in listOf("grupos", "pastores-ungidos", "responsaveis-ga?Filtro="))
                consultar("/sgi/igreja/{id}/$r", "/sgi/igreja/$id/$r")
        }
        val grupo = acessos.firstOrNull { it.nivel == NivelIgreja.GRUPO }?.id
            ?: acessos.firstOrNull { it.nivel == NivelIgreja.IGREJA }
                ?.let { a -> runCatching { repo.grupos(a.id) }.getOrNull()?.firstOrNull()?.id }
        if (!grupo.isNullOrEmpty()) {
            val g = ClientePortal.parametro(grupo)
            consultar("/sgi/grupoassistencia/{id}/listagem", "/sgi/grupoassistencia/$g/listagem")
            val m = runCatching { repo.membros(grupo) }.getOrNull()?.firstOrNull()?.id?.ifEmpty { null }?.let(ClientePortal::parametro)
            if (m != null) {
                consultar("/sgi/grupoassistencia/{id}/membro/{id}", "/sgi/grupoassistencia/$g/membro/$m")
                consultar("/sgi/grupoassistencia/{id}/funcao/{id}", "/sgi/grupoassistencia/$g/funcao/$m")
                consultar("/sgi/membro/{id}/seminarios/{id}", "/sgi/membro/$g/seminarios/$m")
            }
        }
    }
}
