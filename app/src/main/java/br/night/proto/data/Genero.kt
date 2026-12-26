package br.night.proto.data

import java.text.Normalizer
import java.util.Locale

/**
 * Categoria única de filme/série Night1 a partir dos gêneros declarados
 * (regra do dono da lista, mesma do Night TV): vale o gênero que manda,
 * nesta prioridade (maior primeiro):
 *
 * Adulto > Terror > Ficção Científica > Fantasia > Faroeste > Guerra >
 * Animação > Documentário > Biografia > História > Musical > Música >
 * Esporte > Reality > Game Show > Talk Show > Notícias > Mistério >
 * Suspense > Crime > Romance > Família > Comédia > Aventura > Ação > Drama
 *
 * Sinônimos PT/EN sem acento/caixa; gênero fora da lista sozinho vira a
 * categoria com o nome declarado, acompanhado perde para o conhecido;
 * sem gênero, [SEM_CATEGORIA].
 */
object Genero {

    const val SEM_CATEGORIA = "Sem categoria"

    private val PRIORIDADE: List<Pair<String, List<String>>> = listOf(
        "Adulto" to listOf(
            "adulto", "adultos", "adult", "adults", "+18", "18+", "xxx",
            "erotico", "erotica", "eroticos", "eroticas", "erotic",
            "pornografia", "pornography", "porno", "porn", "sexo", "sex", "sexy",
        ),
        "Terror" to listOf("terror", "horror"),
        "Ficção Científica" to listOf("ficcao cientifica", "sci fi", "scifi", "science fiction"),
        "Fantasia" to listOf("fantasia", "fantasy"),
        "Faroeste" to listOf("faroeste", "western", "velho oeste"),
        "Guerra" to listOf("guerra", "war"),
        "Animação" to listOf("animacao", "animation", "desenho animado", "desenho"),
        "Documentário" to listOf("documentario", "documentary"),
        "Biografia" to listOf("biografia", "biography", "biopic"),
        "História" to listOf("historia", "history", "historico", "historical"),
        "Musical" to listOf("musical"),
        "Música" to listOf("musica", "music"),
        "Esporte" to listOf("esporte", "esportes", "sport", "sports"),
        "Reality" to listOf("reality", "reality show", "reality tv"),
        "Game Show" to listOf("game show", "gameshow"),
        "Talk Show" to listOf("talk show", "talkshow"),
        "Notícias" to listOf("noticias", "noticia", "news", "jornalismo"),
        "Mistério" to listOf("misterio", "mystery"),
        "Suspense" to listOf("suspense", "thriller"),
        "Crime" to listOf("crime", "policial"),
        "Romance" to listOf("romance"),
        "Família" to listOf("familia", "familiar", "family"),
        "Comédia" to listOf("comedia", "comedy"),
        "Aventura" to listOf("aventura", "adventure"),
        "Ação" to listOf("acao", "action"),
        "Drama" to listOf("drama"),
    )

    private val CONHECIDOS: Map<String, Pair<Int, String>> =
        PRIORIDADE.flatMapIndexed { prioridade, (canonico, formas) ->
            formas.map { it to (prioridade to canonico) }
        }.toMap()

    fun categoria(bruto: String?): String {
        val declarados = bruto.orEmpty().split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (declarados.isEmpty()) return SEM_CATEGORIA
        return declarados
            .map { declarado ->
                val conhecido = CONHECIDOS[normalizar(declarado)]
                (conhecido?.first ?: Int.MAX_VALUE) to (conhecido?.second ?: declarado)
            }
            .minByOrNull { it.first }!!
            .second
    }

    private fun normalizar(token: String): String =
        Normalizer.normalize(token.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
}
