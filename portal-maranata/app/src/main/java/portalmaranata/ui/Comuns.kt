package portalmaranata.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import portalmaranata.R
import portalmaranata.arquivos.Documento
import portalmaranata.dados.ErroPortal

/** O que as telas podem pedir ao Android. */
class Acoes(
    val autenticar: (titulo: String, aoFalhar: () -> Unit, aoConfirmar: () -> Unit) -> Unit,
    val compartilharTexto: (titulo: String, texto: String) -> Unit,
    val compartilharDocumento: (Documento) -> Unit,
    val abrirSite: (String) -> Unit,
    val ligar: (String) -> Unit,
    val email: (String) -> Unit,
)

sealed interface Carga<out T> {
    data object Carregando : Carga<Nothing>
    data class Pronto<T>(val valor: T) : Carga<T>
    data class Falha(val mensagem: String) : Carga<Nothing>
}

class Fonte<T>(val estado: Carga<T>, val recarregar: () -> Unit)

@Composable
fun <T> carregar(vm: PortalViewModel, vararg chaves: Any?, bloco: suspend () -> T): Fonte<T> {
    var vez by remember(*chaves) { mutableIntStateOf(0) }
    var estado by remember(*chaves) { mutableStateOf<Carga<T>>(Carga.Carregando) }
    LaunchedEffect(vez, *chaves) {
        estado = Carga.Carregando
        estado = try { Carga.Pronto(bloco()) } catch (e: ErroPortal) { Carga.Falha(vm.tratar(e)) }
    }
    return Fonte(estado) { vez++ }
}

@Composable
fun <T> Mostrar(fonte: Fonte<T>, conteudo: @Composable (T) -> Unit) = when (val e = fonte.estado) {
    Carga.Carregando -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() }
    is Carga.Falha -> Aviso(e.mensagem, "Tentar de novo", fonte.recarregar)
    is Carga.Pronto -> conteudo(e.valor)
}

@Composable
fun Aviso(texto: String, botao: String? = null, aoTocar: () -> Unit = {}) = Column(
    Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(texto, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (botao != null) TextButton(aoTocar) { Text(botao) }
}

val degradeIcm = Brush.linearGradient(listOf(Vermelho, VermelhoEscuro))

@Composable
fun FaixaIgreja(texto: String, acao: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().background(degradeIcm).statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Image(painterResource(R.drawable.logo_icm), "Igreja Cristã Maranata", Modifier.height(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(texto, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    acao()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Pagina(titulo: String, aoVoltar: () -> Unit, acoes: @Composable RowScope.() -> Unit = {}, conteudo: @Composable (PaddingValues) -> Unit) =
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(aoVoltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") } },
                actions = acoes,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Vermelho, titleContentColor = Color.White, navigationIconContentColor = Color.White, actionIconContentColor = Color.White,
                ),
            )
        },
        content = conteudo,
    )

@Composable
fun Secao(titulo: String) = Text(
    titulo, Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
)

@Composable
fun Cartao(aoTocar: (() -> Unit)? = null, conteudo: @Composable ColumnScope.() -> Unit) {
    val cores = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    val borda = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val m = Modifier.fillMaxWidth().padding(bottom = 10.dp)
    if (aoTocar == null) Card(m, colors = cores, border = borda) { Column(Modifier.padding(16.dp), content = conteudo) }
    else Card(aoTocar, m, colors = cores, border = borda) { Column(Modifier.padding(16.dp), content = conteudo) }
}

@Composable
fun Iniciais(nome: String) {
    val letras = nome.split(" ").filter { it.length > 2 }.let { p -> listOfNotNull(p.firstOrNull(), p.drop(1).lastOrNull()) }
        .joinToString("") { it.take(1).uppercase() }
    Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
        Text(letras, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun LinhaPessoa(nome: String, detalhe: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Iniciais(nome)
    Column(Modifier.padding(start = 12.dp)) {
        Text(nome, fontWeight = FontWeight.Medium)
        if (detalhe.isNotEmpty()) Text(detalhe, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Campo(rotulo: String, valor: String) {
    if (valor.isBlank()) return
    Column(Modifier.padding(vertical = 5.dp)) {
        Text(rotulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor)
    }
}

private val ATIVO = Regex("<(script|style|head|title|iframe|object)\\b.*?</\\1\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val SOLTOS = Regex("<!--.*?-->|<img\\b[^>]*>|<(script|style|iframe|object|embed|link|meta)\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

/** Tira tudo que não é texto formatado: scripts, imagens remotas (que denunciam a leitura) e quadros. */
fun limparHtml(html: String): String = html.replace(ATIVO, "").replace(SOLTOS, "")

/** HTML do portal como texto nativo: nada é executado, e link só abre depois de confirmação. */
@Composable
fun textoDeHtml(html: String, aoTocarLink: (String) -> Unit = {}): AnnotatedString {
    val cor = MaterialTheme.colorScheme.primary
    return remember(html, cor) {
        AnnotatedString.fromHtml(
            limparHtml(html), TextLinkStyles(SpanStyle(color = cor, textDecoration = TextDecoration.Underline)),
            LinkInteractionListener { link -> (link as? LinkAnnotation.Url)?.let { aoTocarLink(it.url) } },
        )
    }
}

@Composable
fun ConfirmarSaida(url: String, aoFechar: () -> Unit, aoAbrir: (String) -> Unit) {
    val host = portalmaranata.seguranca.Dominios.host(url)
    val valido = host != null && url.startsWith("https://", true)
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text(if (valido) "Sair do aplicativo?" else "Link bloqueado") },
        text = {
            Text(
                if (valido) "Este link abre fora do app, no endereço:\n\n$host\n\nNunca digite sua senha do portal em outro site."
                else "O endereço deste link não é seguro.",
            )
        },
        confirmButton = { if (valido) TextButton({ aoFechar(); aoAbrir(url) }) { Text("Abrir") } },
        dismissButton = { TextButton(aoFechar) { Text(if (valido) "Cancelar" else "Fechar") } },
    )
}
