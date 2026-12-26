package portalmaranata.dados

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import portalmaranata.arquivos.lerComLimite

open class ErroPortal(mensagem: String, val status: Int = 0) : IOException(mensagem)
class SessaoExpirada : ErroPortal("Sua sessão expirou. Entre novamente.", 401)
class SemPermissao : ErroPortal("Sua conta não tem acesso a esta área.", 403)
class TermoPendente : ErroPortal("É preciso aceitar o termo de uso.", 403)

/** Sessão aberta. [original] é a resposta do portal, usada para abrir os módulos no navegador interno. */
class Sessao(val token: String, val nome: String, val original: String) {
    override fun toString() = "Sessao(***)" // nunca vaza em mensagem de erro

    companion object {
        fun ler(json: String): Sessao {
            val o = JSONObject(json)
            val token = o.texto("accessToken")
            if (token.isEmpty() || token.any { it.code !in 0x21..0x7e }) throw ErroPortal("O portal não devolveu uma sessão válida.")
            return Sessao(token, o.texto("nomeReduzido").ifEmpty { "Irmão(ã)" }, json)
        }
    }
}

/** Fala somente com a API oficial. Não segue redirecionamentos, para a sessão nunca ir a outro endereço. */
class ClientePortal(private val base: String = "https://portal.presbiterio.org.br/v2/api") {
    @Volatile var sessao: Sessao? = null

    suspend fun entrar(email: String, senha: String, aceitarTermo: Boolean): Sessao {
        val corpo = JSONObject().put("email", email.trim()).put("senha", senha).put("atualizarTermo", aceitarTermo)
        val texto = try {
            pedir("POST", "/entrar", corpo, autenticar = false)
        } catch (e: SessaoExpirada) {
            throw ErroPortal("E-mail ou senha incorretos.", 401)
        } catch (e: SemPermissao) {
            throw TermoPendente()
        }
        return try {
            Sessao.ler(texto)
        } catch (_: JSONException) {
            throw ErroPortal("Resposta inesperada do portal.")
        }.also { sessao = it }
    }

    suspend fun termo(): String = pedir("GET", "/termo-de-usuario-portal-icm", autenticar = false, aceita = "text/html")

    suspend fun lista(caminho: String): List<JSONObject> = listaDe(json(pedir("GET", caminho)))

    suspend fun objeto(caminho: String): JSONObject =
        json(pedir("GET", caminho)) as? JSONObject ?: throw ErroPortal("Resposta inesperada do portal.")

    suspend fun bruto(caminho: String): Any = json(pedir("GET", caminho))

    suspend fun enviar(caminho: String, corpo: JSONObject): String =
        runCatchingJson(pedir("POST", caminho, corpo))?.texto("mensagem").orEmpty()

    private suspend fun pedir(
        metodo: String, caminho: String, corpo: JSONObject? = null,
        autenticar: Boolean = true, aceita: String = "application/json",
    ): String = withContext(Dispatchers.IO) {
        val conexao = URL(base + caminho).openConnection() as HttpURLConnection
        try {
            conexao.requestMethod = metodo
            conexao.instanceFollowRedirects = false
            conexao.useCaches = false
            conexao.connectTimeout = 15_000
            conexao.readTimeout = 30_000
            conexao.setRequestProperty("Accept", aceita)
            conexao.setRequestProperty("User-Agent", AGENTE)
            if (autenticar) {
                val s = sessao ?: throw SessaoExpirada()
                conexao.setRequestProperty("Authorization", "Bearer ${s.token}")
            }
            if (corpo != null) {
                val bytes = corpo.toString().toByteArray()
                conexao.doOutput = true
                conexao.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conexao.setFixedLengthStreamingMode(bytes.size)
                conexao.outputStream.use { it.write(bytes) }
            }
            val status = conexao.responseCode
            if (status in 200..299) return@withContext conexao.inputStream.texto()
            val erro = runCatching { conexao.errorStream?.texto() }.getOrNull().orEmpty()
            throw when (status) {
                401 -> SessaoExpirada()
                403 -> SemPermissao()
                else -> ErroPortal(mensagemDeErro(erro, status), status)
            }
        } catch (e: ErroPortal) {
            throw e
        } catch (e: javax.net.ssl.SSLException) {
            throw ErroPortal("Conexão recusada: não foi possível confirmar que este é o portal verdadeiro. Evite esta rede Wi-Fi.")
        } catch (e: IOException) {
            throw ErroPortal("Sem conexão com o portal. Verifique a internet e tente de novo.")
        } finally {
            conexao.disconnect()
        }
    }

    private fun InputStream.texto() = use { String(it.lerComLimite(LIMITE)) }

    private fun json(texto: String): Any = try {
        JSONTokener(texto).nextValue()
    } catch (_: JSONException) {
        throw ErroPortal("Resposta inesperada do portal.")
    }

    companion object {
        const val AGENTE = "PortalMaranataApp/1.0 (Android)"
        private const val LIMITE = 10 * 1024 * 1024

        fun parametro(valor: String): String = URLEncoder.encode(valor, "UTF-8").replace("+", "%20")

        fun listaDe(json: Any): List<JSONObject> {
            val matriz = when (json) {
                is JSONArray -> json
                is JSONObject -> listOf("registros", "dados", "itens", "data", "items")
                    .firstNotNullOfOrNull { json.optJSONArray(it) }
                else -> null
            } ?: return emptyList()
            return (0 until matriz.length()).mapNotNull { matriz.optJSONObject(it) }
        }

        private fun runCatchingJson(texto: String) = runCatching { JSONObject(texto) }.getOrNull()

        fun mensagemDeErro(corpo: String, status: Int): String {
            val o = runCatchingJson(corpo)
            val lista = o?.optJSONArray("errors")
            val texto = if (lista != null) (0 until lista.length()).joinToString("\n") { lista.optString(it) } else o?.texto("error").orEmpty()
            return texto.take(400).ifBlank { "O portal não conseguiu atender agora (código $status)." }
        }
    }
}

/** Campo como texto; ausente e `null` viram vazio. */
fun JSONObject.texto(vararg nomes: String): String =
    nomes.firstNotNullOfOrNull { n -> if (isNull(n)) null else opt(n)?.toString()?.trim()?.ifEmpty { null } }.orEmpty()
