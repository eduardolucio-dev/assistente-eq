package portalmaranata.dados

import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONObject

// Os nomes dos campos são os que o próprio site do portal lê. Onde o site não deixa o nome claro,
// aceitamos as variações mais prováveis; a tela "Relatório de integração" ajuda a confirmar.

data class Modulo(
    val id: Int, val nome: String, val descricao: String, val versao: Int, val v2Ativo: Boolean,
    val urlV2: String, val pendente: Boolean,
) {
    /** Módulo cujo painel reúne os comunicados às secretarias. O 28 é "Apoio Secretaria", de transmissões. */
    val eSecretarios get() = id != 28 && SECRETARIOS.containsMatchIn(nome)
    val pareceComunicado get() = PALAVRAS.containsMatchIn("$nome $descricao")

    companion object {
        private val PALAVRAS = Regex("comunicad|circular|informativ|aviso|boletim|mensage", RegexOption.IGNORE_CASE)
        private val SECRETARIOS = Regex("secret[aá]ri[oa]", RegexOption.IGNORE_CASE)
        const val SGI = 2

        fun de(o: JSONObject) = Modulo(
            o.optInt("moduloId"), o.texto("nome"), o.texto("descricao"), o.optInt("versao", 1),
            o.optBoolean("v2Ativo"), o.texto("versao2Url"), o.optInt("pendenteId") > 0,
        )

        /** Telas do site novo, conforme o roteador do próprio portal. */
        val rotasV2 = mapOf(
            26 to "/#/membro", 29 to "/#/semente-preciosa", 28 to "/#/apoio-sec", 31 to "/#/ajuda-assistencial",
            34 to "/#/satelite-adm", 35 to "/atm", 36 to "/atendimento", 37 to "/#/cexterior",
            38 to "/maanaim/#/gestao-hsp", 14 to "/rf/#/gestao", 13 to "/rf/#/tesouraria", 15 to "/rf/#/comissao",
            22 to "/patrimonio", 23 to "/patrimonio/#/gestao",
        )
    }
}

enum class Categoria(val rotulo: String) { COMUNICADO("Comunicados"), REUNIAO("Reuniões"), NOTICIA("Notícias") }

data class Comunicado(
    val id: String, val categoria: Categoria, val origem: String, val titulo: String, val html: String,
    val data: LocalDateTime?,
) {
    companion object {
        fun daNoticia(o: JSONObject) = Comunicado(
            "sp-${o.texto("id")}", Categoria.NOTICIA, "Semente Preciosa", o.texto("titulo"), o.texto("conteudo"),
            data(o.texto("publicarEm")),
        )

        fun daMensagem(o: JSONObject): Comunicado {
            val reuniao = o.optInt("tipoMensagemId") == 1
            return Comunicado(
                "ce-${o.texto("id")}", if (reuniao) Categoria.REUNIAO else Categoria.COMUNICADO, "Comissão do Exterior",
                o.texto("titulo"), o.texto("conteudo"),
                data(if (reuniao) o.texto("dataHoraReuniao") else o.texto("criadoEm")),
            )
        }
    }
}

/** Níveis do SGI, na numeração usada pela API. */
enum class NivelIgreja(val codigo: Int, val rotulo: String, val caminho: String, val abaixo: String) {
    REGIAO(1, "Região", "regiao", "Área"), AREA(2, "Área", "area", "Polo"), POLO(3, "Polo", "polo", "Igreja"),
    IGREJA(4, "Igreja", "igreja", "Grupo"), GRUPO(5, "Grupo de assistência", "grupoassistencia", "");

    companion object { fun de(codigo: Int) = entries.firstOrNull { it.codigo == codigo } }
}

data class Acesso(val nivel: NivelIgreja, val id: String, val nome: String) {
    companion object {
        fun de(o: JSONObject): Acesso? {
            val nivel = NivelIgreja.de(o.optInt("nivel")) ?: return null
            val id = o.texto("nivelId", "nivelID").ifEmpty { return null }
            return Acesso(nivel, id, o.texto("nomeNivel", "nome"))
        }
    }
}

data class LinhaCenso(val categoria: String, val membros: String, val visitantes: String, val total: String)
data class Contagem(val nome: String, val total: String)
data class Pessoa(val id: String, val nome: String, val detalhe: String, val email: String)
data class Grupo(val id: String, val nome: String, val responsavel: String)
data class Membro(val id: String, val nome: String, val situacao: String, val categoria: String, val nascimento: LocalDateTime?)
data class Funcao(val funcao: String, val igreja: String, val inicio: String, val fim: String)
data class Seminario(val data: String, val local: String, val classe: String)

private val DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val DIA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm")

fun data(texto: String): LocalDateTime? {
    if (texto.isEmpty()) return null
    return runCatching { LocalDateTime.parse(texto) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(texto).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime() }.getOrNull()
        ?: runCatching { java.time.LocalDate.parse(texto.take(10)).atStartOfDay() }.getOrNull()
}

fun LocalDateTime?.dia(): String = this?.format(DIA).orEmpty()
fun LocalDateTime?.diaHora(): String = if (this?.toLocalTime() == java.time.LocalTime.MIDNIGHT) dia() else this?.format(DIA_HORA).orEmpty()

/** Mostra só o meio do documento: ***.456.789-** */
fun mascarar(documento: String): String {
    val d = documento.filter { it.isLetterOrDigit() }
    return when {
        d.isEmpty() -> ""
        d.length == 11 -> "***.${d.substring(3, 6)}.${d.substring(6, 9)}-**"
        else -> "•".repeat((d.length - 3).coerceAtLeast(3)) + d.takeLast(if (d.length > 5) 3 else 0)
    }
}
