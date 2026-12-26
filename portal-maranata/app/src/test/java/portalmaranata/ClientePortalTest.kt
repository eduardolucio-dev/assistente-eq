package portalmaranata

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import portalmaranata.dados.*

@RunWith(RobolectricTestRunner::class)
class ClientePortalTest {
    private val portal = PortalFalso()
    private val c = portal.cliente
    private val repo = Repositorio(c)
    @After fun fim() = portal.close()

    private fun entrar() = runBlocking { c.entrar(" irmao@exemplo.org ", "s3nh@", false) }
    private inline fun <reified T : Throwable> falha(crossinline b: suspend () -> Unit): T =
        assertThrows(T::class.java) { runBlocking { b() } }

    @Test fun `entrar envia os campos que o portal espera`() {
        val s = entrar()
        val p = portal.pedidos.single()
        val corpo = JSONObject(p.body!!.utf8())
        assertEquals("POST", p.method)
        assertEquals(setOf("email", "senha", "atualizarTermo"), corpo.keys().asSequence().toSet())
        assertEquals("irmao@exemplo.org", corpo.getString("email"))
        assertNull(p.headers["Authorization"])
        assertEquals("João Exemplo", s.nome)
        assertFalse("sessão não pode vazar em texto", s.toString().contains(PortalFalso.TOKEN))
    }

    @Test fun `erros de entrada sao distinguidos`() {
        portal.json("/entrar", """{"success":false,"errors":["x"]}""", 401)
        assertFalse(falha<ErroPortal> { c.entrar("a", "b", false) } is SessaoExpirada)
        portal.json("/entrar", "{}", 403)
        falha<TermoPendente> { c.entrar("a", "b", false) }
        portal.json("/entrar", """{"errors":["Conta bloqueada"]}""", 400)
        assertEquals("Conta bloqueada", falha<ErroPortal> { c.entrar("a", "b", false) }.message)
        portal.json("/entrar", """{"accessToken":"abc\r\nX-Injetado: 1"}""")
        falha<ErroPortal> { c.entrar("a", "b", false) }
        assertNull(c.sessao)
    }

    @Test fun `sessao vai no cabecalho e nunca segue redirecionamento`() {
        entrar()
        runBlocking { repo.modulos() }
        assertEquals("Bearer ${PortalFalso.TOKEN}", portal.pedidos.last().headers["Authorization"])
        PortalFalso().use { golpe ->
            portal.respostas["/meus-modulos"] = MockResponse.Builder().code(302).addHeader("Location", "http://127.0.0.1:1/roubo").build()
            falha<ErroPortal> { repo.modulos() }
            assertTrue(golpe.pedidos.isEmpty())
        }
        val antes = portal.pedidos.size
        portal.respostas["/meus-modulos"] = MockResponse.Builder().code(302).addHeader("Location", "/sgi/sgi-acessos").build()
        falha<ErroPortal> { repo.modulos() }
        assertEquals("só o pedido original", antes + 1, portal.pedidos.size)
    }

    @Test fun `sem sessao nada e pedido`() {
        falha<SessaoExpirada> { repo.modulos() }
        assertTrue(portal.pedidos.isEmpty())
    }

    @Test fun `resposta gigante e cortada`() {
        entrar()
        portal.json("/meus-modulos", "[\"" + "a".repeat(11 * 1024 * 1024) + "\"]")
        falha<ErroPortal> { repo.modulos() }
    }

    @Test fun `comunicados sao separados e uma fonte sem acesso nao esconde a outra`() {
        entrar()
        val r = runBlocking { repo.comunicados() }
        assertEquals(listOf(Categoria.REUNIAO, Categoria.NOTICIA, Categoria.COMUNICADO), r.itens.map { it.categoria })
        assertFalse(r.itens.any { it.titulo == "Inativo" })
        portal.json("/secretaria/cexterior/mensagem", "{}", 401)
        val r2 = runBlocking { repo.comunicados() }
        assertEquals(listOf("Comissão do Exterior"), r2.semAcesso)
        assertEquals(1, r2.itens.size)
        portal.json("/grupostrab/noticias/semente-preciosa-ultimasnoticias", "{}", 401)
        assertTrue(runBlocking { repo.comunicados() }.itens.isEmpty())
        portal.json("/meus-modulos", "{}", 401)
        falha<SessaoExpirada> { repo.comunicados() }
    }

    @Test fun `gestao de grupos usa os enderecos do portal`() {
        entrar()
        runBlocking {
            assertEquals(listOf("10", "77"), repo.acessos().map { it.id })
            assertEquals("77", repo.grupos("10").first().id)
            assertEquals("Feito", repo.criarGrupo("10", " Grupo Novo ", "501"))
        }
        var p = portal.pedidos.last()
        assertEquals("/sgi/igreja/novo-grupo/4/10", p.url.encodedPath)
        JSONObject(p.body!!.utf8()).let { assertEquals("Grupo Novo", it.getString("descricao")); assertEquals(501, it.getInt("responsavelId")) }
        runBlocking { repo.trocarResponsavel("10", "77", "502") }
        p = portal.pedidos.last()
        assertEquals("/sgi/igreja/10/atualiza-resp-ga", p.url.encodedPath)
        assertEquals("77", p.url.queryParameter("GrupoAssistenciaId"))
        runBlocking { repo.baixarGrupo("10", "77") }
        assertEquals("/sgi/igreja/10/baixa-ga", portal.pedidos.last().url.encodedPath)
    }

    @Test fun `identificador hostil nao muda o endereco`() {
        entrar()
        falha<ErroPortal> { repo.membros("77/../../admin?x=") }
        assertEquals("/sgi/grupoassistencia/77%2F..%2F..%2Fadmin%3Fx%3D/listagem", portal.pedidos.last().url.encodedPath)
    }

    @Test fun `modulo so abre no dominio da igreja`() {
        entrar()
        val m = runBlocking { repo.modulos() }.first { it.id == 5 }
        assertTrue(m.pareceComunicado)
        portal.json("/obter-url-v1", """{"url":"https://portal.presbiterio.org.br/entrada?x=1"}""")
        assertEquals("https://portal.presbiterio.org.br/entrada?x=1", runBlocking { repo.enderecoDoModulo(m) })
        portal.json("/obter-url-v1", """{"url":"https://presbiterio.org.br.golpe.com/"}""")
        falha<ErroPortal> { repo.enderecoDoModulo(m) }
    }

    @Test fun `relatorio de integracao nao contem nenhum dado`() {
        entrar()
        val r = runBlocking { RelatorioIntegracao.gerar(repo) }
        assertTrue(r.contains("cpf: texto"))
        for (dado in listOf("Pedro", "Maria", "12345678901", "90000", "pedro@", "Betel", "Exemplo", PortalFalso.TOKEN, "/77/", "/900"))
            assertFalse(dado, r.contains(dado))
    }

    @Test fun `datas do portal sao lidas`() {
        assertEquals("20/12/2026 às 10:00", data("2026-12-20T10:00:00").diaHora())
        assertEquals("20/12/2026", data("2026-12-20").dia())
        assertNull(data("sem data"))
    }
}
