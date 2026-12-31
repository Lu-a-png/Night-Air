package br.night.proto.data

import java.io.EOFException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** Fonte pronta para o player: endereço final + cabeçalhos + agente
 *  + manifesto efetivo (receita > lista > extensão; ver Manifesto.kt). */
data class FonteResolvida(
    val endereco: String,
    val cabecalhos: Map<String, String>,
    val agente: String?,
    val manifesto: String? = null,
)

/**
 * Cabeçalhos de play que a receita entregou, gravados nas DUAS chaves —
 * endereço de esquema da lista e endereço final — como no Night TV:
 * quem lê por qualquer uma das duas (player, teste, cache) acha os
 * mesmos cabeçalhos. Só em memória; endereço nunca vai para log/tela.
 */
object CabecalhosFonte {
    /** LRU com teto: endereço final como chave para sempre crescia
     *  sem limite em sessão longa no aparelho fraco. */
    private val porEndereco = object :
        LinkedHashMap<String, Map<String, String>>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, Map<String, String>>,
        ): Boolean = size > MAX_ENTRADAS
    }
    private const val MAX_ENTRADAS = 256

    fun gravar(enderecoEsquema: String, enderecoFinal: String, cabecalhos: Map<String, String>) {
        if (cabecalhos.isEmpty()) return
        synchronized(porEndereco) {
            porEndereco[enderecoEsquema.lowercase()] = cabecalhos
            porEndereco[enderecoFinal.lowercase()] = cabecalhos
        }
    }
    fun ler(endereco: String): Map<String, String> =
        synchronized(porEndereco) { porEndereco[endereco.lowercase()].orEmpty() }
}

/**
 * Teto do Testar fontes por fonte: teto de resolução da receita
 * (régua do Night TV: Castor/Régulo 45s, Pólux/Mimosa/Hadar/Acrux
 * 30s, demais 20s) + 10s para a sonda do endereço final. Receita
 * lenta não vira "Falhou" só por passar do teto genérico, e o motor
 * confere o mesmo teto entre passos na resolução.
 */
fun tetoTesteFonteMs(
    fonte: Fonte,
    receitas: Map<String, Receita>,
    baseMs: Long = 20_000,
): Long {
    val tetoReceita = receitas[fonte.esquema]?.tetoResolucaoMs ?: return baseMs
    return tetoReceita + 10_000L
}

/** Teto do vigia do play: resolver (teto da receita) + 15s para abrir
 *  no motor. Direto/sem receita segue nos 25s de sempre. */
fun tetoPlayFonteMs(fonte: Fonte?, receitas: Map<String, Receita>): Long {
    val tetoReceita = fonte?.let { receitas[it.esquema]?.tetoResolucaoMs }
        ?: return 25_000L
    return tetoReceita + 15_000L
}

/**
 * Resolve uma fonte do bloco: Direto vai como está; esquema próprio passa
 * pela receita do astro (id normalizado antes do motor). Cabeçalhos de
 * play da receita/item chegam aos dois motores; User-Agent resolvido é
 * promovido para agente quando a lista não declarou um. Astro sem
 * receita lança com aviso honesto — quem chama tenta a próxima fonte.
 */
fun resolverFonte(
    fonte: Fonte,
    receitas: Map<String, Receita>,
    motorReceita: MotorReceita,
    cancelamento: CancelamentoReceita? = null,
): FonteResolvida {
    if (fonte.direta) {
        val cabecalhos = mutableMapOf<String, String>()
        fonte.referer?.let { cabecalhos["Referer"] = it }
        return FonteResolvida(
            fonte.endereco, cabecalhos, fonte.agente,
            manifesto = manifestoEfetivo(
                manifestoReceita = null,
                manifestoLista = fonte.manifesto,
                enderecoFinal = fonte.endereco,
                receitaAoVivo = false,
            ),
        )
    }
    val receita = receitas[fonte.esquema]
        ?: throw IllegalStateException("fonte ${fonte.astro} ainda sem receita no protótipo")
    // Receita com variáveis de id recebe o id cru (caixa/query carregam
    // código, áudio e opção) e o áudio declarado da fonte como entrada;
    // receita simples continua com o id normalizado de sempre.
    val resolucao = if (receita.idVariaveis.isEmpty() && receita.rotas.isEmpty()) {
        motorReceita.resolver(
            receita, normalizarIdFonte(fonte.endereco),
            cancelamento = cancelamento,
        )
    } else {
        val idCru = fonte.endereco.substringAfter("://", fonte.endereco).trim()
        val entrada = fonte.audio?.let { mapOf("audio" to it) } ?: emptyMap()
        motorReceita.resolver(receita, idCru, entrada, cancelamento)
    }
    // Grava nas duas chaves (esquema + final), inclusive vindo do
    // cache da receita, e lê de volta pelas duas.
    CabecalhosFonte.gravar(fonte.endereco, resolucao.endereco, resolucao.cabecalhosPlay)
    val cabecalhos = (CabecalhosFonte.ler(fonte.endereco) +
        CabecalhosFonte.ler(resolucao.endereco)).toMutableMap()
    fonte.referer?.let { cabecalhos["Referer"] = it }
    // Promove o User-Agent resolvido para agente (se a lista não declarou)
    // e tira do mapa para não duplicar nos motores.
    val uaResolvido = cabecalhos.entries
        .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
    cabecalhos.keys.removeAll { it.equals("User-Agent", ignoreCase = true) }
    return FonteResolvida(
        endereco = resolucao.endereco,
        cabecalhos = cabecalhos,
        agente = fonte.agente ?: uaResolvido,
        manifesto = manifestoEfetivo(
            manifestoReceita = receita.manifesto,
            manifestoLista = fonte.manifesto,
            enderecoFinal = resolucao.endereco,
            receitaAoVivo = receita.aoVivo,
        ),
    )
}

/**
 * Pré-resolver só vale para fonte de esquema com cache (VOD): Direto
 * não resolve, ao vivo gira e resolveria à toa, sem receita não há o
 * que aquecer. Falha do pré-resolver é silenciosa e não marca nada.
 */
fun fontePreResolvivel(
    fonte: Fonte?,
    receitas: Map<String, Receita>,
    motorReceita: MotorReceita,
): Boolean {
    if (fonte == null || fonte.direta) return false
    val receita = receitas[fonte.esquema] ?: return false
    val id = fonte.endereco.substringAfter("://", fonte.endereco).trim()
    return motorReceita.podeCachear(receita, id)
}

/** Fonte que tocou da última vez volta primeiro (ordem estável no resto). */
fun ordenarFontes(fontes: List<Fonte>, astroLembrado: String?): List<Fonte> {
    if (astroLembrado == null) return fontes
    val (lembradas, resto) = fontes.partition { it.astro == astroLembrado }
    return lembradas + resto
}

/**
 * Motivo curto da falha de uma fonte, em português e sem endereço
 * nem host: passo genérico da receita (embed, gateway, página…) +
 * causa traduzida. É o que a linha do Testar fontes mostra embaixo
 * do "Falhou" — print do resultado fecha o passo que caiu, em vez
 * de um "Falhou" mudo que obriga a chutar a próxima correção.
 */
fun motivoFalhaFonte(erro: Throwable): String {
    val cadeia = generateSequence(erro) { it.cause }.toList()
    val passo = cadeia.filterIsInstance<FalhaPassoReceita>()
        .firstOrNull()?.passo
    val causa = when {
        cadeia.any { it is HttpStatusReceita } ->
            "HTTP " + cadeia.filterIsInstance<HttpStatusReceita>().first().status
        cadeia.any { it is SocketTimeoutException } -> "tempo esgotado"
        cadeia.any { it is UnknownHostException } -> "endereço não encontrado"
        cadeia.any { it is ConnectException } -> "conexão recusada"
        cadeia.any { it is SSLException } -> "conexão segura recusada"
        cadeia.any { it is EOFException } -> "resposta cortada"
        cadeia.any { it is SocketException } -> "conexão cortada"
        cadeia.any { it is MalformedURLException } -> "endereço inválido"
        cadeia.any {
            it.message?.contains("não extraiu") == true ||
                it.message?.contains("não achou endereço") == true ||
                it.message?.contains("sem endereço final") == true
        } -> "resposta sem o vídeo"
        cadeia.any { it.message?.contains("sem candidatos") == true } ->
            "sem opções"
        cadeia.any {
            it.message?.contains("estourou o teto") == true ||
                it.message?.contains("prazo da resolução") == true
        } -> "tempo total esgotado"
        cadeia.any { it.message?.contains("fora do padrão") == true } ->
            "endereço fora do padrão"
        cadeia.any { it.message?.contains("manifesto sem") == true } ->
            "manifesto inválido"
        cadeia.any { it is Error } -> "erro interno"
        else -> "não respondeu"
    }
    val rotulo = passo?.let { rotuloPasso(it) }
    return if (rotulo != null) "no $rotulo · $causa" else causa
}

/** Nome do passo da receita em rótulo curto de tela. Passo é nome
 *  genérico da cadeia (nunca host); desconhecido cai no próprio nome
 *  limpo, sem inventar etapa. */
private fun rotuloPasso(passo: String): String = when {
    passo.startsWith("embed") -> "embed"
    passo == "gateway" -> "gateway"
    passo.endsWith("-validar") || passo == "validar" -> "sonda"
    passo in setOf("titulo", "indice", "detalhe", "episodio", "pagina") ->
        "página do título"
    passo in setOf("busca", "cruzamento", "id-externo", "confere") ->
        "busca do título"
    passo in setOf("streams", "player", "dados", "dados-player", "ajax",
        "watch", "watch-reserva", "midia", "video", "direto", "hash",
        "involucro", "dominios") -> "pedido do vídeo"
    passo.startsWith("opco") -> "opções"
    else -> passo.replace('-', ' ')
}

/**
 * Teste de fonte sem entrar no filme/canal: resolve e pede o início do
 * endereço final com os cabeçalhos de play. Devolve "OK", "Sem receita"
 * ou "Falhou · <motivo>" com passo e causa em português curto.
 * Nunca registra endereço em log/tela.
 */
fun testarFonte(
    fonte: Fonte,
    receitas: Map<String, Receita>,
    motorReceita: MotorReceita,
): String {
    if (!fonte.direta && receitas[fonte.esquema] == null) return "Sem receita"
    // Blindagem (regressão v0.2.1: "Testar fontes derrubando o app"):
    // receita nova pode lançar Error (memória, packer, regex), não só
    // Exception — Error escapava do catch e fechava o aplicativo.
    // Teste de fonte nunca derruba: qualquer falha vira "Falhou" na
    // linha, agora com o motivo junto.
    val resolvida = try {
        resolverFonte(fonte, receitas, motorReceita)
    } catch (e: Throwable) {
        return "Falhou · " + motivoFalhaFonte(e)
    }
    if (!resolvida.endereco.startsWith("http://") &&
        !resolvida.endereco.startsWith("https://")
    ) {
        return "Falhou · na sonda · endereço inválido"
    }
    return try {
        LimitePedidosRede.executar { sondarEndereco(resolvida) }
    } catch (e: Throwable) {
        "Falhou · na sonda · " + motivoFalhaFonte(e)
    }
}

private fun sondarEndereco(resolvida: FonteResolvida): String {
    // Redirect seguido na mão também na sonda: endereço final que
    // rebaixa https->http ou gira de host não vira "Falhou" aqui
    // enquanto o player abriria (mesma classe do motor, v0.2.28).
    var atual = resolvida.endereco
    var saltos = 0
    while (true) {
        val conn = URL(atual).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", resolvida.agente ?: Http.UA_NAVEGADOR)
            // Pede só o começo: servidor que ignora o Range não faz o
            // teste baixar o filme inteiro.
            conn.setRequestProperty("Range", "bytes=0-1023")
            for ((k, v) in resolvida.cabecalhos) conn.setRequestProperty(k, v)
            val codigo = conn.responseCode
            val salto = Http.decidirRedirect(
                codigo, "GET", conn.getHeaderField("Location"), atual,
            )
            if (salto != null) {
                if (++saltos > Http.MAX_SALTOS_REDIRECT) {
                    return "Falhou · na sonda · redirect demais"
                }
                atual = salto.endereco
                continue
            }
            return if (codigo in 200..399) {
                // Lê um pedaço para confirmar que o corpo vem.
                runCatching { conn.inputStream.use { it.read(ByteArray(1024)) } }
                "OK"
            } else {
                "Falhou · na sonda · HTTP $codigo"
            }
        } finally {
            conn.disconnect()
        }
    }
}

/**
 * Testa todas as fontes respondendo linha a linha, assim que cada
 * uma termina — nunca mudo esperando a lista inteira (relato da
 * v0.2.4: "o testa fontes não funciona mais": sequencial, com
 * receita lenta, parecia morto). No máximo 4 ao mesmo tempo, teto
 * de tempo por fonte, e qualquer Throwable vira "Falhou" na linha.
 * [aoResultado] é chamado na thread de quem chamou (UI).
 */
suspend fun testarFontesProgressivo(
    fontes: List<Fonte>,
    receitas: Map<String, Receita>,
    motorReceita: MotorReceita,
    tetoMsPorFonte: Long = 20_000,
    testar: (Fonte) -> String = { testarFonte(it, receitas, motorReceita) },
    aoResultado: (Int, String) -> Unit,
) {
    val semaforo = Semaphore(4)
    coroutineScope {
        fontes.mapIndexed { indice, fonte ->
            async {
                val resultado = semaforo.withPermit {
                    // Trabalho em job próprio: fonte travada em rede não
                    // segura a linha além do teto (o pedido morre nos
                    // timeouts de socket/receita, a tela responde já).
                    val trabalho = async(
                        Dispatchers.IO + kotlinx.coroutines.SupervisorJob(),
                    ) {
                        try {
                            testar(fonte)
                        } catch (e: CancellationException) {
                            "Falhou · tempo total esgotado"
                        } catch (e: Throwable) {
                            "Falhou · " + motivoFalhaFonte(e)
                        }
                    }
                    withTimeoutOrNull(
                        tetoTesteFonteMs(fonte, receitas, tetoMsPorFonte),
                    ) { trabalho.await() }
                        ?: "Falhou · tempo total esgotado"
                }
                aoResultado(indice, resultado)
            }
        }.awaitAll()
    }
}
