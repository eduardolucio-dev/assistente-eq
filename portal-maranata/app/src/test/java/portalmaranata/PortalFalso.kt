package portalmaranata

import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import portalmaranata.dados.ClientePortal

/** Imita a API do portal com dados inventados. Nada aqui vem de pessoas reais. */
class PortalFalso : AutoCloseable {
    private val servidor = MockWebServer()
    val pedidos = CopyOnWriteArrayList<RecordedRequest>()
    val respostas = HashMap<String, MockResponse>()
    val cliente: ClientePortal

    init {
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                pedidos += request
                val caminho = request.url.encodedPath
                return respostas[caminho] ?: MockResponse(404)
            }
        }
        servidor.start()
        cliente = ClientePortal("http://localhost:${servidor.port}")
        json("/entrar", """{"accessToken":"$TOKEN","nomeReduzido":"João Exemplo","id":1}""")
        json("/meus-modulos", """[{"moduloId":2,"nome":"SGI","descricao":"Gestão de igrejas","versao":2,"pendenteId":0},
            {"moduloId":5,"nome":"Circulares","descricao":"Circulares e avisos","versao":1,"pendenteId":0},
            {"moduloId":22,"nome":"Patrimônio","descricao":"Inventário da igreja","versao":2,"pendenteId":9}]""")
        json("/secretaria/cexterior/mensagem", """[{"id":1,"titulo":"Seminário de obreiros","conteudo":"<p>Será realizado no <b>Maanaim</b>.</p><script>alert(1)</script>","tipoMensagemId":2,"criadoEm":"2026-12-20T10:00:00","ativo":"1"},
            {"id":2,"titulo":"Reunião mensal","conteudo":"<p>Pauta: agenda de janeiro.</p>","tipoMensagemId":1,"dataHoraReuniao":"2026-12-28T19:30:00","ativo":"1"},
            {"id":3,"titulo":"Inativo","conteudo":"","tipoMensagemId":2,"ativo":"0"}]""")
        json("/grupostrab/noticias/semente-preciosa-ultimasnoticias", """[{"id":7,"titulo":"Material novo disponível","conteudo":"<p>Veja o <a href='https://exemplo.org/x'>material</a>.</p>","publicarEm":"2026-12-22T00:00:00"}]""")
        json("/sgi/sgi-acessos", """[{"nivel":4,"nivelId":10,"nomeNivel":"Igreja Bairro Exemplo"},{"nivel":5,"nivelId":77,"nomeNivel":"Grupo Betel"},{"nivel":0,"nivelId":0,"nomeNivel":"Admin"}]""")
        json("/sgi/igreja/10/info", """{"nome":"Igreja Bairro Exemplo","endereco":"Rua Um, 100","bairro":"Centro","cidade":"Cidade","igrejaUF":"BA","pastor":"Pr. Exemplo"}""")
        json("/sgi/rapi-censo/4/10", """[{"categoria":"Adultos","membros":80,"visitantes":5,"total":85},{"categoria":"Total","membros":80,"visitantes":5,"total":85,"isTotal":true}]""")
        json("/sgi/rapi-funcoes/4/10", """[{"funcaoObreiro":"Diácono","total":6}]""")
        json("/sgi/igreja/10/grupos", """[{"grupoId":77,"nome":"Grupo Betel","responsavel":"Maria Modelo"},{"grupoId":78,"nome":"Grupo Hebrom","responsavel":"José Amostra"}]""")
        json("/sgi/igreja/10/responsaveis-ga", """[{"id":501,"nome":"Maria Modelo"},{"id":502,"nome":"José Amostra"}]""")
        json("/sgi/grupoassistencia/77/listagem", """[{"id":900,"nome":"Pedro Fictício","cpf":"12345678901","nomeSituacao":"Ativo","nomeCategoria":"Adulto"},{"id":901,"nome":"Ana Fictícia","cpf":"","nomeSituacao":"Ativo","nomeCategoria":"Jovem"}]""")
        json("/sgi/grupoassistencia/77/membro/900", """{"nome":"Pedro Fictício","cpf":"12345678901","rg":"1234567","celular":"(27) 90000-0000","email":"pedro@exemplo.org","categoria":"Adulto","situacao":"Ativo","dataNascimento":"1980-05-01T00:00:00","tipoSanguineo":"O+"}""")
        json("/sgi/grupoassistencia/77/funcao/900", """[{"funcao":"Diácono","igreja":"Bairro Exemplo","dataLevantamento":"2015-01-10T00:00:00","dataBaixa":null}]""")
        json("/sgi/membro/77/seminarios/900", "[]")
        for (c in listOf("/sgi/igreja/novo-grupo/4/10", "/sgi/igreja/10/baixa-ga", "/sgi/igreja/10/atualiza-resp-ga")) json(c, """{"mensagem":"Feito"}""")
    }

    fun json(caminho: String, corpo: String, status: Int = 200) {
        respostas[caminho] = MockResponse.Builder().code(status).addHeader("Content-Type", "application/json").body(corpo).build()
    }

    override fun close() = servidor.close()

    companion object { const val TOKEN = "token.de.teste" }
}
