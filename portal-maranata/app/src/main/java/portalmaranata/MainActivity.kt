package portalmaranata

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import portalmaranata.ui.Acoes
import portalmaranata.ui.PortalViewModel
import portalmaranata.ui.Raiz
import portalmaranata.ui.TemaPortal

class MainActivity : FragmentActivity() {
    private val vm: PortalViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Sem prints, gravação de tela ou miniatura nos apps recentes.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        // Outros apps não desenham por cima do nosso (telas falsas de senha).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setHideOverlayWindows(true)
        window.decorView.filterTouchesWhenObscured = true
        // Só leitores de tela de verdade (TalkBack) enxergam o conteúdo; outros serviços de acessibilidade não.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            window.decorView.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
        }
        enableEdgeToEdge()
        val acoes = Acoes(
            autenticar = ::autenticar,
            compartilharTexto = { titulo, texto ->
                abrir(Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, titulo).putExtra(Intent.EXTRA_TEXT, texto),
                    "Compartilhar",
                ))
            },
            compartilharDocumento = { abrir(vm.documentos.compartilhar(it)) },
            abrirSite = { abrir(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addCategory(Intent.CATEGORY_BROWSABLE)) },
            ligar = { abrir(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", it.filter { c -> c.isDigit() || c == '+' }, null))) },
            email = { abrir(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", it, null))) },
        )
        setContent { TemaPortal { Raiz(vm, acoes) } }
    }

    override fun onStart() { super.onStart(); vm.voltouParaTela() }
    override fun onStop() { if (!isChangingConfigurations) vm.saiuDaTela(); super.onStop() }

    private fun abrir(i: Intent) = try {
        startActivity(i)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "Nenhum aplicativo disponível para isso.", Toast.LENGTH_LONG).show()
    }

    private fun autenticar(titulo: String, aoFalhar: () -> Unit, aoConfirmar: () -> Unit) {
        // Android 9 e 10 não aceitam a combinação "biometria forte + PIN"; lá a chave do cofre continua exigindo o mesmo.
        val meios = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        else BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        BiometricPrompt(
            this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) = aoConfirmar()
                override fun onAuthenticationError(codigo: Int, texto: CharSequence) = aoFalhar()
            },
        ).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(titulo).setAllowedAuthenticators(meios).build())
    }
}
