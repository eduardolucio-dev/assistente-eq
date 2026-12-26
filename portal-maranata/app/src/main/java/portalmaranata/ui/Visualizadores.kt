package portalmaranata.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import portalmaranata.arquivos.Documento
import portalmaranata.arquivos.Tipo
import portalmaranata.dados.ErroPortal
import portalmaranata.web.NavegadorSeguro
import portalmaranata.web.limparNavegador

@Composable
fun TelaNavegador(vm: PortalViewModel, acoes: Acoes, t: Tela.Navegador) {
    val atividade = LocalActivity.current ?: return
    val escopo = rememberCoroutineScope()
    var carregando by remember { mutableStateOf(true) }
    var externo by remember { mutableStateOf<String?>(null) }
    val bloqueados = remember { mutableStateListOf<String>() }
    val web: WebView = remember {
        NavegadorSeguro(
            aoCarregar = { carregando = it },
            aoBloquear = { if (it !in bloqueados) bloqueados.add(it) },
            aoAbrirExterno = { externo = it },
            aoBaixar = { url ->
                escopo.launch {
                    carregando = true
                    try { vm.abrir(Tela.VerDocumento(vm.documentos.baixar(url))) } catch (e: ErroPortal) { vm.aviso = e.message } finally { carregando = false }
                }
            },
        ).criar(atividade, vm.cliente.sessao?.original).apply { loadUrl(t.url) }
    }
    DisposableEffect(Unit) { onDispose { web.stopLoading(); web.destroy(); limparNavegador(atividade) } }
    BackHandler(vm.pilha.lastOrNull() === t) { if (web.canGoBack()) web.goBack() else vm.voltar() }
    Pagina(t.titulo, vm::voltar) { espaco ->
        Column(Modifier.padding(espaco)) {
            if (carregando) LinearProgressIndicator(Modifier.fillMaxWidth())
            AndroidView({ web }, Modifier.weight(1f).fillMaxWidth())
            if (bloqueados.isNotEmpty()) Text(
                "Bloqueado por segurança: ${bloqueados.joinToString()}", Modifier.fillMaxWidth().padding(10.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    externo?.let { ConfirmarSaida(it, { externo = null }, acoes.abrirSite) }
}

/** O PdfRenderer só aceita uma página aberta por vez; o cadeado garante isso e o fechamento limpo. */
private class LeitorPdf(d: Documento) {
    private val descritor = ParcelFileDescriptor.open(d.arquivo, ParcelFileDescriptor.MODE_READ_ONLY)
    private val pdf = try { PdfRenderer(descritor) } catch (e: Exception) { descritor.close(); throw e }
    private val cadeado = Mutex()
    private var fechado = false
    val paginas = pdf.pageCount

    suspend fun pagina(i: Int, largura: Int): Bitmap? = withContext(Dispatchers.IO) {
        cadeado.withLock {
            if (fechado) return@withLock null
            pdf.openPage(i).use { p ->
                val altura = (largura.toLong() * p.height / p.width.coerceAtLeast(1)).coerceIn(1, 6000).toInt()
                Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(android.graphics.Color.WHITE)
                    p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

    suspend fun fechar() = cadeado.withLock { if (!fechado) { fechado = true; pdf.close() } }
}

@Composable
fun TelaDocumento(vm: PortalViewModel, acoes: Acoes, d: Documento) = Pagina(d.nome, vm::voltar, {
    IconButton({ acoes.compartilharDocumento(d) }) { Icon(Icons.Default.Share, "Compartilhar") }
}) { espaco ->
    var escala by remember { mutableFloatStateOf(1f) }
    var x by remember { mutableFloatStateOf(0f) }
    val gesto = rememberTransformableState { _, zoom, pan, _ ->
        escala = (escala * zoom).coerceIn(1f, 4f)
        x = if (escala == 1f) 0f else x + pan.x
    }
    val largura = LocalResources.current.displayMetrics.widthPixels.coerceAtMost(1600)
    Box(Modifier.padding(espaco).fillMaxSize().clipToBounds().transformable(gesto, canPan = { escala > 1f })) {
        val m = Modifier.fillMaxSize().graphicsLayer { scaleX = escala; scaleY = escala; translationX = x }
        if (d.tipo == Tipo.PDF) {
            val leitor = remember(d) { runCatching { LeitorPdf(d) }.getOrNull() }
            DisposableEffect(d) { onDispose { leitor?.let { l -> kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { l.fechar() } } } }
            if (leitor == null) Aviso("O PDF está danificado ou protegido por senha.")
            else LazyColumn(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(leitor.paginas) { i ->
                    val imagem by produceState<Bitmap?>(null, i) { value = runCatching { leitor.pagina(i, largura) }.getOrNull() }
                    imagem?.let { Image(it.asImageBitmap(), "Página ${i + 1}", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
                        ?: Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(Color.White), Alignment.Center) { CircularProgressIndicator() }
                }
            }
        } else {
            val imagem by produceState<Result<Bitmap>?>(null, d) { value = withContext(Dispatchers.IO) { runCatching { abrirImagem(d, largura) } } }
            imagem?.fold({ Image(it.asImageBitmap(), d.nome, m, contentScale = ContentScale.Fit) }, { Aviso("Não foi possível abrir a imagem.") })
        }
    }
}

/** Reduz imagens enormes antes de carregar, para um arquivo malicioso não esgotar a memória. */
private fun abrirImagem(d: Documento, largura: Int): Bitmap {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(d.arquivo.path, o)
    var passo = 1
    while (o.outWidth / (passo * 2) >= largura || o.outHeight / passo > 6000) passo *= 2
    return BitmapFactory.decodeFile(d.arquivo.path, BitmapFactory.Options().apply { inSampleSize = passo })!!
}
