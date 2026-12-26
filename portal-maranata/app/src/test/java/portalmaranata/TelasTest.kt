package portalmaranata

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import portalmaranata.ui.*

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "pt-rBR-w400dp-h860dp-xhdpi")
class TelasTest {
    @get:Rule val tela = createComposeRule()
    private val portal = PortalFalso()
    private var compartilhado = ""
    private var autenticacoes = 0
    private lateinit var vm: PortalViewModel
    @After fun fim() = portal.close()

    private fun iniciar() {
        vm = PortalViewModel(ApplicationProvider.getApplicationContext(), portal.cliente)
        val acoes = Acoes({ _, _, ok -> autenticacoes++; ok() }, { _, t -> compartilhado = t }, {}, {}, {}, {})
        tela.setContent { TemaPortal { Raiz(vm, acoes) } }
    }

    private fun esperar(texto: String) = tela.waitUntilAtLeastOneExists(hasText(texto, substring = true), 15_000)

    private fun entrar() {
        iniciar()
        foto("1-entrar")
        tela.onNodeWithText("E-mail").performTextInput("irmao@exemplo.org")
        tela.onNodeWithText("Senha").performTextInput("s3nha")
        tela.onNodeWithText("Entrar").performClick()
        esperar("Seminário de obreiros")
    }

    private fun foto(nome: String) {
        val pasta = File("build/telas").apply { mkdirs() }
        tela.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().let { b -> File(pasta, "$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Test fun `comunicados separam abrem e compartilham`() {
        entrar()
        foto("2-comunicados")
        tela.onAllNodesWithText("Reuniões").onFirst().performClick()
        tela.onNodeWithText("Seminário de obreiros").assertDoesNotExist()
        tela.onNodeWithText("Todos").performClick()
        tela.onNodeWithText("Seminário de obreiros").performClick()
        esperar("Será realizado no Maanaim")
        foto("3-comunicado")
        tela.onNodeWithContentDescription("Compartilhar").performClick()
        assertTrue(compartilhado.contains("Seminário de obreiros") && compartilhado.contains("Maanaim"))
        assertFalse(compartilhado.contains("alert"))
        tela.onNodeWithContentDescription("Voltar").performClick()
        assertTrue("ce-1" in vm.lidos)
    }

    @Test fun `painel dos secretarios abre primeiro em comunicados`() {
        portal.json("/meus-modulos", """[{"moduloId":28,"nome":"Apoio Secretaria","versao":2,"pendenteId":0},{"moduloId":6,"nome":"Secretários","versao":1,"pendenteId":0}]""")
        portal.json("/obter-url-v1", """{"url":"https://portal.presbiterio.org.br/secretarios/painel"}""")
        iniciar()
        tela.onNodeWithText("E-mail").performTextInput("irmao@exemplo.org")
        tela.onNodeWithText("Senha").performTextInput("s3nha")
        tela.onNodeWithText("Entrar").performClick()
        esperar("Compartilhar texto")
        tela.onNodeWithText("Secretários").assertIsSelected()
        assertEquals("6", portal.pedidos.first { it.url.encodedPath == "/obter-url-v1" }.url.queryParameter("ModuloId"))
        foto("13-secretarios")
        tela.onNodeWithText("Todos").performClick()
        esperar("Seminário de obreiros")
        tela.onNodeWithText("Compartilhar texto").assertDoesNotExist()
        assertEquals("linha 1\nlinha \"2\"", textoDoScript("\"linha 1\\nlinha \\\"2\\\"\""))
        assertEquals("", textoDoScript("null"))
    }

    @Test fun `gestao da igreja grupos e membros`() {
        entrar()
        tela.onNodeWithText("Igreja").performClick()
        esperar("Igreja Bairro Exemplo")
        foto("4-igreja")
        tela.onNodeWithText("Igreja Bairro Exemplo").performClick()
        esperar("Adultos"); esperar("Diácono")
        foto("5-resumo")
        tela.onNodeWithText("Grupos").performClick()
        esperar("Grupo Hebrom")
        foto("6-grupos")
        tela.onAllNodesWithText("Desativar").onFirst().performClick()
        esperar("não consegue desfazer")
        val antes = portal.pedidos.size
        tela.onNodeWithText("Cancelar").performClick()
        assertEquals("cancelar não envia nada", antes, portal.pedidos.size)
        tela.onNodeWithText("Grupo Betel").performTouchInput { click(topCenter + androidx.compose.ui.geometry.Offset(0f, 30f)) }
        esperar("Pedro Fictício")
        foto("7-membros")
        tela.onNodeWithText("Pedro Fictício").performClick()
        esperar("***.456.789-**")
        foto("8-membro")
        tela.onNodeWithText("123", substring = true).assertDoesNotExist()
    }

    @Test fun `criar grupo exige nome e responsavel`() {
        entrar()
        tela.onNodeWithText("Igreja").performClick()
        esperar("Igreja Bairro Exemplo")
        tela.onNodeWithText("Igreja Bairro Exemplo").performClick()
        tela.onNodeWithText("Grupos").performClick()
        esperar("Novo grupo de assistência")
        tela.onNodeWithText("Novo grupo de assistência").performClick()
        esperar("José Amostra")
        tela.onNodeWithText("Salvar").assertIsNotEnabled()
        foto("12-novo-grupo")
        tela.onNodeWithText("Nome do grupo").performTextInput("Grupo Siló")
        tela.onNodeWithText("Maria Modelo").performClick()
        tela.onNodeWithText("Salvar").performClick()
        esperar("Feito")
        assertTrue(portal.pedidos.any { it.url.encodedPath == "/sgi/igreja/novo-grupo/4/10" })
    }

    @Test fun `sessao vencida volta para a entrada e apaga tudo`() {
        entrar()
        portal.json("/meus-modulos", "{}", 401)
        tela.onNodeWithContentDescription("Atualizar").performClick()
        esperar("Sua sessão expirou")
        assertNull(vm.cliente.sessao)
        assertEquals(Fase.ENTRAR, vm.fase)
    }

    @Test fun `bloquear tira a sessao da memoria`() {
        entrar()
        tela.onNodeWithContentDescription("Bloquear").performClick()
        esperar("Entrar no portal")
        assertNull(vm.cliente.sessao)
        tela.onNodeWithText("Seminário de obreiros").assertDoesNotExist()
    }

    @Test fun `modulos e seguranca`() {
        entrar()
        tela.onNodeWithText("Módulos").performClick()
        esperar("Acesso aguardando liberação")
        foto("9-modulos")
        tela.onNodeWithText("Segurança deste aparelho").performClick()
        esperar("Bloqueio de tela".takeIf { vm.cofre.aparelhoTemBloqueio() } ?: "Sem bloqueio de tela")
        foto("10-seguranca")
    }

    @Test @Config(qualifiers = "+night") fun `modo escuro`() { entrar(); foto("11-escuro") }
}
