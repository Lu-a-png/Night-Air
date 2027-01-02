package br.night.proto.data

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Formato de uma lista cadastrada (compatibilidade, passo 1 —
 * 2027-01-02). Hoje só o Night1 importa; os outros formatos são
 * reconhecidos pelo detector e avisados na tela, sem fingir que
 * importaram. Lista antiga sem o campo nasce Night1 (migração em
 * Estado.kt), porque era o único formato que existia.
 */
object FormatoLista {
    const val NIGHT1 = "night1"
    const val M3U = "m3u"
    const val XTREAM = "xtream"
    const val XMLTV = "xmltv"
    const val ARQUIVO = "arquivo"
    const val DESCONHECIDO = "desconhecido"

    val TODOS = setOf(NIGHT1, M3U, XTREAM, XMLTV, ARQUIVO, DESCONHECIDO)

    /** Nome simples pra tela, sem termo de fonte/site. */
    fun rotulo(formato: String): String = when (formato) {
        NIGHT1 -> "Night1"
        M3U -> "M3U"
        XTREAM -> "Xtream"
        XMLTV -> "Guia XMLTV"
        ARQUIVO -> "Arquivo do aparelho"
        else -> "Formato não reconhecido"
    }

    /** Night1, M3U e Xtream importam; guia/arquivo avisam. */
    fun suportado(formato: String): Boolean =
        formato == NIGHT1 || formato == M3U || formato == XTREAM

    /**
     * Aviso honesto pra formato reconhecido mas ainda sem
     * importação; null quando importa (Night1).
     */
    fun avisoNaoSuportado(formato: String): String? = when (formato) {
        NIGHT1, M3U, XTREAM -> null
        DESCONHECIDO ->
            "Não reconheci o formato desta lista. Confira o link " +
                "e tente de novo; nada foi apagado."
        else ->
            "Formato ${rotulo(formato)} reconhecido, mas a " +
                "importação dele chega na próxima etapa. " +
                "A lista ficou guardada e nada foi apagado."
    }

    /** Valor gravado em versão futura/desconhecida não quebra a leitura. */
    fun validar(bruto: String?): String =
        bruto?.trim()?.lowercase()?.takeIf { it in TODOS } ?: NIGHT1
}

/**
 * Tipos de conteúdo de uma lista, marcáveis em combinação
 * (decisão de 2027-01-02): só canais, só filmes, canais+séries,
 * os três — pelo menos um sempre. Lista antiga sem o campo
 * nasce com os três ligados (migração em Estado.kt). Tipo
 * desligado não baixa nem importa na atualização e some das
 * seções, sem apagar favorito/histórico do que já existia.
 */
object TiposLista {
    const val CANAIS = "canais"
    const val FILMES = "filmes"
    const val SERIES = "series"

    val ORDEM = listOf(CANAIS, FILMES, SERIES)
    val TODOS: Set<String> = ORDEM.toSet()

    fun rotulo(tipo: String): String = when (tipo) {
        CANAIS -> "Canais"
        FILMES -> "Filmes"
        SERIES -> "Séries"
        else -> tipo
    }

    /** "Canais + Filmes" na ordem fixa, pro cartão da lista. */
    fun rotuloCombinacao(tipos: Set<String>): String =
        ORDEM.filter { it in tipos }.joinToString(" + ") { rotulo(it) }
            .ifBlank { rotuloCombinacao(TODOS) }

    /** Valor gravado estranho/vazio não quebra: volta pros três. */
    fun validar(brutos: Collection<String>?): Set<String> {
        val validos = brutos.orEmpty()
            .map { it.trim().lowercase() }
            .filter { it in TODOS }
            .toSet()
        return validos.ifEmpty { TODOS }
    }

    /** Liga/desliga mantendo pelo menos um ligado. */
    fun alternar(
        atual: Set<String>,
        tipo: String,
        ligar: Boolean,
    ): Set<String> {
        val base = validar(atual)
        if (tipo !in TODOS) return base
        return if (ligar) {
            base + tipo
        } else if (base.size <= 1) {
            base
        } else {
            base - tipo
        }
    }

    /** Seções do Início (0 TV, 1 Filmes, 2 Séries) visíveis
     *  pela união dos tipos das listas; sem lista, todas. */
    fun secoesVisiveis(tiposPorLista: List<Set<String>>): List<Int> {
        if (tiposPorLista.isEmpty()) return listOf(0, 1, 2)
        val uniao = tiposPorLista.fold(emptySet<String>()) { a, b -> a + b }
        val secoes = ORDEM.indices.filter { ORDEM[it] in uniao }
        return secoes.ifEmpty { listOf(0, 1, 2) }
    }

    /** Etapas que a atualização roda: tipo ligado E declarado. */
    fun etapas(
        tipos: Set<String>,
        temCanais: Boolean,
        temFilmes: Boolean,
        temSeries: Boolean,
    ): EtapasImportacao = EtapasImportacao(
        canais = CANAIS in tipos && temCanais,
        filmes = FILMES in tipos && temFilmes,
        series = SERIES in tipos && temSeries,
    )
}

data class EtapasImportacao(
    val canais: Boolean,
    val filmes: Boolean,
    val series: Boolean,
) {
    val alguma: Boolean get() = canais || filmes || series
    val temVod: Boolean get() = filmes || series
}

/**
 * Tipos sugeridos pelo começo do conteúdo, sem prometer
 * precisão: Night1 pelo índice declarado, M3U pelo que as
 * primeiras linhas parecem (grupo/nome/endereço), painel com
 * os três, guia só canais. A pessoa ajusta antes de importar.
 */
fun sugerirTipos(formato: String, trecho: ByteArray): Set<String> {
    val texto = trecho.toString(Charsets.UTF_8)
    return when (formato) {
        FormatoLista.NIGHT1 -> {
            val declarados = mutableSetOf<String>()
            texto.lineSequence().forEach { linha ->
                val limpa = linha.trim().lowercase()
                val chave = limpa.substringBefore(':').trim()
                val valor = limpa.substringAfter(':', "").trim()
                    .toIntOrNull() ?: 0
                when (chave) {
                    "canais" -> if (valor > 0) declarados += TiposLista.CANAIS
                    "filmes" -> if (valor > 0) declarados += TiposLista.FILMES
                    "series", "séries" ->
                        if (valor > 0) declarados += TiposLista.SERIES
                }
                if (limpa.startsWith("@canal") || limpa.startsWith("@radio")) {
                    declarados += TiposLista.CANAIS
                }
                if (limpa.startsWith("@filme")) declarados += TiposLista.FILMES
                if (limpa.startsWith("@serie")) declarados += TiposLista.SERIES
            }
            declarados.ifEmpty { TiposLista.TODOS }
        }
        FormatoLista.M3U -> {
            val vistos = mutableSetOf<String>()
            var itens = 0
            texto.lineSequence().forEach { linha ->
                val limpa = linha.trim().lowercase()
                if (limpa.startsWith("#extinf")) {
                    itens++
                    when {
                        limpa.contains("serie") || limpa.contains("série") ||
                            limpa.contains("temporada") ||
                            Regex("s\\d{1,2}e\\d{1,3}").containsMatchIn(limpa) ->
                            vistos += TiposLista.SERIES
                        limpa.contains("filme") || limpa.contains("movie") ||
                            limpa.contains("vod") ->
                            vistos += TiposLista.FILMES
                        else -> vistos += TiposLista.CANAIS
                    }
                } else if (limpa.endsWith(".mp4") || limpa.endsWith(".mkv")) {
                    if (TiposLista.CANAIS in vistos && itens <= 1) {
                        vistos -= TiposLista.CANAIS
                        vistos += TiposLista.FILMES
                    }
                }
            }
            vistos.ifEmpty { TiposLista.TODOS }
        }
        FormatoLista.XMLTV -> setOf(TiposLista.CANAIS)
        else -> TiposLista.TODOS
    }
}

/** Formato detectado + tipos sugeridos pelo conteúdo. */
data class ResultadoDetector(
    val formato: String,
    val tiposSugeridos: Set<String>,
)

/** Falha do detector já em português, sem endereço nem credencial. */
class FalhaDetectorException(val frase: String) : Exception(frase)

/**
 * Link colado como veio: completa o esquema quando falta
 * (exemplo.com/lista vira https://exemplo.com/lista), tira
 * espaços/quebras das pontas e do meio, e NÃO corta a query —
 * link assinado e link de painel vivem nela. Esquema que já
 * veio (http, https, content, file) fica como está.
 */
fun normalizarLinkLista(link: String): String {
    val limpo = link.filter { !it.isWhitespace() }
    if (limpo.isEmpty()) return limpo
    val temEsquema = limpo.contains("://") ||
        limpo.startsWith("content:", ignoreCase = true) ||
        limpo.startsWith("file:", ignoreCase = true)
    return if (temEsquema) limpo else "https://$limpo"
}

/**
 * Painel Xtream reconhecido pelo caminho do endereço
 * (player_api.php / get.php / panel_api.php com usuário e
 * senha na query). Só o caminho e os NOMES dos parâmetros são
 * olhados; valor de credencial nunca entra em mensagem, log
 * ou estado além do próprio link que a pessoa cadastrou.
 */
fun ehEnderecoXtream(link: String): Boolean {
    val url = runCatching { URL(normalizarLinkLista(link)) }.getOrNull()
        ?: return false
    val caminho = url.path.orEmpty().lowercase()
    val painel = caminho.endsWith("/player_api.php") ||
        caminho.endsWith("/get.php") ||
        caminho.endsWith("/panel_api.php")
    if (!painel) return false
    val nomes = url.query.orEmpty().split('&')
        .map { it.substringBefore('=').lowercase() }.toSet()
    return "username" in nomes && "password" in nomes
}

/**
 * Reconhece o formato pelo começo do conteúdo (não pela
 * extensão): M3U pelo cabeçalho, XMLTV pela raiz <tv>, Night1
 * pelo índice declarado, painel pela resposta de login.
 * Trecho vazio ou estranho é desconhecido — nunca chute.
 */
fun detectarPorConteudo(link: String, trecho: ByteArray): String {
    if (ehEnderecoXtream(link)) return FormatoLista.XTREAM
    // Guia compactado: assinatura gzip + nome .xml/.gz no caminho.
    val caminho = runCatching {
        URL(normalizarLinkLista(link)).path.orEmpty().lowercase()
    }.getOrDefault("")
    if (trecho.size >= 2 &&
        trecho[0] == 0x1f.toByte() && trecho[1] == 0x8b.toByte() &&
        (caminho.endsWith(".gz") || caminho.endsWith(".xml"))
    ) {
        return FormatoLista.XMLTV
    }
    val texto = trecho.toString(Charsets.UTF_8)
        .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    val inicio = texto.take(4096)
    return when {
        inicio.startsWith("#EXTM3U", ignoreCase = true) ||
            inicio.contains("#EXTINF", ignoreCase = true) ->
            FormatoLista.M3U
        // Índice Night1: linha `formato: night1` declarada.
        inicio.lineSequence().any { linha ->
            val limpa = linha.trim().lowercase()
            limpa.startsWith("formato:") &&
                limpa.substringAfter(':').trim() == "night1"
        } -> FormatoLista.NIGHT1
        // Bloco Night1 solto (canais/filmes sem índice no link).
        inicio.contains("@canal") || inicio.contains("@filme") ||
            inicio.contains("@serie") -> FormatoLista.NIGHT1
        // XMLTV: raiz <tv ...> com canal/programa dentro.
        inicio.contains("<tv", ignoreCase = true) &&
            (inicio.contains("<channel", ignoreCase = true) ||
                inicio.contains("<programme", ignoreCase = true) ||
                inicio.contains("<!DOCTYPE tv", ignoreCase = true)) ->
            FormatoLista.XMLTV
        // Resposta de login do painel (sem ler credencial).
        inicio.contains("\"user_info\"") &&
            inicio.contains("\"auth\"") -> FormatoLista.XTREAM
        else -> FormatoLista.DESCONHECIDO
    }
}

object DetectorFormato {

    /** Teto do começo baixado: reconhecer não baixa a lista. */
    const val TETO_BYTES = 64 * 1024
    private const val TIMEOUT_MS = 12_000

    /**
     * Detecta o formato do link baixando só o começo, seguindo
     * redirect na mão (Http.abrirStream, troca de esquema
     * inclusa). Night1 mora numa pasta: link sem arquivo no fim
     * é conferido pelo indice.txt dela; se o índice não for
     * Night1, o próprio link é conferido (M3U sem extensão,
     * guia solto). Erro vira frase em português sem endereço.
     */
    fun detectar(linkBruto: String): String =
        detectarCompleto(linkBruto).formato

    fun detectarCompleto(linkBruto: String): ResultadoDetector {
        val link = normalizarLinkLista(linkBruto)
        if (link.isEmpty()) {
            throw FalhaDetectorException(
                "Cole o link da lista antes de importar.",
            )
        }
        if (link.startsWith("content:", ignoreCase = true) ||
            link.startsWith("file:", ignoreCase = true)
        ) {
            return ResultadoDetector(
                FormatoLista.ARQUIVO, TiposLista.TODOS,
            )
        }
        if (ehEnderecoXtream(link)) {
            return ResultadoDetector(
                FormatoLista.XTREAM, TiposLista.TODOS,
            )
        }

        val caminho = runCatching { URL(link).path.orEmpty() }
            .getOrDefault("")
        val ultimoTrecho = caminho.substringAfterLast('/')
        val pareceArquivo = ultimoTrecho.contains('.') &&
            !ultimoTrecho.equals("indice.txt", ignoreCase = true)

        if (!pareceArquivo) {
            // Pasta Night1 (ou link do próprio índice).
            try {
                val trecho = baixarComeco(
                    Importador.normalizarBase(link) + "indice.txt",
                )
                val formato = detectarPorConteudo(link, trecho)
                if (formato == FormatoLista.NIGHT1) {
                    return ResultadoDetector(
                        formato, sugerirTipos(formato, trecho),
                    )
                }
            } catch (e: Exception) {
                // Sem índice Night1 aqui: confere o próprio link
                // abaixo (M3U sem extensão, guia solto).
            }
        }
        return try {
            val trecho = baixarComeco(link)
            val formato = detectarPorConteudo(link, trecho)
            ResultadoDetector(formato, sugerirTipos(formato, trecho))
        } catch (e: Exception) {
            // O índice falhou e o link também: motivo do link,
            // que é o endereço que a pessoa cadastrou.
            throw FalhaDetectorException(fraseFalhaDetector(e))
        }
    }

    private fun baixarComeco(endereco: String): ByteArray {
        val conn = Http.abrirStream(endereco, timeoutMs = TIMEOUT_MS)
        try {
            return conn.inputStream.use { entrada ->
                val buffer = ByteArray(16 * 1024)
                val acumulado = java.io.ByteArrayOutputStream()
                while (acumulado.size() < TETO_BYTES) {
                    val lidos = entrada.read(
                        buffer, 0,
                        minOf(buffer.size, TETO_BYTES - acumulado.size()),
                    )
                    if (lidos < 0) break
                    acumulado.write(buffer, 0, lidos)
                }
                acumulado.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }
}

/** Causa em português, sem endereço/host/credencial. */
fun fraseFalhaDetector(erro: Throwable): String {
    val msg = erro.message.orEmpty()
    val causa = when {
        erro is SocketTimeoutException ||
            msg.contains("timeout", ignoreCase = true) ->
            "a rede demorou demais para responder"
        erro is UnknownHostException -> "sem conexão com a internet"
        erro is SSLException -> "conexão segura recusada"
        msg.startsWith("HTTP ") ->
            "o servidor respondeu ${msg.removePrefix("HTTP ")}"
        erro is IOException -> "a conexão caiu no meio"
        else -> "não consegui conferir o link"
    }
    return "Não consegui reconhecer o formato da lista: $causa. " +
        "Confira o link e tente de novo; nada foi apagado."
}
