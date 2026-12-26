package br.night.proto.data

import java.util.Locale

/**
 * Faixas de áudio/legenda embutidas: lógica pura de rótulo e de
 * quando o botão aparece. As faixas reais vêm do motor (Media3 ou
 * mpv); aqui só se decide como mostrar e se há escolha de verdade —
 * sem faixa extra, nada de botão morto.
 */
data class FaixaMidia(
    /** "audio" ou "legenda". */
    val tipo: String,
    val idioma: String?,
    val titulo: String?,
    val selecionada: Boolean,
    /** Identidade no motor: grupo/faixa (Media3) ou id (mpv). */
    val grupo: Int,
    val indice: Int,
) {
    val rotulo: String get() = rotuloFaixa(tipo, idioma, titulo)
}

/** Nome do idioma em português quando conhecido; senão o código. */
fun nomeIdioma(codigo: String?): String? {
    val limpo = codigo?.trim()?.lowercase()?.takeIf {
        it.isNotEmpty() && it != "und" && it != "unknown"
    } ?: return null
    val conhecido = mapOf(
        "pt" to "Português", "por" to "Português", "pt-br" to "Português (Brasil)",
        "en" to "Inglês", "eng" to "Inglês",
        "es" to "Espanhol", "spa" to "Espanhol",
        "fr" to "Francês", "fra" to "Francês",
        "de" to "Alemão", "deu" to "Alemão",
        "it" to "Italiano", "ita" to "Italiano",
        "ja" to "Japonês", "jpn" to "Japonês",
        "ko" to "Coreano", "kor" to "Coreano",
        "zh" to "Chinês", "chi" to "Chinês",
    )[limpo]
    if (conhecido != null) return conhecido
    val nome = Locale(limpo).getDisplayLanguage(Locale("pt", "BR"))
    return nome.takeIf { it.isNotBlank() && !it.equals(limpo, true) }
        ?.replaceFirstChar { it.uppercase() } ?: limpo.uppercase()
}

/** Rótulo da faixa: título da fonte quando houver, senão o idioma. */
fun rotuloFaixa(tipo: String, idioma: String?, titulo: String?): String {
    val t = titulo?.trim()?.takeIf { it.isNotEmpty() }
    val i = nomeIdioma(idioma)
    return when {
        t != null && i != null && !t.contains(i, ignoreCase = true) -> "$t · $i"
        t != null -> t
        i != null -> i
        tipo == "audio" -> "Áudio"
        else -> "Legenda"
    }
}

/**
 * O botão Áudio/Legenda só aparece quando há escolha real: mais de
 * um áudio, ou alguma legenda embutida (dá para ligar/desligar).
 */
fun mostrarBotaoFaixas(audios: List<FaixaMidia>, legendas: List<FaixaMidia>): Boolean =
    audios.size > 1 || legendas.isNotEmpty()

/** Escolha lembrada na sessão do app (idioma, não índice da fonte). */
object SessaoFaixas {
    var idiomaAudio: String? = null
    var idiomaLegenda: String? = null
    var legendaDesligada: Boolean = false
}
