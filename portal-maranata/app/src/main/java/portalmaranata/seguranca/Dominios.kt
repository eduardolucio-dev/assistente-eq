package portalmaranata.seguranca

import java.net.URI

/** Única lista de endereços em que o app confia. Tudo que não está aqui é bloqueado. */
object Dominios {
    const val PORTAL = "portal.presbiterio.org.br"
    const val ORIGEM_PORTAL = "https://$PORTAL"
    private const val RAIZ = "presbiterio.org.br"

    /** Recursos externos que as páginas do portal usam (mapas e fontes); nunca abrem como página. */
    private val recursos = setOf(
        "maps.googleapis.com", "maps.gstatic.com", "fonts.googleapis.com", "fonts.gstatic.com",
    )

    private fun analisar(url: String?): URI? = try {
        // Barra invertida e caracteres de controle são lidos de formas diferentes por cada navegador.
        if (url == null || url.any { it == '\\' || it.code < 0x21 }) null else URI(url)
    } catch (_: Exception) {
        null
    }

    fun host(url: String?): String? = analisar(url)?.host?.lowercase()

    /** Página ou download: somente https, sem usuário embutido, na porta padrão e no domínio da igreja. */
    fun paginaPermitida(url: String?): Boolean {
        val u = analisar(url) ?: return false
        val host = u.host?.lowercase() ?: return false
        return u.scheme.equals("https", true) && u.rawUserInfo == null && (u.port == -1 || u.port == 443) &&
            (host == RAIZ || host.endsWith(".$RAIZ"))
    }

    fun recursoPermitido(url: String?): Boolean {
        if (paginaPermitida(url)) return true
        val u = analisar(url) ?: return false
        return u.scheme.equals("https", true) && u.rawUserInfo == null && u.host?.lowercase() in recursos
    }
}
