package portalmaranata.seguranca

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import portalmaranata.BuildConfig

enum class Nivel { OK, ATENCAO, RISCO }

data class Item(val titulo: String, val detalhe: String, val nivel: Nivel)

/** Sinais que um app comum consegue observar. Não substitui antivírus nem enxerga dentro de outros apps. */
class VerificacaoAparelho(private val contexto: Context) {

    fun comRoot(): Boolean =
        Build.TAGS?.contains("test-keys") == true ||
            listOf(
                "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/vendor/bin/su",
                "/data/local/xbin/su", "/data/local/bin/su", "/system/app/Superuser.apk", "/data/adb/magisk",
            ).any { runCatching { File(it).exists() }.getOrDefault(false) }

    /** null = conferência desligada nesta compilação. */
    fun assinaturaOficial(): Boolean? {
        val esperada = BuildConfig.CERTIFICADO_SHA256
        if (BuildConfig.DEBUG || esperada.isEmpty()) return null
        return assinaturaAtual() == esperada
    }

    fun assinaturaAtual(): String? = runCatching {
        val info = contexto.packageManager
            .getPackageInfo(contexto.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo!!
        if (info.hasMultipleSigners()) return null
        MessageDigest.getInstance("SHA-256").digest(info.apkContentsSigners.single().toByteArray())
            .joinToString("") { "%02x".format(it) }
    }.getOrNull()

    fun depuradorLigado(): Boolean = !BuildConfig.DEBUG && Debug.isDebuggerConnected()

    fun relatorio(temBloqueio: Boolean): List<Item> = buildList {
        add(
            when (assinaturaOficial()) {
                true -> Item("Aplicativo original", "A assinatura confere; o app não foi alterado.", Nivel.OK)
                false -> Item("Aplicativo adulterado", "A assinatura não confere. Desinstale já.", Nivel.RISCO)
                null -> Item("Versão de desenvolvimento", "Compilada sem conferência de assinatura.", Nivel.ATENCAO)
            },
        )
        add(
            if (temBloqueio) Item("Bloqueio de tela", "Ativo. Sua sessão fica cifrada no aparelho.", Nivel.OK)
            else Item("Sem bloqueio de tela", "Crie um PIN ou digital. Sem isso o app não guarda sua sessão.", Nivel.RISCO),
        )
        add(
            if (comRoot()) Item("Sistema modificado (root)", "Outros apps podem ler tudo. Sua sessão não será guardada.", Nivel.RISCO)
            else Item("Sistema íntegro", "Nenhum sinal de root encontrado.", Nivel.OK),
        )
        add(atualizacao())
        add(acessibilidade())
        val usb = Settings.Global.getInt(contexto.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        add(
            if (usb) Item("Depuração USB ligada", "Desligue em Opções do desenvolvedor se você não usa.", Nivel.ATENCAO)
            else Item("Depuração USB", "Desligada.", Nivel.OK),
        )
    }

    private fun atualizacao(): Item {
        val data = runCatching { LocalDate.parse(Build.VERSION.SECURITY_PATCH) }.getOrNull()
            ?: return Item("Atualização de segurança", "Data não informada pelo aparelho.", Nivel.ATENCAO)
        val meses = ChronoUnit.MONTHS.between(data, LocalDate.now())
        val texto = "Última: %02d/%d.".format(data.monthValue, data.year)
        return if (meses <= 6) Item("Atualização de segurança", texto, Nivel.OK)
        else Item("Android desatualizado", "$texto Procure atualizações nas Configurações.", Nivel.ATENCAO)
    }

    /** Cavalos de Troia bancários quase sempre usam o serviço de acessibilidade para ler a tela. */
    private fun acessibilidade(): Item {
        val ativos = contexto.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .filter { Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !it.isAccessibilityTool }
            .mapNotNull { it.resolveInfo?.loadLabel(contexto.packageManager)?.toString() }
            .distinct()
        return if (ativos.isEmpty()) Item("Leitura de tela", "Nenhum outro app com acesso à tela.", Nivel.OK)
        else Item(
            "Apps que podem ler sua tela",
            "${ativos.joinToString()}. Se não reconhece algum, desative em Configurações > Acessibilidade.",
            Nivel.ATENCAO,
        )
    }
}
