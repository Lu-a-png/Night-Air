package br.night.proto.data

import java.io.BufferedReader
import java.io.Reader

/** Metadados de um filme/série Night1 (sem episódios: série relê o bloco). */
data class TituloVod(
    val id: Long = 0,
    val tipo: String, // "filme" | "serie"
    val titulo: String,
    val ano: Int?,
    val categoria: String,
    val generos: String?,
    val capa: String?,
    val sinopse: String?,
    val letra: String = "",
    val arquivo: String = "",
    val blocoOffset: Long = 0,
    val blocoLen: Long = 0,
    val nFontes: Int = 0,
    val nEpisodios: Int? = null,
    val nTemporadas: Int? = null,
) {
    val chave: String get() = chaveItem(tipo, titulo, ano)
}

/** Uma linha ep: de série. Repetir o mesmo TxE = fontes reserva. */
data class EpisodioFonte(
    val temporada: Int,
    val episodio: Int,
    val fonte: Fonte,
)

/** Bloco VOD parseado (filme com fontes, ou série com linhas ep:). */
data class BlocoVod(
    val titulo: TituloVod,
    val fontes: List<Fonte>,
    val episodios: List<EpisodioFonte>,
    val colecoes: List<String>,
)

/**
 * Leitor Night1 de filmes/séries em fluxo, bloco a bloco. Mesmas regras
 * do formato: UTF-8, `chave: valor`, # comentário, chave desconhecida
 * ignorada, bloco sem @fim no fim ainda vale, BOM tolerado, campo
 * ausente = null. Filme sem fonte e série sem ep: são descartados.
 * Sinopse placeholder "Sinopse não informada." conta como ausente.
 */
object VodParser {

    const val SINOPSE_PLACEHOLDER = "Sinopse não informada."

    /** Parseia um arquivo inteiro em fluxo emitindo bloco a bloco. */
    fun parseArquivo(
        reader: Reader,
        tipo: String,
        letra: String = "",
        arquivo: String = "",
        emitir: (BlocoVod) -> Unit,
    ): Int {
        var emitidos = 0
        val acumulador = Acumulador(tipo, letra, arquivo)
        BufferedReader(reader).forEachLine { raw ->
            acumulador.linha(raw)?.let { emitir(it); emitidos++ }
        }
        acumulador.fechar()?.let { emitir(it); emitidos++ }
        return emitidos
    }

    /**
     * Parse de importação: mesmas contagens e validade do bloco
     * completo, mas sem montar a lista de episódios. Na importação
     * de séries são ~974 mil linhas ep: que só serviam para contar
     * fontes/episódios/temporadas — montar objeto por linha era o
     * custo escondido da etapa mais lenta. Episódio de verdade é
     * relido do cache em disco ao abrir a série (parseBloco).
     */
    fun parseLinhasImportacao(linhas: List<String>, tipo: String): BlocoVod? {
        val acumulador = Acumulador(tipo, "", "", contagem = true)
        var bloco: BlocoVod? = null
        for (linha in linhas) {
            acumulador.linha(linha)?.let { bloco = it }
        }
        acumulador.fechar()?.let { bloco = it }
        return bloco
    }

    /** Parseia o texto de um único bloco (série relida do cache por offset). */
    fun parseBloco(texto: String, tipo: String): BlocoVod? {
        val acumulador = Acumulador(tipo, "", "")
        var bloco: BlocoVod? = null
        for (linha in texto.lineSequence()) {
            acumulador.linha(linha)?.let { bloco = it }
        }
        acumulador.fechar()?.let { bloco = it }
        return bloco
    }

    /** Linha ep: `ep: 1x2 | <endereço> | dub | referer=...` */
    fun parseEp(valor: String): EpisodioFonte? {
        val partes = valor.split('|').map { it.trim() }
        if (partes.size < 2) return null
        val txe = partes[0].lowercase().split('x')
        if (txe.size != 2) return null
        val temporada = txe[0].trim().toIntOrNull() ?: return null
        val episodio = txe[1].trim().toIntOrNull() ?: return null
        val resto = partes.drop(1).joinToString(" | ")
        val fonte = Night1Parser.parseFonte(resto) ?: return null
        return EpisodioFonte(temporada, episodio, fonte)
    }

    fun sinopseValida(bruta: String?): String? =
        bruta?.trim()?.takeIf { it.isNotEmpty() && it != SINOPSE_PLACEHOLDER }

    /** `1:12, 2:10` → pares (temporada, episódio) de 1 até a contagem. */
    fun parseGrade(valor: String): List<Pair<Int, Int>> =
        valor.split(',').flatMap { parte ->
            val seg = parte.trim().split(':')
            val t = seg.getOrNull(0)?.trim()?.toIntOrNull()
            val qtd = seg.getOrNull(1)?.trim()?.toIntOrNull()
            if (t == null || qtd == null || t <= 0 || qtd <= 0 || qtd > 2000) {
                emptyList()
            } else {
                (1..qtd).map { t to it }
            }
        }

    /** `kingcine://tt123 | dub` + 2x5 → `kingcine://tt123:2:5?audio=dub`. */
    fun montarFonteSerie(fs: Fonte, temporada: Int, numero: Int): Fonte {
        val base = fs.endereco.substringBefore('?').trimEnd('/')
        val audio = fs.audio
        val endereco = if (audio != null) {
            "$base:$temporada:$numero?audio=$audio"
        } else {
            "$base:$temporada:$numero"
        }
        return fs.copy(endereco = endereco)
    }

    private class Acumulador(
        private val tipo: String,
        private val letra: String,
        private val arquivo: String,
        private val contagem: Boolean = false,
    ) {
        // Contagem de importação: episódios únicos codificados num
        // Long (temporada<<32|episódio), sem objeto por linha ep:.
        private var epContados = 0
        private val epUnicos = HashSet<Long>()
        private var fontesSerieContadas = 0
        private var dentro = false
        private var titulo: String? = null
        private var ano: Int? = null
        private var generos: String? = null
        private var capa: String? = null
        private var sinopse: String? = null
        private val colecoes = mutableListOf<String>()
        private val fontes = mutableListOf<Fonte>()
        private val episodios = mutableListOf<EpisodioFonte>()
        private val fontesSerie = mutableListOf<Fonte>()
        private val grade = mutableListOf<Pair<Int, Int>>()

        /** Devolve o bloco fechado quando a linha abre/fecha um bloco. */
        fun linha(raw: String): BlocoVod? {
            val linha = raw.trim().trimStart('\uFEFF')
            return when {
                linha.isEmpty() || linha.startsWith("#") -> null
                linha.equals("@filme", true) || linha.equals("@serie", true) ||
                    linha.equals("@série", true) -> {
                    val fechado = fechar()
                    dentro = true
                    fechado
                }
                linha.equals("@fim", true) -> fechar()
                dentro -> {
                    val chave = linha.substringBefore(':').trim().lowercase()
                    val valor = linha.substringAfter(':', "").trim()
                    when (chave) {
                        "titulo", "título", "nome" -> titulo = valor
                        "ano" -> ano = valor.toIntOrNull()
                        "genero", "gênero", "categoria" -> generos = valor
                        "capa", "logo" -> capa = valor.takeIf { it.isNotBlank() }
                        "sinopse", "descricao", "descrição" -> sinopse = valor
                        "colecao", "coleção" ->
                            valor.takeIf { it.isNotBlank() }?.let { colecoes += it }
                        "fonte" -> Night1Parser.parseFonte(valor)?.let { fontes += it }
                        "ep" -> if (contagem) contarEp(valor)
                            else parseEp(valor)?.let { episodios += it }
                        // 1 linha por série: app monta temporada/episódio.
                        "fonte-serie" -> if (contagem) {
                            // Validade igual à do parseFonte: endereço
                            // não vazio antes do primeiro separador.
                            if (valor.substringBefore('|').isNotBlank()) {
                                fontesSerieContadas++
                            }
                        } else {
                            Night1Parser.parseFonte(valor)?.let {
                                fontesSerie += it
                            }
                        }
                        // Grade da série: 1:12, 2:10 (descoberta de episódios).
                        "temporadas" -> grade += parseGrade(valor)
                        // chave futura: ignorada
                    }
                    null
                }
                else -> null
            }
        }

        /** Conta uma linha ep: sem montar objeto; validade igual à
         *  do parseEp (TxE válido e endereço não vazio). */
        private fun contarEp(valor: String) {
            val sep = valor.indexOf('|')
            if (sep < 0) return
            val endereco = valor.substring(sep + 1)
                .substringBefore('|').trim()
            if (endereco.isEmpty()) return
            val txe = valor.substring(0, sep).trim().lowercase()
            val x = txe.indexOf('x')
            if (x < 0) return
            val temporada = txe.substring(0, x).trim().toIntOrNull() ?: return
            val episodio = txe.substring(x + 1).trim().toIntOrNull() ?: return
            epContados++
            epUnicos += (temporada.toLong() shl 32) or
                (episodio.toLong() and 0xFFFFFFFFL)
        }

        fun fechar(): BlocoVod? {
            val t = titulo?.takeIf { it.isNotBlank() }
            if (contagem) return fecharContagem(t)
            // fonte-serie expande nos episódios conhecidos do bloco
            // (linhas ep: + grade temporadas:), depois das fontes
            // próprias — mesmo desenho/limite do Night TV: sem episódio
            // conhecido nem grade, a linha não inventa episódio.
            val expandidos: List<EpisodioFonte> = if (fontesSerie.isEmpty()) {
                episodios.toList()
            } else {
                val conhecidos = (episodios.map { it.temporada to it.episodio } + grade)
                    .distinct()
                episodios + fontesSerie.flatMap { fs ->
                    conhecidos.map { (temp, num) ->
                        EpisodioFonte(temp, num, montarFonteSerie(fs, temp, num))
                    }
                }
            }
            val valido = dentro && t != null &&
                if (tipo == "serie") expandidos.isNotEmpty() else fontes.isNotEmpty()
            val bloco = if (valido) {
                val temporadas = expandidos.map { it.temporada }.distinct().size
                val unicos = expandidos.map { it.temporada to it.episodio }.distinct().size
                BlocoVod(
                    titulo = TituloVod(
                        tipo = tipo,
                        titulo = t!!,
                        ano = ano,
                        categoria = Genero.categoria(generos),
                        generos = generos?.takeIf { it.isNotBlank() },
                        capa = capa,
                        sinopse = sinopseValida(sinopse),
                        letra = letra,
                        arquivo = arquivo,
                        nFontes = if (tipo == "serie") expandidos.size else fontes.size,
                        nEpisodios = if (tipo == "serie") unicos else null,
                        nTemporadas = if (tipo == "serie") temporadas else null,
                    ),
                    fontes = fontes.toList(),
                    episodios = expandidos,
                    colecoes = colecoes.toList(),
                )
            } else {
                null
            }
            dentro = false
            titulo = null; ano = null; generos = null; capa = null; sinopse = null
            colecoes.clear(); fontes.clear(); episodios.clear()
            fontesSerie.clear(); grade.clear()
            epContados = 0; epUnicos.clear(); fontesSerieContadas = 0
            return bloco
        }

        /** Fecho da contagem: mesmos números do bloco completo. */
        private fun fecharContagem(t: String?): BlocoVod? {
            val conhecidos = HashSet(epUnicos)
            for ((temp, num) in grade) {
                conhecidos += (temp.toLong() shl 32) or
                    (num.toLong() and 0xFFFFFFFFL)
            }
            val nFontesSerie = epContados +
                fontesSerieContadas * conhecidos.size
            // Sem fonte-serie, grade sozinha não vira episódio (igual
            // ao bloco completo); com fonte-serie, conhecidos manda.
            val unicos = if (fontesSerieContadas > 0) {
                conhecidos
            } else {
                epUnicos
            }
            val valido = dentro && t != null &&
                if (tipo == "serie") nFontesSerie > 0
                else fontes.isNotEmpty()
            val bloco = if (valido) {
                BlocoVod(
                    titulo = TituloVod(
                        tipo = tipo,
                        titulo = t!!,
                        ano = ano,
                        categoria = Genero.categoria(generos),
                        generos = generos?.takeIf { it.isNotBlank() },
                        capa = capa,
                        sinopse = sinopseValida(sinopse),
                        letra = letra,
                        arquivo = arquivo,
                        nFontes = if (tipo == "serie") {
                            nFontesSerie
                        } else {
                            fontes.size
                        },
                        nEpisodios = if (tipo == "serie") {
                            unicos.size
                        } else {
                            null
                        },
                        nTemporadas = if (tipo == "serie") {
                            unicos.map { (it shr 32).toInt() }
                                .distinct().size
                        } else {
                            null
                        },
                    ),
                    fontes = fontes.toList(),
                    episodios = emptyList(),
                    colecoes = colecoes.toList(),
                )
            } else {
                null
            }
            dentro = false
            titulo = null; ano = null; generos = null; capa = null
            sinopse = null
            colecoes.clear(); fontes.clear(); episodios.clear()
            fontesSerie.clear(); grade.clear()
            epContados = 0; epUnicos.clear(); fontesSerieContadas = 0
            return bloco
        }
    }
}
