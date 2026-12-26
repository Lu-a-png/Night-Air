package br.night.proto.data

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream
import javax.xml.parsers.SAXParserFactory

/** Programa do guia (XMLTV), horários em ms de época. */
data class ProgramaEpg(
    val inicioMs: Long,
    val fimMs: Long,
    val titulo: String,
    val descricao: String? = null,
) {
    fun progresso(agoraMs: Long): Float =
        if (fimMs <= inicioMs) 0f
        else ((agoraMs - inicioMs).toFloat() / (fimMs - inicioMs)).coerceIn(0f, 1f)
}

/**
 * Guia de programação (EPG XMLTV) casado com os canais da lista.
 * Casamento: tvg-id do canal quando a lista declara (`epg:` no bloco
 * Night1), senão nome normalizado (sem acento/caixa/qualidade). Sem
 * casamento, nada é inventado: a tela mostra "Sem programação".
 *
 * Memória pensada para o projetor de 1 GB: parse em fluxo (SAX, sem
 * DOM), só programas da janela [agora-1h, agora+24h], tetos de canais
 * e programas, título/descrição aparados.
 */
class GuiaEpg internal constructor(
    private val programasPorCanal: Map<String, List<ProgramaEpg>>,
    private val indiceNome: Map<String, String>,
    val canaisEpg: Int,
    val totalProgramas: Int,
) {
    /** Id do canal no EPG para este canal da lista, ou null. */
    fun idEpgDoCanal(canal: Canal): String? {
        canal.epgId?.takeIf { it.isNotBlank() }?.let { id ->
            programasPorCanal.keys.firstOrNull { it.equals(id, ignoreCase = true) }
                ?.let { return it }
            for (chave in chavesNomeEpg(id)) {
                indiceNome[chave]?.let { return it }
            }
        }
        for (chave in chavesNomeEpg(canal.nome)) {
            indiceNome[chave]?.let { return it }
        }
        return null
    }

    /** Programa de agora e o próximo; null quando não há casamento. */
    fun agoraProximo(
        canal: Canal,
        agoraMs: Long,
    ): Pair<ProgramaEpg?, ProgramaEpg?>? {
        val id = idEpgDoCanal(canal) ?: return null
        val programas = programasPorCanal[id].orEmpty()
        if (programas.isEmpty()) return null
        val agora = programas.lastOrNull { it.inicioMs <= agoraMs && agoraMs < it.fimMs }
        val proximo = programas.firstOrNull { it.inicioMs > agoraMs }
        return agora to proximo
    }

    /** Quantos canais da lista casaram com o EPG (para o relatório). */
    fun contarCasados(canais: List<Canal>): Int =
        canais.count { idEpgDoCanal(it) != null }
}

/**
 * Chave de casamento por nome: minúsculas sem acento, sem qualidade
 * (HD/FHD/4K/720p…), sem parênteses/colchetes, só letras e dígitos.
 * "Globo SP (1080p)" e "globo-sp" viram a mesma chave.
 */
fun chaveNomeEpg(nome: String): String {
    var texto = normalizarTexto(nome)
    // Tira trechos entre parênteses/colchetes por varredura manual.
    val limpo = StringBuilder()
    var profundidade = 0
    for (c in texto) {
        when (c) {
            '(', '[' -> profundidade++
            ')', ']' -> if (profundidade > 0) profundidade--
            else -> if (profundidade == 0) limpo.append(c)
        }
    }
    texto = limpo.toString()
    val tokens = texto.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    val uteis = tokens.filter {
        it !in setOf(
            "hd", "fhd", "uhd", "4k", "8k", "sd", "720p", "1080p", "480p",
            "360p", "2160p", "tv", "canal", "channel",
        )
    }
    return (uteis.ifEmpty { tokens }).joinToString("")
}

/**
 * Todas as chaves de casamento de um nome/id: a cheia e as variantes
 * que as fontes reais usam — prefixo de região ("São Paulo/SP  GNT",
 * id "São.Paulo/SP..GNT.br"), sufixo de país (.br/.pt), prefixo
 * Pluto/Rede e UF no fim. Medido na lista publicada em 2026-12-24:
 * 327 → 388 canais casados de 1.909 (o resto não tem fonte de EPG).
 */
fun chavesNomeEpg(nome: String): Set<String> {
    val variantes = mutableListOf(nome)
    if ('/' in nome) variantes += nome.substringAfterLast('/')
    if (".." in nome) variantes += nome.substringAfterLast("..")
    val saida = mutableSetOf<String>()
    for (variante in variantes) {
        var texto = normalizarTexto(variante)
        val limpo = StringBuilder()
        var profundidade = 0
        for (c in texto) {
            when (c) {
                '(', '[' -> profundidade++
                ')', ']' -> if (profundidade > 0) profundidade--
                else -> if (profundidade == 0) limpo.append(c)
            }
        }
        texto = limpo.toString()
        val tokens = texto.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        val uteis = tokens.filter {
            it !in setOf(
                "hd", "fhd", "uhd", "4k", "8k", "sd", "720p", "1080p",
                "480p", "360p", "2160p", "tv", "canal", "channel",
                "br", "pt",
            )
        }
        val base = uteis.ifEmpty { tokens }
        if (base.isEmpty()) continue
        saida += base.joinToString("")
        for (prefixo in listOf(
            listOf("pluto"), listOf("rede"),
            listOf("sao", "paulo", "sp"), listOf("rio", "de", "janeiro", "rj"),
        )) {
            if (base.size > prefixo.size &&
                base.subList(0, prefixo.size) == prefixo
            ) {
                saida += base.drop(prefixo.size).joinToString("")
            }
        }
        if (base.size > 1 && base.last() in setOf(
            "sp", "rj", "mg", "ba", "rs", "pr", "sc", "go", "df", "pe", "ce",
        )) {
            saida += base.dropLast(1).joinToString("")
        }
    }
    return saida.filter { it.length >= 2 }.toSet()
}

/** Fontes de EPG padrão: as mesmas que as listas dele já declaram,
 *  sem a de 25 MB nem a .xz (o aparelho não lê XZ) nem a página HTML.
 *  Editável em Ajustes (uma por linha). */
val FONTES_EPG_PADRAO: List<String> = listOf(
    "https://epgshare01.online/epgshare01/epg_ripper_BR1.xml.gz",
    "https://epgshare01.online/epgshare01/epg_ripper_BR2.xml.gz",
    "https://raw.githubusercontent.com/matthuisman/i.mjh.nz/refs/heads/master/PlutoTV/br.xml",
    "https://epgshare01.online/epgshare01/epg_ripper_PT1.xml.gz",
)

/**
 * Padrão antigo (v0.2.11/12): BrazilTVEPG parou em 21/12 e o
 * epg_nuvem em 14/12 — 5,5 MB + 0,9 MB baixados à toa, zero
 * programa de hoje (medido em 2026-12-24). Quem tinha o padrão
 * antigo gravado migra para o novo; lista editada à mão fica.
 */
val FONTES_EPG_PADRAO_ANTIGO: List<String> = listOf(
    "https://raw.githubusercontent.com/limaalef/BrazilTVEPG/refs/heads/main/epg.xml",
    "https://raw.githubusercontent.com/matthuisman/i.mjh.nz/refs/heads/master/PlutoTV/br.xml",
    "https://epgshare01.online/epgshare01/epg_ripper_BR1.xml.gz",
    "https://epgshare01.online/epgshare01/epg_ripper_BR2.xml.gz",
    "https://epgshare01.online/epgshare01/epg_ripper_PT1.xml.gz",
    "https://raw.githubusercontent.com/Lu-a-png/Lista-IPTV/refs/heads/main/Epg/epg_nuvem_25mb.xml",
)

/** Lê as fontes do ajuste (uma por linha ou separadas por vírgula). */
fun fontesEpgDoAjuste(texto: String): List<String> =
    texto.split('\n', ',')
        .map { it.trim() }
        .filter { it.startsWith("http://") || it.startsWith("https://") }
        .distinct()
        .take(8)

/**
 * Baixa e parseia as fontes de EPG em fluxo, com cache em disco por
 * fonte (6 h) para não baixar tudo a cada abertura. Falha de uma
 * fonte não derruba as outras nem o app: volta o que casou e o aviso.
 */
object CarregadorEpg {
    private const val VALIDADE_CACHE_MS = 6 * 60 * 60_000L
    private const val MAX_CANAIS = 20_000
    private const val MAX_PROGRAMAS = 80_000

    /**
     * Estado de UMA fonte de EPG para a tela Guia dos Ajustes:
     * nome amigável (sem expor o endereço inteiro), contagens
     * reais do que veio, quando foi baixado/cache e ok/falhou
     * com motivo curto. Fonte que responde mas sem programa de
     * hoje é falha honesta ("Sem programação de hoje"), não ativa.
     */
    data class EstadoFonteEpg(
        val fonte: String,
        val nome: String,
        val ok: Boolean,
        val canais: Int,
        val programas: Int,
        val quandoMs: Long?,
        val erro: String?,
    )

    data class Resultado(
        val guia: GuiaEpg?,
        val aviso: String?,
        val fontes: List<EstadoFonteEpg> = emptyList(),
    )

    fun carregar(
        fontes: List<String>,
        pastaCache: File?,
        agoraMs: Long = System.currentTimeMillis(),
        forcar: Boolean = false,
    ): Resultado {
        val programas = mutableMapOf<String, MutableList<ProgramaEpg>>()
        val nomes = mutableMapOf<String, MutableList<String>>()
        var falhas = 0
        var totalProgramas = 0
        // Fontes em paralelo (até 4): em série eram 13 MB e o
        // "Baixando…" parecia EPG quebrado no aparelho.
        val parciais = arrayOfNulls<Parcial>(fontes.size)
        val quandoFonte = arrayOfNulls<Long>(fontes.size)
        val erroFonte = arrayOfNulls<String>(fontes.size)
        val executor = java.util.concurrent.Executors.newFixedThreadPool(
            minOf(4, fontes.size.coerceAtLeast(1)),
        )
        try {
            val tarefas = fontes.mapIndexed { indice, fonte ->
                executor.submit<Triple<Parcial?, Long?, String?>> {
                    try {
                        val aberta = abrirFonte(fonte, pastaCache, agoraMs, forcar)
                        val parcial = aberta.fluxo.use { parseXmltv(it, agoraMs) }
                        Triple(parcial, aberta.quandoMs, null)
                    } catch (e: Exception) {
                        Triple(null, null, motivoFalhaFonte(e))
                    }
                } to indice
            }
            for ((tarefa, indice) in tarefas) {
                val resultado = runCatching {
                    tarefa.get(90, java.util.concurrent.TimeUnit.SECONDS)
                }.getOrNull()
                parciais[indice] = resultado?.first
                quandoFonte[indice] = resultado?.second
                erroFonte[indice] = resultado?.third
                    ?: if (resultado == null) "Sem resposta" else null
            }
        } finally {
            executor.shutdownNow()
        }
        // Estado por fonte (tela Guia dos Ajustes): contagem real
        // do que cada uma entregou na janela de hoje.
        val estadosFontes = fontes.mapIndexed { indice, fonte ->
            val parcial = parciais[indice]
            val programasFonte = parcial?.programas?.values?.sumOf { it.size } ?: 0
            val canaisFonte = parcial?.programas?.size ?: 0
            when {
                parcial == null -> EstadoFonteEpg(
                    fonte = fonte,
                    nome = nomeAmigavelFonteEpg(fonte),
                    ok = false,
                    canais = 0,
                    programas = 0,
                    quandoMs = null,
                    erro = erroFonte[indice] ?: "Sem resposta",
                )
                programasFonte == 0 -> EstadoFonteEpg(
                    fonte = fonte,
                    nome = nomeAmigavelFonteEpg(fonte),
                    ok = false,
                    canais = canaisFonte,
                    programas = 0,
                    quandoMs = quandoFonte[indice],
                    erro = "Sem programação de hoje",
                )
                else -> EstadoFonteEpg(
                    fonte = fonte,
                    nome = nomeAmigavelFonteEpg(fonte),
                    ok = true,
                    canais = canaisFonte,
                    programas = programasFonte,
                    quandoMs = quandoFonte[indice],
                    erro = null,
                )
            }
        }
        for ((indice, parcial) in parciais.withIndex()) {
            if (parcial == null || !estadosFontes[indice].ok) {
                falhas++
                if (parcial == null) continue
            }
            run {
                    val parcial = parcial
                    for ((id, lista) in parcial.nomes) {
                        if (nomes.size < MAX_CANAIS || id in nomes) {
                            nomes.getOrPut(id) { mutableListOf() } += lista
                        }
                    }
                    for ((id, lista) in parcial.programas) {
                        if (totalProgramas >= MAX_PROGRAMAS) break
                        val destino = programas.getOrPut(id) { mutableListOf() }
                        for (programa in lista) {
                            if (totalProgramas >= MAX_PROGRAMAS) break
                            // Mesmo canal+início de outra fonte: o
                            // primeiro fica, sem duplicar na grade.
                            if (destino.none { it.inicioMs == programa.inicioMs }) {
                                destino += programa
                                totalProgramas++
                            }
                        }
                    }
            }
        }
        if (programas.isEmpty()) {
            return Resultado(
                null,
                "Não consegui baixar a programação (EPG). " +
                    "Confira a internet e as fontes em Ajustes.",
                estadosFontes,
            )
        }
        for (lista in programas.values) lista.sortBy { it.inicioMs }
        val indice = mutableMapOf<String, String>()
        // Só casa canal com programa na janela: fonte velha (sem
        // programa de hoje) não vira "com programação" na contagem.
        for ((id, listaNomes) in nomes) {
            if (programas[id].isNullOrEmpty()) continue
            for (nome in listOf(id) + listaNomes) {
                for (chave in chavesNomeEpg(nome)) {
                    indice.putIfAbsent(chave, id)
                }
            }
        }
        // Canal sem nome no XMLTV ainda casa pelo próprio id.
        for (id in programas.keys) {
            for (chave in chavesNomeEpg(id)) indice.putIfAbsent(chave, id)
        }
        val guia = GuiaEpg(programas, indice, nomes.size, totalProgramas)
        val aviso = if (falhas > 0) {
            "$falhas fonte(s) de EPG não trouxeram programação; " +
                "o guia usa as demais."
        } else {
            null
        }
        return Resultado(guia, aviso, estadosFontes)
    }

    /** Fluxo aberto de uma fonte + quando o conteúdo foi baixado. */
    private class FonteAberta(val fluxo: InputStream, val quandoMs: Long?)

    /** Motivo curto e honesto da falha, sem endereço nem token. */
    private fun motivoFalhaFonte(erro: Exception): String = when (erro) {
        is java.net.UnknownHostException -> "Sem resposta"
        is java.net.SocketTimeoutException -> "Sem resposta (tempo esgotado)"
        is java.net.ConnectException -> "Sem resposta"
        else -> {
            val mensagem = erro.message.orEmpty()
            if (mensagem.startsWith("HTTP ")) mensagem
            else "Não respondeu"
        }
    }

    private fun abrirFonte(
        fonte: String,
        pastaCache: File?,
        agoraMs: Long,
        forcar: Boolean = false,
    ): FonteAberta {
        val arquivoCache = pastaCache?.let {
            File(it, "epg-" + fonte.hashCode().toUInt().toString(16) + ".xml")
        }
        if (!forcar && arquivoCache != null && arquivoCache.isFile &&
            agoraMs - arquivoCache.lastModified() < VALIDADE_CACHE_MS &&
            arquivoCache.length() > 0
        ) {
            return FonteAberta(
                BufferedInputStream(arquivoCache.inputStream()),
                arquivoCache.lastModified().takeIf { it > 0 },
            )
        }
        val conn = URL(fonte).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", Http.UA_NAVEGADOR)
        val codigo = conn.responseCode
        if (codigo !in 200..299) {
            conn.disconnect()
            // Sem rede, cache velho ainda serve melhor que nada.
            if (arquivoCache != null && arquivoCache.isFile &&
                arquivoCache.length() > 0
            ) {
                return FonteAberta(
                    BufferedInputStream(arquivoCache.inputStream()),
                    arquivoCache.lastModified().takeIf { it > 0 },
                )
            }
            throw java.io.IOException("HTTP $codigo no EPG")
        }
        val bruto: InputStream = BufferedInputStream(conn.inputStream)
        val fluxo: InputStream = if (
            fonte.endsWith(".gz", ignoreCase = true) ||
            conn.contentEncoding.equals("gzip", ignoreCase = true)
        ) {
            GZIPInputStream(bruto)
        } else {
            bruto
        }
        if (arquivoCache == null) return FonteAberta(fluxo, agoraMs)
        // Grava em temporário enquanto lê (tee com teto de 40 MB) e
        // só promove a cache no fechamento com conteúdo XML: cache
        // parcial/HTML não pode envenenar a Guia por 6 h.
        val temporario = File(arquivoCache.path + ".tmp")
        val fluxoGravando = object : InputStream() {
            private val saida = runCatching {
                arquivoCache.parentFile?.mkdirs()
                temporario.outputStream().buffered()
            }.getOrNull()
            private var gravado = 0L
            override fun read(): Int {
                val b = fluxo.read()
                if (b >= 0 && gravado < MAX_CACHE_BYTES) {
                    runCatching { saida?.write(b) }
                    gravado++
                }
                return b
            }
            override fun read(buffer: ByteArray, off: Int, len: Int): Int {
                val lidos = fluxo.read(buffer, off, len)
                if (lidos > 0 && gravado < MAX_CACHE_BYTES) {
                    runCatching { saida?.write(buffer, off, lidos) }
                    gravado += lidos
                }
                return lidos
            }
            override fun close() {
                runCatching { saida?.close() }
                runCatching { fluxo.close() }
                conn.disconnect()
                runCatching {
                    val cabeca = temporario.inputStream().use { entrada ->
                        val buffer = ByteArray(64)
                        val lidos = entrada.read(buffer)
                        if (lidos > 0) String(buffer, 0, lidos) else ""
                    }
                    if (gravado > 0 && cabeca.contains("<")) {
                        if (!temporario.renameTo(arquivoCache)) {
                            temporario.copyTo(arquivoCache, overwrite = true)
                            temporario.delete()
                        }
                    } else {
                        temporario.delete()
                    }
                }
            }
        }
        return FonteAberta(fluxoGravando, agoraMs)
    }

    private const val MAX_CACHE_BYTES = 40L * 1024 * 1024

    internal class Parcial(
        val nomes: Map<String, List<String>>,
        val programas: Map<String, List<ProgramaEpg>>,
    )

    /** Parse XMLTV em fluxo (SAX): janela e tetos aplicados na leitura. */
    internal fun parseXmltv(entrada: InputStream, agoraMs: Long): Parcial {
        val nomes = mutableMapOf<String, MutableList<String>>()
        val programas = mutableMapOf<String, MutableList<ProgramaEpg>>()
        var total = 0
        val inicioJanela = agoraMs - 60 * 60_000L
        val fimJanela = agoraMs + 24 * 60 * 60_000L
        val handler = object : DefaultHandler() {
            var canalAtual: String? = null
            var programaCanal: String? = null
            var programaInicio = 0L
            var programaFim = 0L
            var titulo: String? = null
            var descricao: String? = null
            var campo: String? = null
            val texto = StringBuilder()

            override fun startElement(
                uri: String?, local: String?, qName: String?,
                attrs: Attributes,
            ) {
                when ((local?.takeIf { it.isNotBlank() } ?: qName ?: "").lowercase()) {
                    "channel" -> canalAtual = attrs.getValue("id")
                    "programme" -> {
                        programaCanal = attrs.getValue("channel")
                        programaInicio = parseDataXmltv(attrs.getValue("start"))
                        programaFim = parseDataXmltv(attrs.getValue("stop"))
                        titulo = null
                        descricao = null
                    }
                    "display-name", "title", "desc" -> {
                        campo = (local?.takeIf { it.isNotBlank() } ?: qName ?: "").lowercase()
                        texto.setLength(0)
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (campo != null && texto.length < 2_000) {
                    texto.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, local: String?, qName: String?) {
                when ((local?.takeIf { it.isNotBlank() } ?: qName ?: "").lowercase()) {
                    "display-name" -> {
                        val id = canalAtual
                        val nome = texto.toString().trim()
                        if (id != null && nome.isNotEmpty() &&
                            (nomes.size < MAX_CANAIS || id in nomes)
                        ) {
                            nomes.getOrPut(id) { mutableListOf() } += nome.take(120)
                        }
                        campo = null
                    }
                    "title" -> {
                        if (titulo == null) titulo = texto.toString().trim().take(200)
                        campo = null
                    }
                    "desc" -> {
                        if (descricao == null) {
                            descricao = texto.toString().trim().take(500)
                                .takeIf { it.isNotEmpty() }
                        }
                        campo = null
                    }
                    "channel" -> canalAtual = null
                    "programme" -> {
                        val id = programaCanal
                        val t = titulo
                        if (id != null && !t.isNullOrBlank() &&
                            programaFim > inicioJanela &&
                            programaInicio < fimJanela &&
                            total < MAX_PROGRAMAS
                        ) {
                            programas.getOrPut(id) { mutableListOf() } += ProgramaEpg(
                                inicioMs = programaInicio,
                                fimMs = if (programaFim > programaInicio) {
                                    programaFim
                                } else {
                                    programaInicio + 30 * 60_000L
                                },
                                titulo = t,
                                descricao = descricao,
                            )
                            total++
                        }
                        programaCanal = null
                    }
                }
            }
        }
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = false
        // XMLTV de fora não pode puxar entidade externa (XXE).
        runCatching {
            factory.setFeature(
                "http://xml.org/sax/features/external-general-entities", false,
            )
        }
        runCatching {
            factory.setFeature(
                "http://xml.org/sax/features/external-parameter-entities", false,
            )
        }
        // Fonte com DOCTYPE (Pluto: xmltv.dtd) não pode fazer o
        // aparelho buscar DTD na rede e travar/falhar o parse.
        runCatching {
            factory.setFeature(
                "http://apache.org/xml/features/nonvalidating/load-external-dtd",
                false,
            )
        }
        factory.newSAXParser().parse(entrada, handler)
        return Parcial(nomes, programas)
    }

    /** "20261224120000 -0300" (fuso opcional) → ms de época; 0 se inválido. */
    internal fun parseDataXmltv(bruta: String?): Long {
        val texto = bruta?.trim().orEmpty()
        if (texto.length < 14) return 0
        val digitos = texto.take(14)
        if (!digitos.all { it.isDigit() }) return 0
        val formato = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
        formato.isLenient = false
        val resto = texto.drop(14).trim()
        formato.timeZone = if (resto.length >= 5) {
            TimeZone.getTimeZone("GMT" + resto.take(5))
        } else {
            TimeZone.getTimeZone("America/Sao_Paulo")
        }
        return runCatching { formato.parse(digitos)?.time ?: 0 }.getOrDefault(0)
    }
}
