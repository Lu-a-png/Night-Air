package br.night.proto.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Cancelamento de uma resolução em andamento (pré-resolver ao sair do
 * detalhe, candidato perdedor da corrida): marca o sinal e desconecta
 * os pedidos em voo registrados, em vez de deixar a thread bloqueada
 * até o timeout de socket. Filho herda o pai: cancelar o pai cancela
 * os filhos; cancelar um filho não toca o pai nem os irmãos.
 */
class CancelamentoReceita(private val pai: CancelamentoReceita? = null) {
    private val sinal = AtomicBoolean(false)
    private val conexoes: MutableSet<HttpURLConnection> =
        ConcurrentHashMap.newKeySet()
    private val filhos: MutableSet<CancelamentoReceita> =
        ConcurrentHashMap.newKeySet()

    val cancelado: Boolean
        get() = sinal.get() || (pai?.cancelado ?: false)

    fun filho(): CancelamentoReceita {
        val novo = CancelamentoReceita(this)
        filhos += novo
        if (cancelado) novo.cancelar()
        return novo
    }

    fun cancelar() {
        if (sinal.compareAndSet(false, true)) {
            for (conn in conexoes) runCatching { conn.disconnect() }
            for (filho in filhos) filho.cancelar()
        }
    }

    internal fun registrar(conn: HttpURLConnection) {
        conexoes += conn
        if (cancelado) runCatching { conn.disconnect() }
    }

    internal fun desregistrar(conn: HttpURLConnection) {
        conexoes -= conn
    }

    /** Falha honesta de cancelamento, nunca resultado pela metade. */
    fun conferir() {
        if (cancelado) throw IOException("resolução cancelada")
    }
}

/**
 * Teto global de pedidos de rede simultâneos da resolução/teste/
 * pré-resolver: no projetor de 1 GB, corrida de candidatos + Testar
 * fontes + pré-resolver não podem multiplicar threads, sockets e
 * corpos em memória sem limite. Quem espera não segura vaga; espera
 * respeita cancelamento e prazo.
 */
object LimitePedidosRede {
    const val MAX_SIMULTANEOS = 6
    private val vagas = Semaphore(MAX_SIMULTANEOS, true)

    fun <T> executar(
        cancelamento: CancelamentoReceita? = null,
        prazoMs: Long = Long.MAX_VALUE,
        relogioMs: () -> Long = { System.currentTimeMillis() },
        bloco: () -> T,
    ): T {
        while (true) {
            cancelamento?.conferir()
            if (relogioMs() > prazoMs) {
                throw IOException("prazo da resolução estourado esperando vaga de rede")
            }
            if (vagas.tryAcquire(50, TimeUnit.MILLISECONDS)) break
        }
        try {
            cancelamento?.conferir()
            return bloco()
        } finally {
            vagas.release()
        }
    }
}

/**
 * GET simples com HttpURLConnection: respeita o network_security_config
 * (raiz ISRG embutida pro Android 7) e não traz dependência nova pro
 * APK. Redirect é seguido NA MÃO (v0.2.28): o HttpURLConnection do
 * Android para em redirect que troca o esquema (https -> http e
 * volta) e em redirect respondendo POST — foi o que derrubou fonte
 * no aparelho passando no curl e no outro aplicativo. Seguindo na
 * mão, com teto de saltos, a classe fecha para toda receita.
 * Nada de endereço resolvido em log.
 */
object Http {

    /** Costura de teste: fábrica de conexão falsa (null = rede
     *  real). O Java desta máquina não tem TCP, então a cadeia de
     *  redirect é provada com conexão simulada, sem rede. */
    internal var fabricaConexao: ((String) -> HttpURLConnection)? = null

    private fun novaConexao(endereco: String): HttpURLConnection =
        fabricaConexao?.invoke(endereco)
            ?: URL(endereco).openConnection() as HttpURLConnection

    const val UA_NAVEGADOR =
        "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    fun getText(
        endereco: String,
        cabecalhos: Map<String, String> = emptyMap(),
        timeoutMs: Int = 15_000,
        cancelamento: CancelamentoReceita? = null,
    ): String = String(
        getBytes(endereco, cabecalhos, timeoutMs, cancelamento),
        Charsets.UTF_8,
    )

    /** Bytes crus com o mesmo teto/timeout do getText: receita
     *  baixada confere sha256 do arquivo como veio, sem passar
     *  por texto (BOM/encoding mudaria o hash). */
    fun getBytes(
        endereco: String,
        cabecalhos: Map<String, String> = emptyMap(),
        timeoutMs: Int = 15_000,
        cancelamento: CancelamentoReceita? = null,
    ): ByteArray {
        val inicio = System.currentTimeMillis()
        var atual = endereco
        var saltos = 0
        while (true) {
            cancelamento?.conferir()
            val restante = timeoutMs - (System.currentTimeMillis() - inicio)
            if (restante <= 0) throw IOException("pedido estourou o timeout do passo")
            val conn = abrir(atual, cabecalhos, restante.toInt().coerceAtLeast(1))
            cancelamento?.registrar(conn)
            try {
                val codigo = conn.responseCode
                ajustarReadTimeout(conn, inicio, timeoutMs)
                val salto = if (codigo in STATUS_REDIRECT) {
                    decidirRedirect(codigo, "GET", conn.getHeaderField("Location"), atual)
                } else {
                    null
                }
                if (salto != null) {
                    if (++saltos > MAX_SALTOS_REDIRECT) {
                        throw IOException("redirect demais (teto de $MAX_SALTOS_REDIRECT saltos)")
                    }
                    atual = salto.endereco
                    continue
                }
                if (codigo !in 200..299) throw IOException("HTTP $codigo")
                // Corpo com teto: resposta gigante (ou stream no lugar da
                // página) não estoura a memória — era caminho de crash ao
                // testar fontes com as receitas novas.
                val bytes = conn.inputStream.use { entrada ->
                    val buffer = ByteArray(16 * 1024)
                    val acumulado = java.io.ByteArrayOutputStream()
                    while (acumulado.size() <= MAX_TEXTO_BYTES) {
                        conferirPrazoPedido(inicio, timeoutMs, cancelamento)
                        val lidos = entrada.read(buffer)
                        if (lidos < 0) break
                        acumulado.write(buffer, 0, lidos)
                    }
                    acumulado.toByteArray()
                }
                if (bytes.size > MAX_TEXTO_BYTES) {
                    throw IOException("resposta grande demais para receita")
                }
                return bytes
            } finally {
                cancelamento?.desregistrar(conn)
                conn.disconnect()
            }
        }
    }

    /** Abre a conexão já com status conferido; quem chama fecha o stream. */
    fun abrirStream(
        endereco: String,
        cabecalhos: Map<String, String> = emptyMap(),
        timeoutMs: Int = 20_000,
    ): HttpURLConnection {
        var atual = endereco
        var saltos = 0
        while (true) {
            val conn = abrir(atual, cabecalhos, timeoutMs)
            val codigo = conn.responseCode
            val salto = if (codigo in STATUS_REDIRECT) {
                decidirRedirect(codigo, "GET", conn.getHeaderField("Location"), atual)
            } else {
                null
            }
            if (salto == null) {
                if (codigo !in 200..299) {
                    conn.disconnect()
                    throw IOException("HTTP $codigo")
                }
                return conn
            }
            conn.disconnect()
            if (++saltos > MAX_SALTOS_REDIRECT) {
                throw IOException("redirect demais (teto de $MAX_SALTOS_REDIRECT saltos)")
            }
            atual = salto.endereco
        }
    }

    /** Resposta completa de um passo de receita: status, corpo e cabeçalhos
     *  (Set-Cookie incluso, para a sessão entre passos do mesmo host). */
    data class Resposta(
        val status: Int,
        val corpo: String,
        val cabecalhos: Map<String, List<String>>,
        /** Endereço depois dos saltos (igual ao pedido sem redirect):
         *  origem/cookies do passo valem pelo host final, não pelo
         *  primeiro, senão Referer da casa nova nasce errado. */
        val enderecoFinal: String = "",
        /** Set-Cookie de cada salto com o host que o mandou. */
        val cookiesSaltos: List<Pair<String, String>> = emptyList(),
    )

    /** Um salto de redirect decidido: para onde, com que método e
     *  se o corpo do pedido vai junto. */
    data class SaltoRedirect(
        val endereco: String,
        val metodo: String,
        val manterCorpo: Boolean,
    )

    const val MAX_SALTOS_REDIRECT = 10
    private val STATUS_REDIRECT = setOf(301, 302, 303, 307, 308)

    /**
     * Decide o próximo salto, ou null quando não é redirect
     * seguível (status fora da lista, sem Location, Location
     * inválida ou esquema que não é http/https). Semântica:
     * 303 vira GET sem corpo (menos HEAD); 307/308 repetem o
     * pedido como veio; 301/302 também repetem método e corpo —
     * passo de receita que faz POST espera o mesmo POST na casa
     * nova (provado na fonte que redirecionava o POST: o destino
     * aceita o POST direto; virar GET perderia o pedido).
     * Troca de esquema https<->http é seguida: é justamente o
     * salto em que a pilha do Android para. Redirect para host
     * privado/local só é seguido se o pedido já nasceu nele
     * (teste local); servidor público apontando para a rede
     * interna do aparelho é recusado.
     */
    fun decidirRedirect(
        status: Int,
        metodo: String,
        location: String?,
        enderecoAtual: String,
    ): SaltoRedirect? {
        if (status !in STATUS_REDIRECT) return null
        val destinoBruto = location?.trim().orEmpty()
        if (destinoBruto.isEmpty()) return null
        val atual = runCatching { URL(enderecoAtual) }.getOrNull() ?: return null
        val destino = runCatching { URL(atual, destinoBruto) }.getOrNull()
            ?: return null
        if (destino.protocol != "http" && destino.protocol != "https") return null
        if (hostPrivado(destino.host) && !hostPrivado(atual.host)) return null
        val metodoLimpo = metodo.uppercase()
        return if (status == 303 && metodoLimpo != "HEAD") {
            SaltoRedirect(destino.toString(), "GET", manterCorpo = false)
        } else {
            SaltoRedirect(
                destino.toString(), metodoLimpo,
                manterCorpo = metodoLimpo != "GET" && metodoLimpo != "HEAD",
            )
        }
    }

    private fun hostPrivado(host: String): Boolean {
        val h = host.lowercase()
        if (h == "localhost" || h.endsWith(".local")) return true
        val partes = h.split('.').map { it.toIntOrNull() }
        if (partes.size != 4 || partes.any { it == null }) return false
        val a = partes[0]!!; val b = partes[1]!!
        return a == 10 || a == 127 || (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) || (a == 169 && b == 254) || a == 0
    }

    /**
     * Pedido de passo de receita: GET ou POST (formulário ou corpo-modelo),
     * sem lançar por status — quem decide é o motor. Corpo com teto para
     * página gigante não estourar a memória do aparelho fraco. Redirect
     * seguido na mão (troca de esquema e POST inclusos, teto de saltos);
     * passo que precisa ler o Location declara seguirRedirect=false e
     * recebe o 3xx como veio. Timeout é prazo da cadeia inteira.
     */
    fun pedido(
        endereco: String,
        metodo: String = "GET",
        cabecalhos: Map<String, String> = emptyMap(),
        corpoFormulario: Map<String, String>? = null,
        corpoTexto: String? = null,
        tipoConteudo: String? = null,
        timeoutMs: Int = 10_000,
        seguirRedirect: Boolean = true,
        cancelamento: CancelamentoReceita? = null,
        limiteCorpoBytes: Int = MAX_CORPO_BYTES,
    ): Resposta {
        val inicio = System.currentTimeMillis()
        // Corpo montado uma vez: salto que mantém o pedido reenvia
        // os mesmos bytes; 303 descarta.
        var corpo: ByteArray? = when {
            corpoFormulario != null -> corpoFormulario.entries
                .joinToString("&") { (k, v) ->
                    URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
                }.toByteArray(Charsets.UTF_8)
            corpoTexto != null -> corpoTexto.toByteArray(Charsets.UTF_8)
            else -> null
        }
        var atual = endereco
        var metodoAtual = metodo.uppercase()
        var cabecalhosAtuais = cabecalhos
        val cookiesSaltos = mutableListOf<Pair<String, String>>()
        var saltos = 0
        while (true) {
            cancelamento?.conferir()
            val restante = timeoutMs - (System.currentTimeMillis() - inicio)
            if (restante <= 0) throw IOException("pedido estourou o timeout do passo")
            val conn = novaConexao(atual)
            cancelamento?.registrar(conn)
            try {
                conn.connectTimeout = restante.toInt().coerceAtLeast(1)
                conn.readTimeout = restante.toInt().coerceAtLeast(1)
                // Redirect é nosso, salto a salto: a pilha para em
                // troca de esquema e em POST (ver decidirRedirect).
                conn.instanceFollowRedirects = false
                conn.requestMethod = metodoAtual
                for ((k, v) in cabecalhosAtuais) conn.setRequestProperty(k, v)
                if (corpo != null) {
                    if (corpoFormulario != null &&
                        cabecalhosAtuais.keys.none {
                            it.equals("Content-Type", ignoreCase = true)
                        }
                    ) {
                        conn.setRequestProperty(
                            "Content-Type",
                            "application/x-www-form-urlencoded; charset=UTF-8",
                        )
                    }
                    if (corpoTexto != null) {
                        tipoConteudo?.let { conn.setRequestProperty("Content-Type", it) }
                    }
                    conn.doOutput = true
                    conn.setFixedLengthStreamingMode(corpo.size)
                    conn.outputStream.use { it.write(corpo) }
                }
                val status = conn.responseCode
                ajustarReadTimeout(conn, inicio, timeoutMs)
                val cabecalhosResposta = conn.headerFields
                    .filterKeys { it != null }
                    .mapKeys { it.key!! }
                // Cookie de cada salto guardado com o host dele: a
                // sessão pode nascer no salto do meio.
                val hostAtual = runCatching { URL(atual).host.lowercase() }
                    .getOrDefault("")
                cabecalhosResposta.entries
                    .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                    .flatMap { it.value }
                    .forEach { cookiesSaltos += hostAtual to it }
                val salto = if (seguirRedirect) {
                    decidirRedirect(
                        status, metodoAtual,
                        conn.getHeaderField("Location"), atual,
                    )
                } else {
                    null
                }
                if (salto != null) {
                    if (++saltos > MAX_SALTOS_REDIRECT) {
                        throw IOException(
                            "redirect demais (teto de $MAX_SALTOS_REDIRECT saltos)",
                        )
                    }
                    // Cabeçalhos acompanham o salto; trocando de
                    // host, Authorization e Cookie do host antigo
                    // não vazam para o novo (cookie de sessão novo
                    // vem do Set-Cookie dos saltos, pelo motor).
                    val hostDestino = runCatching {
                        URL(salto.endereco).host.lowercase()
                    }.getOrDefault("")
                    if (hostDestino != hostAtual) {
                        cabecalhosAtuais = cabecalhosAtuais.filterKeys {
                            !it.equals("Authorization", ignoreCase = true) &&
                                !it.equals("Cookie", ignoreCase = true)
                        }
                    }
                    if (!salto.manterCorpo) corpo = null
                    metodoAtual = salto.metodo
                    atual = salto.endereco
                    continue
                }
                val stream = if (status in 200..399) {
                    runCatching { conn.inputStream }.getOrNull()
                } else {
                    conn.errorStream
                }
                val texto = stream?.use { entrada ->
                    val buffer = ByteArray(16 * 1024)
                    val acumulado = java.io.ByteArrayOutputStream()
                    while (acumulado.size() < limiteCorpoBytes) {
                        conferirPrazoPedido(inicio, timeoutMs, cancelamento)
                        val lidos = entrada.read(buffer)
                        if (lidos < 0) break
                        acumulado.write(buffer, 0, lidos)
                    }
                    String(acumulado.toByteArray(), Charsets.UTF_8)
                } ?: ""
                return Resposta(
                    status, texto, cabecalhosResposta,
                    enderecoFinal = atual,
                    cookiesSaltos = cookiesSaltos,
                )
            } finally {
                cancelamento?.desregistrar(conn)
                conn.disconnect()
            }
        }
    }

    /**
     * Timeout do passo é prazo da chamada inteira (como o callTimeout
     * do Night TV), não connect+read somando o dobro: depois que o
     * status chega, o read fica só com o tempo que resta, e o corpo
     * pingando devagar é cortado no prazo em vez de renovar a espera.
     */
    private fun ajustarReadTimeout(
        conn: HttpURLConnection,
        inicioMs: Long,
        timeoutMs: Int,
    ) {
        val restante = timeoutMs - (System.currentTimeMillis() - inicioMs)
        if (restante <= 0) throw IOException("pedido estourou o timeout do passo")
        conn.readTimeout = restante.toInt().coerceAtLeast(1)
    }

    private fun conferirPrazoPedido(
        inicioMs: Long,
        timeoutMs: Int,
        cancelamento: CancelamentoReceita?,
    ) {
        cancelamento?.conferir()
        if (System.currentTimeMillis() - inicioMs > timeoutMs) {
            throw IOException("pedido estourou o timeout do passo")
        }
    }

    private const val MAX_CORPO_BYTES = 8 * 1024 * 1024
    private const val MAX_TEXTO_BYTES = 2 * 1024 * 1024

    private fun abrir(
        endereco: String,
        cabecalhos: Map<String, String>,
        timeoutMs: Int,
    ): HttpURLConnection {
        val conn = novaConexao(endereco)
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.instanceFollowRedirects = false
        // Sem Accept-Encoding manual: o padrão do Android pede gzip e
        // descompacta sozinho.
        for ((k, v) in cabecalhos) conn.setRequestProperty(k, v)
        return conn
    }
}
