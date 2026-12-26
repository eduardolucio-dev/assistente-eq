package portalmaranata

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import portalmaranata.ui.*

/** O painel que abre em Comunicados, com o WebView do Android e a página pública de entrada do portal. */
@RunWith(AndroidJUnit4::class)
class PainelTest {
    private fun acharWeb(v: View): WebView? = v as? WebView
        ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { acharWeb(g.getChildAt(it)) } }

    private fun perguntar(cena: ActivityScenario<MainActivity>, script: String): String {
        var r: String? = null
        val pronto = CountDownLatch(1)
        cena.onActivity { a ->
            val web = acharWeb(a.window.decorView)
            if (web == null) pronto.countDown() else web.evaluateJavascript(script) { r = it; pronto.countDown() }
        }
        pronto.await(20, TimeUnit.SECONDS)
        return textoDoScript(r)
    }

    @Test fun paginaQueCaiSaiDaTelaSemFecharOApp() {
        ActivityScenario.launch(MainActivity::class.java).use { cena ->
            var web: WebView? = null
            cena.onActivity { a ->
                val vm = PortalViewModel(a.application)
                a.setContent { TemaPortal { PainelWeb(vm, Acoes({ _, _, _ -> }, { _, _ -> }, {}, {}, {}, {}), "Teste", "about:blank", true) } }
            }
            fun esperar(oQue: String, certo: () -> Boolean) {
                val limite = System.currentTimeMillis() + 60_000
                while (!certo()) { assertTrue(oQue, System.currentTimeMillis() < limite); Thread.sleep(500) }
            }
            esperar("painel não abriu") { cena.onActivity { web = acharWeb(it.window.decorView) }; web != null }
            cena.onActivity { web!!.loadUrl("chrome://crash") }
            esperar("a página caída continuou na tela") { cena.onActivity { web = acharWeb(it.window.decorView) }; web == null }
        }
    }

    @Test fun portalAbreDentroDoPainelESiteDeForaNao() {
        ActivityScenario.launch(MainActivity::class.java).use { cena ->
            cena.onActivity { a ->
                val vm = PortalViewModel(a.application)
                val acoes = Acoes({ _, _, _ -> }, { _, _ -> }, {}, {}, {}, {})
                a.setContent { TemaPortal { PainelWeb(vm, acoes, "Teste", "https://portal.presbiterio.org.br/v2/#/login", true) } }
            }
            var texto = ""
            val limite = System.currentTimeMillis() + 150_000
            while (texto.length < 20 && System.currentTimeMillis() < limite) {
                Thread.sleep(3_000)
                texto = perguntar(cena, "document.body.innerText")
            }
            assertTrue("texto da página: '$texto'", texto.length >= 20)
            perguntar(cena, "location.href='https://pypi.org/';''")
            Thread.sleep(5_000)
            assertTrue(perguntar(cena, "location.href").startsWith("https://portal.presbiterio.org.br/"))
        }
    }
}
