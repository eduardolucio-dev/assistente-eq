package portalmaranata

import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import portalmaranata.arquivos.Documentos
import portalmaranata.arquivos.Tipo
import portalmaranata.dados.ErroPortal
import portalmaranata.dados.mascarar
import portalmaranata.seguranca.Dominios
import portalmaranata.ui.limparHtml
import portalmaranata.web.scriptDeSessao

@RunWith(RobolectricTestRunner::class)
class SegurancaTest {
    private val app: android.app.Application = ApplicationProvider.getApplicationContext()

    @Test fun `so o dominio da igreja abre como pagina`() {
        for (u in listOf("https://portal.presbiterio.org.br/v2/#/login", "https://presbiterio.org.br/", "https://servicos.presbiterio.org.br:443/x"))
            assertTrue(u, Dominios.paginaPermitida(u))
        for (u in listOf(
            "http://portal.presbiterio.org.br/", "https://presbiterio.org.br.golpe.com/", "https://falsopresbiterio.org.br/",
            "https://portal.presbiterio.org.br@golpe.com/", "https://golpe.com\\@portal.presbiterio.org.br/",
            "https://golpe.com/portal.presbiterio.org.br", "https://golpe.com#.presbiterio.org.br", "https://portal.presbiterio.org.br:8443/",
            "https://usuario@portal.presbiterio.org.br/", "javascript:alert(1)", "file:///data/data/x", "content://x/y",
            "intent://portal.presbiterio.org.br/#Intent;scheme=https;end", "https://fonts.googleapis.com/css", "", null,
        )) assertFalse("$u", Dominios.paginaPermitida(u))
        assertTrue(Dominios.recursoPermitido("https://fonts.googleapis.com/css"))
        assertFalse("CDN sem verificação", Dominios.recursoPermitido("https://cdn.jsdelivr.net/npm/axios/dist/axios.min.js"))
    }

    @Test fun `arquivo e identificado pelo conteudo`() {
        assertEquals(Tipo.PDF, Tipo.de("%PDF-1.7".toByteArray()))
        assertNull("APK/ZIP", Tipo.de(byteArrayOf(0x50, 0x4B, 3, 4)))
        assertNull("executável Android", Tipo.de("dex\n035".toByteArray()))
        assertNull("executável Linux", Tipo.de(byteArrayOf(0x7F, 0x45, 0x4C, 0x46)))
        assertNull("página HTML", Tipo.de("<html>".toByteArray()))
        assertNull(Tipo.de(ByteArray(0)))
        assertThrows(ErroPortal::class.java) { Documentos(app).guardar(byteArrayOf(0x50, 0x4B, 3, 4), "circular.pdf") }
    }

    @Test fun `nome malicioso nao escapa da pasta`() {
        val d = Documentos(app).guardar("%PDF-1.4".toByteArray(), "../../../shared_prefs/cofre.xml")
        assertTrue(d.arquivo.canonicalPath.startsWith(File(app.cacheDir, "documentos").canonicalPath + File.separator))
        assertEquals("cofre.pdf", d.arquivo.name)
        assertEquals("a_apk", Documentos.nomeLimpo("a.apk.pdf"))
        Documentos(app).apagarTudo()
        assertFalse(d.arquivo.exists())
    }

    @Test fun `download fora do dominio e recusado antes de conectar`() {
        val e = assertThrows(ErroPortal::class.java) { runBlocking { Documentos(app).baixar("https://golpe.com/circular.pdf") } }
        assertTrue(e.message!!.contains("bloqueado"))
    }

    @Test fun `compartilhamento nao alcanca o cofre`() {
        val prefs = File(app.dataDir, "shared_prefs/cofre.xml").apply { parentFile!!.mkdirs(); writeText("x") }
        assertThrows(IllegalArgumentException::class.java) { FileProvider.getUriForFile(app, "${app.packageName}.arquivos", prefs) }
        prefs.delete()
    }

    @Test fun `sessao com codigo dentro nao vira codigo`() {
        val hostil = """{"nomeReduzido":"'\");alert(1)//</script>${'\u2028'}"}"""
        val script = scriptDeSessao(hostil)
        assertFalse(script.contains("</script>"))
        assertFalse(script.contains('\u2028'))
        val literal = script.substringAfter("'loggedInUser',").substringBeforeLast(")}catch")
        assertEquals(hostil, JSONObject("{\"v\":$literal}").getString("v"))
    }

    @Test fun `html perde scripts imagens e quadros`() {
        val sujo = "<p>Oi</p><SCRIPT src=x>roubar()</SCRIPT ><img src='https://espiao/x.gif'><iframe src=y></iframe><style>p{}</style><b>fim</b>"
        assertEquals("<p>Oi</p><b>fim</b>", limparHtml(sujo))
    }

    @Test fun `documentos aparecem mascarados`() {
        assertEquals("***.456.789-**", mascarar("123.456.789-01"))
        assertEquals("", mascarar(""))
        assertFalse(mascarar("1234567").contains("1234"))
        assertFalse(mascarar("1234").any { it.isDigit() })
    }

    @Test fun `manifesto pede so o necessario e nada interno fica exposto`() {
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        val p = app.packageManager.getPackageInfo(app.packageName, flags)
        val pedidas = p.requestedPermissions.orEmpty().filterNot { it.startsWith(app.packageName) }.toSet()
        assertEquals(setOf("android.permission.INTERNET", "android.permission.USE_BIOMETRIC", "android.permission.HIDE_OVERLAY_WINDOWS"), pedidas)
        val expostas = p.activities.orEmpty().filter { it.exported }.map { it.name }.filterNot { it.startsWith("androidx.compose.ui.tooling") || it.startsWith("androidx.activity") }
        assertEquals(listOf(MainActivity::class.java.name), expostas)
        assertTrue(p.providers.orEmpty().none { it.exported })
        assertTrue(p.services.orEmpty().none { it.exported })
        // Receptores do AndroidX só são aceitos se exigirem permissão que apps comuns não têm.
        p.receivers.orEmpty().filter { it.exported }.forEach { assertEquals(it.name, "android.permission.DUMP", it.permission) }
        assertEquals(0, app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test fun `rede exige https e certificado da igreja`() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/seguranca_rede.xml"))
        for (t in listOf("base-config", "domain-config"))
            assertEquals("false", doc.getElementsByTagName(t).item(0).attributes.getNamedItem("cleartextTrafficPermitted").nodeValue)
        val ancoras = doc.getElementsByTagName("certificates")
        for (i in 0 until ancoras.length) assertEquals("system", ancoras.item(i).attributes.getNamedItem("src").nodeValue)
        assertTrue(doc.getElementsByTagName("pin").length >= 2)
        val validade = doc.getElementsByTagName("pin-set").item(0).attributes.getNamedItem("expiration").nodeValue
        assertTrue("Renove os pins", java.time.LocalDate.parse(validade).isAfter(java.time.LocalDate.now()))
    }

    @Test fun `email nao injeta cabecalhos`() {
        assertNull(Uri.fromParts("mailto", "a@b.org?bcc=x@y.org", null).query)
    }
}
