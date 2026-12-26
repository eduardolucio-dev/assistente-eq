package portalmaranata.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import portalmaranata.arquivos.Documento
import portalmaranata.arquivos.Documentos
import portalmaranata.dados.Acesso
import portalmaranata.dados.ClientePortal
import portalmaranata.dados.Comunicado
import portalmaranata.dados.ErroPortal
import portalmaranata.dados.Repositorio
import portalmaranata.dados.Sessao
import portalmaranata.dados.SessaoExpirada
import portalmaranata.dados.TermoPendente
import portalmaranata.seguranca.CofreSessao
import portalmaranata.seguranca.VerificacaoAparelho
import portalmaranata.web.limparNavegador

enum class Fase { ENTRAR, BLOQUEADO, ABERTO }

sealed interface Tela {
    data object Inicio : Tela
    data class LerComunicado(val c: Comunicado) : Tela
    data class VerNivel(val a: Acesso) : Tela
    data class VerMembro(val grupo: String, val membro: String, val nome: String) : Tela
    data class Navegador(val titulo: String, val url: String) : Tela
    data class VerDocumento(val d: Documento) : Tela
    data object Seguranca : Tela
    data object Relatorio : Tela
}

class PortalViewModel @JvmOverloads constructor(app: Application, val cliente: ClientePortal = ClientePortal()) : AndroidViewModel(app) {
    val cofre = CofreSessao(app)
    val aparelho = VerificacaoAparelho(app)
    val documentos = Documentos(app)
    val repo = Repositorio(cliente)
    private val leituras = app.getSharedPreferences("leituras", Context.MODE_PRIVATE)

    val adulterado = aparelho.assinaturaOficial() == false || aparelho.depuradorLigado()
    val comRoot = aparelho.comRoot()

    var fase by mutableStateOf(if (podeGuardar() && cofre.temSessao()) Fase.BLOQUEADO else Fase.ENTRAR); private set
    var aviso by mutableStateOf<String?>(null)
    var entrando by mutableStateOf(false); private set
    var termoHtml by mutableStateOf<String?>(null)
    var aba by mutableStateOf(0)
    var lidos by mutableStateOf(leituras.getStringSet("ids", emptySet()).orEmpty()); private set
    val pilha = mutableStateListOf<Tela>(Tela.Inicio)

    init {
        if (!podeGuardar()) cofre.apagar() // root apareceu ou o bloqueio de tela sumiu
    }

    /** Aparelho com root ou sem bloqueio de tela não guarda sessão: ela vive só na memória. */
    fun podeGuardar() = !comRoot && cofre.aparelhoTemBloqueio()

    fun abrir(t: Tela) { pilha.add(t) }
    fun voltar() { if (pilha.size > 1) pilha.removeAt(pilha.lastIndex) }

    fun entrar(email: String, senha: String, aceitarTermo: Boolean, aoEntrar: () -> Unit) {
        if (entrando) return
        entrando = true
        aviso = null
        viewModelScope.launch {
            try {
                cliente.entrar(email, senha, aceitarTermo)
                termoHtml = null
                fase = Fase.ABERTO
                aoEntrar()
            } catch (_: TermoPendente) {
                try { termoHtml = cliente.termo() } catch (e: ErroPortal) { aviso = e.message }
            } catch (e: ErroPortal) {
                aviso = e.message
            } finally {
                entrando = false
            }
        }
    }

    /** Chamado logo após digital/PIN. */
    fun guardarSessao() {
        val s = cliente.sessao ?: return
        if (!podeGuardar()) return
        runCatching { cofre.guardar(s.original) }.onFailure {
            cofre.apagar()
            aviso = "O aparelho não conseguiu guardar a sessão. Será preciso entrar de novo na próxima vez."
        }
    }

    /** Chamado logo após digital/PIN. */
    fun desbloquear() {
        try {
            cliente.sessao = Sessao.ler(cofre.ler())
            fase = Fase.ABERTO
        } catch (_: Exception) {
            cofre.apagar()
            fase = Fase.ENTRAR
            aviso = "Não foi possível abrir a sessão guardada. Entre novamente."
        }
    }

    fun bloquear() {
        if (fase != Fase.ABERTO) return
        cliente.sessao = null
        limparTelas()
        fase = if (podeGuardar() && cofre.temSessao()) Fase.BLOQUEADO else Fase.ENTRAR
    }

    fun sair(mensagem: String? = null) {
        cliente.sessao = null
        cofre.apagar()
        leituras.edit { clear() }
        lidos = emptySet()
        limparTelas()
        documentos.apagarTudo()
        aba = 0
        aviso = mensagem
        fase = Fase.ENTRAR
    }

    private fun limparTelas() {
        pilha.clear()
        pilha.add(Tela.Inicio)
        limparNavegador(getApplication())
    }

    fun tratar(e: ErroPortal): String {
        if (e is SessaoExpirada && fase == Fase.ABERTO) sair(e.message)
        return e.message ?: "Erro inesperado."
    }

    fun marcarLido(id: String) {
        if (id in lidos) return
        lidos = lidos + id
        leituras.edit { putStringSet("ids", lidos) }
    }

    private var contagem: Job? = null

    fun saiuDaTela() {
        contagem = viewModelScope.launch { delay(TEMPO_BLOQUEIO_MS); bloquear() }
        saidaEm = android.os.SystemClock.elapsedRealtime()
    }

    fun voltouParaTela() {
        contagem?.cancel()
        // O Android pode ter congelado o app; a conferência por relógio cobre esse caso.
        if (saidaEm > 0 && android.os.SystemClock.elapsedRealtime() - saidaEm >= TEMPO_BLOQUEIO_MS) bloquear()
        saidaEm = 0
    }

    private var saidaEm = 0L

    private companion object { const val TEMPO_BLOQUEIO_MS = 60_000L }
}
