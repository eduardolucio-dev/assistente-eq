package portalmaranata.arquivos

import android.content.Context
import android.content.Intent
import android.webkit.CookieManager
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import portalmaranata.dados.ClientePortal
import portalmaranata.dados.ErroPortal
import portalmaranata.seguranca.Dominios

enum class Tipo(val extensao: String, val mime: String) {
    PDF("pdf", "application/pdf"), JPEG("jpg", "image/jpeg"), PNG("png", "image/png");

    companion object {
        /** Olha o conteúdo, não o nome: "circular.pdf" que na verdade é um instalador é recusado. */
        fun de(b: ByteArray): Tipo? {
            fun comeca(vararg v: Int) = b.size >= v.size && v.indices.all { b[it] == v[it].toByte() }
            return when {
                comeca(0x25, 0x50, 0x44, 0x46, 0x2D) -> PDF
                comeca(0xFF, 0xD8, 0xFF) -> JPEG
                comeca(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> PNG
                else -> null
            }
        }
    }
}

data class Documento(val arquivo: File, val tipo: Tipo, val nome: String)

fun InputStream.lerComLimite(limite: Int): ByteArray {
    val saida = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return saida.toByteArray()
        if (saida.size() + n > limite) throw IOException("Resposta grande demais")
        saida.write(buffer, 0, n)
    }
}

/** Baixa, confere, guarda na área privada do app e compartilha documentos do portal. */
class Documentos(private val contexto: Context) {
    private val pasta get() = File(contexto.cacheDir, "documentos")

    fun apagarTudo() { pasta.deleteRecursively() }

    suspend fun baixar(endereco: String): Documento = withContext(Dispatchers.IO) {
        var url = endereco
        repeat(6) {
            if (!Dominios.paginaPermitida(url)) throw ErroPortal("Download bloqueado: o arquivo não está no domínio da igreja.")
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 15_000
                c.readTimeout = 60_000
                c.setRequestProperty("User-Agent", ClientePortal.AGENTE)
                CookieManager.getInstance().getCookie(url)?.let { c.setRequestProperty("Cookie", it) }
                when (val status = c.responseCode) {
                    in 300..399 -> {
                        url = URI(url).resolve(c.getHeaderField("Location") ?: throw ErroPortal("Download inválido.")).toString()
                        return@repeat
                    }
                    !in 200..299 -> throw ErroPortal("O portal não entregou o arquivo (código $status).", status)
                }
                return@withContext guardar(c.inputStream.use { it.lerComLimite(LIMITE) }, nomeSugerido(c.getHeaderField("Content-Disposition"), url))
            } catch (e: ErroPortal) {
                throw e
            } catch (e: IOException) {
                throw ErroPortal("Não foi possível baixar o arquivo.")
            } finally {
                c.disconnect()
            }
        }
        throw ErroPortal("Download bloqueado: redirecionamentos demais.")
    }

    fun guardar(bytes: ByteArray, nome: String): Documento {
        val tipo = Tipo.de(bytes)
            ?: throw ErroPortal("Arquivo bloqueado por segurança. O app só aceita PDF, JPG e PNG verdadeiros.")
        // Cada arquivo em pasta própria com nome sorteado; o nome original só aparece depois de limpo.
        val destino = File(pasta, UUID.randomUUID().toString()).apply { mkdirs() }
        val limpo = nomeLimpo(nome)
        val arquivo = File(destino, "$limpo.${tipo.extensao}").apply { writeBytes(bytes) }
        return Documento(arquivo, tipo, limpo)
    }

    fun compartilhar(d: Documento): Intent {
        val uri = FileProvider.getUriForFile(contexto, "${contexto.packageName}.arquivos", d.arquivo)
        val envio = Intent(Intent.ACTION_SEND).setType(d.tipo.mime).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        envio.clipData = android.content.ClipData.newRawUri(d.nome, uri)
        return Intent.createChooser(envio, "Compartilhar documento")
    }

    companion object {
        private const val LIMITE = 30 * 1024 * 1024

        fun nomeSugerido(disposicao: String?, url: String): String {
            val doCabecalho = disposicao?.let { Regex("filename=\"?([^\";]+)").find(it)?.groupValues?.get(1) }
            return doCabecalho ?: runCatching { URI(url).path.substringAfterLast('/') }.getOrDefault("documento")
        }

        /** Só letras, números, espaço, hífen e sublinhado: sem "../" e sem extensão escondida. */
        fun nomeLimpo(nome: String): String = nome.substringAfterLast('/').substringAfterLast('\\')
            .substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N} _-]"), "_").trim(' ', '_').take(60).ifEmpty { "documento" }
    }
}
