package br.night.proto.data

import java.io.BufferedReader
import java.io.Reader

/** Uma fonte de um canal: endereço + extras declarados na linha `fonte:`. */
data class Fonte(
    val endereco: String,
    val rotulo: String? = null,
    val referer: String? = null,
    val agente: String? = null,
    /** ClearKey inline "kidHex:keyHex", quando declarado. */
    val chave: String? = null,
    /** Tipo de manifesto declarado (hls/dash/ts), quando houver. */
    val manifesto: String? = null,
) {
    val esquema: String
        get() = endereco.substringBefore("://", "").lowercase()

    val direta: Boolean
        get() = esquema == "http" || esquema == "https"

    /** Apelido mostrado na tela. Nome de fonte/site nunca aparece. */
    val astro: String
        get() = ASTROS[esquema] ?: AstrosReceitas.astro(esquema)
            ?: if (direta) "Direto" else "Fonte"

    /**
     * Áudio declarado: rótulo dub/leg ou parâmetro ?audio= do próprio
     * endereço nos esquemas que declaram assim. Sem nenhum dos dois,
     * null (não declarado — nunca inventar; cai na aba Outras).
     */
    val audio: String?
        get() {
            val rotulos = rotulo.orEmpty().split("·").map { normalizarTexto(it) }
            if (rotulos.any { it == "dub" || it == "dublado" }) return "dub"
            if (rotulos.any { it == "leg" || it == "legendado" }) return "leg"
            if (esquema in ESQUEMAS_AUDIO_PARAM) {
                val query = endereco.substringAfter('?', "")
                for (par in query.split('&')) {
                    val k = par.substringBefore('=')
                    val v = par.substringAfter('=', "").lowercase()
                    if (k.equals("audio", true) && (v == "dub" || v == "leg")) return v
                }
            }
            return null
        }

    /** Rótulo exibível: sem token de esquema (entrega a fonte) nem qualidade. */
    val rotuloLimpo: String?
        get() = rotulo?.split("·")?.map { it.trim() }
            ?.filter { it.isNotEmpty() && !it.equals(esquema, true) &&
                normalizarTexto(it) !in ROTULOS_OCULTOS }
            ?.joinToString(" · ")?.takeIf { it.isNotBlank() }

    companion object {
        // Esquema da lista -> apelido de astro (mesma tabela do Night TV).
        private val ASTROS = mapOf(
            "iracema" to "Rigel",
            "ntctv" to "Antares",
            "guirepo" to "Polaris",
            "tvplay" to "Altair",
            "tvvio" to "Lyra",
            "multicanais" to "Bellatrix",
            // VOD
            "mega" to "Órion",
            "gold" to "Vega",
            "peliculaplay" to "Sirius",
            "pobreflix" to "Capela",
            "seriesflix" to "Deneb",
            "filmeflix" to "Spica",
            "megafilmeshd1" to "Fênix",
            "kingcine" to "Castor",
            "fenix" to "Pólux",
            "tokudrive" to "Acrux",
            "retina" to "Aldebarã",
            "nika" to "Mimosa",
            "kydra" to "Hadar",
            "embedmovies" to "Régulo",
        )
        private val ESQUEMAS_AUDIO_PARAM = setOf(
            "mega", "gold", "pobreflix", "seriesflix", "kingcine", "fenix",
            "tokudrive", "retina", "nika", "kydra", "embedmovies",
        )
        private val ROTULOS_OCULTOS = setOf("720p", "1080p", "480p", "360p", "4k", "hd", "fhd", "sd")
    }
}

data class Canal(
    val nome: String,
    val categoria: String,
    val logo: String?,
    val fontes: List<Fonte>,
    /** tvg-id declarado na lista (`epg:` no bloco), quando houver:
     *  casa o canal com o guia de programação sem depender do nome. */
    val epgId: String? = null,
)

data class IndiceNight1(
    val versao: String?,
    val canaisDeclarados: Int?,
    val filmesDeclarados: Int? = null,
    val seriesDeclaradas: Int? = null,
    /** Linhas ep: declaradas (fontes de episódio, não episódios únicos). */
    val linhasEpDeclaradas: Int? = null,
    /** Linha `resolvedores:` opcional: endereço (relativo à base
     *  da lista ou URL absoluta) do índice de resolvedores desta
     *  lista. Sobrescreve o endereço padrão dos Ajustes só para
     *  ela; ausente, vale o padrão configurado. */
    val resolvedores: String? = null,
)

/**
 * Leitor Night1 de canais em fluxo: lê linha a linha de um [Reader] e emite
 * cada canal ao fechar o bloco, sem segurar o arquivo inteiro na memória.
 * Tolerante como o formato pede: BOM, comentários #, chave desconhecida
 * ignorada, bloco sem @fim no fim do arquivo ainda vale.
 */
object Night1Parser {

    fun parseIndice(reader: Reader): IndiceNight1 {
        var formato: String? = null
        var versao: String? = null
        var canais: Int? = null
        var filmes: Int? = null
        var series: Int? = null
        var episodios: Int? = null
        var resolvedores: String? = null
        BufferedReader(reader).forEachLine { raw ->
            val linha = raw.trim().trimStart('\uFEFF')
            if (linha.isEmpty() || linha.startsWith("#")) return@forEachLine
            val chave = linha.substringBefore(':').trim().lowercase()
            val valor = linha.substringAfter(':', "").trim()
            when (chave) {
                "formato" -> formato = valor.lowercase()
                "versao", "versão" -> versao = valor
                "canais" -> canais = valor.toIntOrNull()
                "filmes" -> filmes = valor.toIntOrNull()
                "series", "séries" -> series = valor.toIntOrNull()
                "episodios", "episódios" -> episodios = valor.toIntOrNull()
                "resolvedores" -> resolvedores = valor.takeIf { it.isNotBlank() }
                // chave desconhecida: ignorada (formato futuro não quebra)
            }
        }
        require(formato == "night1") { "indice.txt sem formato night1" }
        return IndiceNight1(versao, canais, filmes, series, episodios, resolvedores)
    }

    fun parseCanais(reader: Reader, emitir: (Canal) -> Unit): Int {
        var emitidos = 0
        var nome: String? = null
        var categoria: String? = null
        var logo: String? = null
        var epgId: String? = null
        var fontes = mutableListOf<Fonte>()
        var dentro = false

        fun fechar() {
            val n = nome?.takeIf { it.isNotBlank() }
            if (dentro && n != null && fontes.isNotEmpty()) {
                emitir(Canal(n, categoria.orEmpty(), logo, fontes.toList(), epgId))
                emitidos++
            }
            nome = null; categoria = null; logo = null; epgId = null
            fontes = mutableListOf(); dentro = false
        }

        BufferedReader(reader).forEachLine { raw ->
            val linha = raw.trim().trimStart('\uFEFF')
            when {
                linha.isEmpty() || linha.startsWith("#") -> Unit
                linha.equals("@canal", true) || linha.equals("@radio", true) -> {
                    fechar(); dentro = true
                }
                linha.equals("@fim", true) -> fechar()
                dentro -> {
                    val chave = linha.substringBefore(':').trim().lowercase()
                    val valor = linha.substringAfter(':', "").trim()
                    when (chave) {
                        "nome", "titulo", "título" -> nome = valor
                        "categoria", "genero", "gênero" -> categoria = valor
                        "logo", "capa" -> logo = valor.takeIf { it.isNotBlank() }
                        "epg", "tvg-id", "tvgid", "tvg_id" ->
                            epgId = valor.takeIf { it.isNotBlank() }
                        "fonte" -> parseFonte(valor)?.let { fontes += it }
                        // chaves futuras: ignoradas sem quebrar o bloco
                    }
                }
            }
        }
        fechar()
        return emitidos
    }

    /**
     * `fonte: <endereço> | <rótulo> | referer=<v> | agente=<v> |
     *  chave=<kidHex>:<keyHex> | manifest=<tipo>`
     */
    fun parseFonte(valor: String): Fonte? {
        val partes = valor.split('|').map { it.trim() }
        val endereco = partes.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
        var rotulo: String? = null
        var referer: String? = null
        var agente: String? = null
        var chave: String? = null
        var manifesto: String? = null
        for (extra in partes.drop(1)) {
            if (extra.isEmpty()) continue
            val eq = extra.indexOf('=')
            if (eq < 0) {
                rotulo = listOfNotNull(rotulo, extra).joinToString(" · ")
                continue
            }
            val k = extra.substring(0, eq).trim().lowercase()
            val v = extra.substring(eq + 1).trim()
            when (k) {
                "referer", "referrer" -> referer = v
                "agente", "user-agent", "useragent" -> agente = v
                "chave" -> chave = v.takeIf { HEX_CHAVE.matches(it) }
                "manifest", "manifesto" -> manifesto = v.lowercase()
            }
        }
        return Fonte(endereco, rotulo, referer, agente, chave, manifesto)
    }

    private val HEX_CHAVE = Regex("^[0-9a-fA-F]{32}:[0-9a-fA-F]{32}$")
}
