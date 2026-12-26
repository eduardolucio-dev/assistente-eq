package portalmaranata

import android.net.http.X509TrustManagerExtensions
import android.security.NetworkSecurityPolicy
import android.security.keystore.UserNotAuthenticatedException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.URL
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.crypto.AEADBadTagException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import portalmaranata.dados.ClientePortal
import portalmaranata.seguranca.CofreSessao

/** Só faz sentido em aparelho ou emulador de verdade: TLS, pins e chip de chaves do Android. Precisa de internet. */
@RunWith(AndroidJUnit4::class)
class AparelhoTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext

    private fun cadeia(site: String): Array<X509Certificate> {
        val c = URL(site).openConnection() as HttpsURLConnection
        c.connectTimeout = 30_000; c.readTimeout = 60_000
        try { c.responseCode; return c.serverCertificates.map { it as X509Certificate }.toTypedArray() } finally { c.disconnect() }
    }

    private fun conferente(): X509TrustManagerExtensions {
        val f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(null as KeyStore?) }
        return X509TrustManagerExtensions(f.trustManagers.first { it is X509TrustManager } as X509TrustManager)
    }

    @Test fun portalVerdadeiroEAceito() {
        val termo = runBlocking { ClientePortal().termo() }
        assertTrue(termo.contains("html", ignoreCase = true))
        val c = cadeia("https://portal.presbiterio.org.br/v2/")
        assertFalse(conferente().checkServerTrusted(c, "RSA", "portal.presbiterio.org.br").isEmpty())
    }

    @Test fun certificadoValidoDeOutraAutoridadeERecusado() {
        val outra = cadeia("https://pypi.org/")
        assertFalse("a cadeia é legítima para o próprio site", conferente().checkServerTrusted(outra, "RSA", "pypi.org").isEmpty())
        val e = assertThrows(CertificateException::class.java) { conferente().checkServerTrusted(outra, "RSA", "portal.presbiterio.org.br") }
        assertTrue("${e.message}", e.message!!.contains("pin", ignoreCase = true))
    }

    @Test fun semHttpsNadaPassa() {
        assertFalse(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("portal.presbiterio.org.br"))
        assertFalse(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("exemplo.com"))
        assertThrows(java.io.IOException::class.java) { URL("http://portal.presbiterio.org.br/").openStream().close() }
    }

    /** Bloqueie e desbloqueie a tela com PIN enquanto ele roda: espera até 60 s pelo desbloqueio. */
    @Test fun cofreExigeAutenticacaoRecenteEDetectaAdulteracao() {
        val cofre = CofreSessao(app)
        assumeTrue("aparelho sem bloqueio de tela", cofre.aparelhoTemBloqueio())
        var aberto = runCatching { cofre.guardar("segredo-de-teste") }
        val limite = System.currentTimeMillis() + 60_000
        while (aberto.isFailure && System.currentTimeMillis() < limite) {
            Thread.sleep(500)
            aberto = runCatching { cofre.guardar("segredo-de-teste") }
        }
        assumeTrue("tela não foi desbloqueada há pouco: ${aberto.exceptionOrNull()}", aberto.isSuccess)
        assertEquals("segredo-de-teste", cofre.ler())
        val prefs = app.getSharedPreferences("cofre", 0)
        assertFalse(prefs.all.toString().contains("segredo"))
        val original = prefs.getString("dado", null)!!
        val alterado = (if (original[0] == 'A') 'B' else 'A') + original.drop(1)
        prefs.edit().putString("dado", alterado).commit()
        assertThrows("um caractere trocado", AEADBadTagException::class.java) { cofre.ler() }
        prefs.edit().putString("dado", original).commit()
        assertEquals("segredo-de-teste", cofre.ler())
        Thread.sleep(17_000)
        assertThrows("passados 15 s o chip recusa", UserNotAuthenticatedException::class.java) { cofre.ler() }
        cofre.apagar()
        assertFalse(cofre.temSessao())
    }
}
