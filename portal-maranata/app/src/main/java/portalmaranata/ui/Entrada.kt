package portalmaranata.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import portalmaranata.R

@Composable
private fun Moldura(conteudo: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().background(degradeIcm)) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.drawable.logo_icm), "Igreja Cristã Maranata", Modifier.width(230.dp).height(54.dp))
        Spacer(Modifier.height(28.dp))
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
            Column(Modifier.padding(20.dp), content = conteudo)
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "Aplicativo independente, não oficial. Fala somente com portal.presbiterio.org.br.",
            color = Color.White, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun TelaEntrar(vm: PortalViewModel, acoes: Acoes) {
    var email by remember { mutableStateOf("") }
    // "remember", e não "rememberSaveable": a senha não pode ir para o estado salvo em disco pelo Android.
    val senha = remember { TextFieldState() }
    fun entrar(aceitar: Boolean) = vm.entrar(email, senha.text.toString(), aceitar) {
        senha.clearText()
        if (vm.podeGuardar()) acoes.autenticar("Proteger sua sessão", {}, vm::guardarSessao)
    }
    Moldura {
        Text("Entrar no portal", style = MaterialTheme.typography.headlineSmall)
        Text("Use o mesmo e-mail e senha do Portal ICM.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            email, { email = it }, Modifier.fillMaxWidth().semantics { contentType = ContentType.EmailAddress }, label = { Text("E-mail") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, autoCorrectEnabled = false),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedSecureTextField(
            senha, Modifier.fillMaxWidth().semantics { contentType = ContentType.Password }, label = { Text("Senha") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            onKeyboardAction = { entrar(false) },
        )
        vm.aviso?.let { Text(it, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(16.dp))
        Button({ entrar(false) }, Modifier.fillMaxWidth().height(50.dp), enabled = !vm.entrando && email.isNotBlank() && senha.text.isNotEmpty()) {
            if (vm.entrando) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Text("Entrar")
        }
        TextButton({ acoes.abrirSite("https://portal.presbiterio.org.br/v2/#/auth/esqueci-minhasenha") }, Modifier.align(Alignment.CenterHorizontally)) {
            Text("Esqueci minha senha")
        }
        if (!vm.podeGuardar()) Text(
            if (vm.comRoot) "Este aparelho tem sinais de root. Sua sessão não será guardada."
            else "Sem PIN ou digital no aparelho, será preciso entrar toda vez.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    vm.termoHtml?.let { termo ->
        AlertDialog(
            onDismissRequest = { vm.termoHtml = null },
            title = { Text("Termo de uso do portal") },
            text = { Text(textoDeHtml(termo), Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton({ entrar(true) }, enabled = !vm.entrando) { Text("Li e aceito") } },
            dismissButton = { TextButton({ vm.termoHtml = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
fun TelaBloqueada(vm: PortalViewModel, acoes: Acoes) {
    val abrir = { acoes.autenticar("Abrir Portal Maranata", {}, vm::desbloquear) }
    LaunchedEffect(Unit) { abrir() }
    Moldura {
        Icon(Icons.Default.Lock, null, Modifier.align(Alignment.CenterHorizontally).size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Text("App bloqueado", Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp), style = MaterialTheme.typography.headlineSmall)
        Button(abrir, Modifier.fillMaxWidth().height(50.dp)) { Text("Desbloquear") }
        TextButton({ vm.sair() }, Modifier.align(Alignment.CenterHorizontally)) { Text("Entrar com outra conta") }
    }
}

@Composable
fun TelaAdulterado() = Moldura {
    Text("Aplicativo não confiável", style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(8.dp))
    Text("Esta cópia foi alterada ou está sendo inspecionada por outro programa. Ela não abre para proteger sua conta.")
    Spacer(Modifier.height(8.dp))
    Text("Desinstale e instale de novo o arquivo original. Se você digitou sua senha nesta cópia, troque-a no site do portal.")
}
