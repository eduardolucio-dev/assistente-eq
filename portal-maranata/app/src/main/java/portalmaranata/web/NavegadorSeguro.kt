package portalmaranata.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.io.File
import org.json.JSONObject
import portalmaranata.seguranca.Dominios

/** Apaga cookies, armazenamento e cache das páginas do portal. */
fun limparNavegador(contexto: Context) {
    // Sem dados de navegador não há o que limpar, e evitamos carregar o WebView à toa.
    if (!File(contexto.dataDir, "app_webview").exists()) return
    runCatching {
        CookieManager.getInstance().apply { removeAllCookies(null); flush() }
        WebStorage.getInstance().deleteAllData()
    }
}

/** Gera o script que entrega a sessão à página do portal. O texto vai escapado, nunca como código. */
fun scriptDeSessao(original: String): String {
    val seguro = JSONObject.quote(original).replace("<", "\\u003c").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
    return "try{if(window===window.top)localStorage.setItem('loggedInUser',$seguro)}catch(e){}"
}

class NavegadorSeguro(
    private val aoCarregar: (Boolean) -> Unit,
    private val aoBloquear: (host: String) -> Unit,
    private val aoAbrirExterno: (url: String) -> Unit,
    private val aoBaixar: (url: String) -> Unit,
    private val aoCair: () -> Unit,
) {
    // JavaScript é indispensável (o portal é uma aplicação Angular). Em troca, só o domínio da igreja
    // carrega páginas, não existe ponte JavaScript->app e nenhum arquivo do aparelho é acessível.
    @SuppressLint("SetJavaScriptEnabled")
    fun criar(atividade: Activity, sessaoOriginal: String?): WebView = WebView(atividade).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        if (sessaoOriginal != null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            // A sessão só é entregue a esta origem exata; nenhum outro site a recebe.
            WebViewCompat.addDocumentStartJavaScript(this, scriptDeSessao(sessaoOriginal), setOf(Dominios.ORIGEM_PORTAL))
        }
        setDownloadListener { url, _, _, _, _ -> aoBaixar(url) }
        webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(pedido: PermissionRequest) = pedido.deny()
            override fun onGeolocationPermissionsShowPrompt(origem: String?, resposta: GeolocationPermissions.Callback?) {
                resposta?.invoke(origem, false, false)
            }
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, pedido: WebResourceRequest): Boolean {
                val url = pedido.url.toString()
                if (Dominios.paginaPermitida(url)) return false
                // Só páginas https comuns podem ser oferecidas ao navegador do celular; intent://, file:// etc. morrem aqui.
                if (pedido.isForMainFrame && pedido.url.scheme == "https") aoAbrirExterno(url)
                return true
            }

            override fun shouldInterceptRequest(view: WebView, pedido: WebResourceRequest): WebResourceResponse? {
                val url = pedido.url.toString()
                val esquema = pedido.url.scheme
                val permitido = if (pedido.isForMainFrame) Dominios.paginaPermitida(url)
                else esquema == "data" || esquema == "blob" || Dominios.recursoPermitido(url)
                if (permitido) return null
                Dominios.host(url)?.let { host -> view.post { aoBloquear(host) } }
                return WebResourceResponse("text/plain", "utf-8", 403, "Bloqueado", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }

            override fun onPageStarted(view: WebView, url: String?, icone: Bitmap?) = aoCarregar(true)
            override fun onPageFinished(view: WebView, url: String?) = aoCarregar(false)

            // onReceivedSslError não é sobrescrito de propósito: o padrão é cancelar a conexão.

            override fun onRenderProcessGone(view: WebView, detalhe: RenderProcessGoneDetail): Boolean {
                aoCair() // quem criou descarta este WebView; sem o "true" o app inteiro fecharia
                return true
            }
        }
    }
}
