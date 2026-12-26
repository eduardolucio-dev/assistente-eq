package portalmaranata.seguranca

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Guarda a sessão (nunca a senha) cifrada com AES-256-GCM.
 *
 * A chave é criada dentro do chip de segurança e não pode ser extraída. Ela só funciona nos segundos
 * seguintes a uma digital/rosto/PIN corretos: sem isso, nem o próprio app consegue abrir o cofre.
 * Se o bloqueio de tela for removido, o Android destrói a chave.
 */
class CofreSessao(private val contexto: Context) {
    private val prefs = contexto.getSharedPreferences("cofre", Context.MODE_PRIVATE)

    fun aparelhoTemBloqueio(): Boolean =
        contexto.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun temSessao(): Boolean = prefs.contains(DADO)

    /** Chamar logo após autenticação. Lança exceção se o chip recusar. */
    fun guardar(texto: String) {
        apagar()
        val cifra = Cipher.getInstance(ALGORITMO).apply {
            init(Cipher.ENCRYPT_MODE, criarChave())
            updateAAD(contexto.packageName.toByteArray())
        }
        val cifrado = cifra.doFinal(texto.toByteArray())
        prefs.edit(commit = true) {
            putString(IV, Base64.encodeToString(cifra.iv, Base64.NO_WRAP))
            putString(DADO, Base64.encodeToString(cifrado, Base64.NO_WRAP))
        }
    }

    /** Chamar logo após autenticação. Qualquer adulteração do arquivo faz a leitura falhar. */
    fun ler(): String {
        val chave = loja().getKey(APELIDO, null) as? SecretKey ?: error("Chave ausente")
        val iv = Base64.decode(prefs.getString(IV, null) ?: error("Cofre vazio"), Base64.NO_WRAP)
        val dado = Base64.decode(prefs.getString(DADO, null) ?: error("Cofre vazio"), Base64.NO_WRAP)
        val cifra = Cipher.getInstance(ALGORITMO).apply {
            init(Cipher.DECRYPT_MODE, chave, GCMParameterSpec(128, iv))
            updateAAD(contexto.packageName.toByteArray())
        }
        return String(cifra.doFinal(dado))
    }

    fun apagar() {
        prefs.edit(commit = true) { clear() }
        runCatching { loja().deleteEntry(APELIDO) }
    }

    private fun loja() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun criarChave(): SecretKey = try {
        gerar(strongBox = true)
    } catch (_: StrongBoxUnavailableException) {
        gerar(strongBox = false)
    }

    private fun gerar(strongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(
            APELIDO, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        ).run {
            setKeySize(256)
            setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            setUnlockedDeviceRequired(true)
            setIsStrongBoxBacked(strongBox)
            setUserAuthenticationRequired(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setUserAuthenticationParameters(
                    JANELA_SEGUNDOS,
                    KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
                )
            } else {
                @Suppress("DEPRECATION")
                setUserAuthenticationValidityDurationSeconds(JANELA_SEGUNDOS)
            }
            build()
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }.generateKey()
    }

    private companion object {
        const val ALGORITMO = "AES/GCM/NoPadding"
        const val APELIDO = "sessao_portal"
        const val IV = "iv"
        const val DADO = "dado"
        const val JANELA_SEGUNDOS = 15
    }
}
