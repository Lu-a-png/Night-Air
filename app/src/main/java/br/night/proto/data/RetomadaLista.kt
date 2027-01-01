package br.night.proto.data

import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Checkpoint da atualização de uma lista (v0.2.30): sair do
 * aplicativo no meio não zera mais. Cada parte (letra) concluída é
 * gravada aqui, em arquivo, junto da impressão da lista (endereço +
 * versão + contagens declaradas). Ao reabrir, a atualização retoma
 * da parte seguinte; o que já baixou não baixa de novo. Se a lista
 * mudou no servidor no meio (impressão diferente), o checkpoint é
 * invalidado e só então recomeça, nomeando o motivo. Cancelar pelo
 * usuário limpa; erro de rede mantém.
 */
data class CheckpointLista(
    val listaId: String,
    val impressao: String,
    /** canais | filme | serie | filme-pronto | serie-pronto */
    val etapa: String,
    val letrasFilme: Set<String> = emptySet(),
    val letrasSerie: Set<String> = emptySet(),
    val canaisProntos: Boolean = false,
    /** Sub-ponto dentro da parte em andamento (séries é a etapa
     *  lenta): blocos com fim até este deslocamento já estão no
     *  banco temporário e não são reprocessados na retomada. */
    val parcialTipo: String? = null,
    val parcialLetra: String? = null,
    val parcialAteOffset: Long = 0L,
    val atualizadoEm: Long = 0L,
) {
    fun letrasDe(tipo: String): Set<String> =
        if (tipo == "filme") letrasFilme else letrasSerie

    fun comLetra(tipo: String, letra: String): CheckpointLista =
        if (tipo == "filme") {
            copy(etapa = "filme", letrasFilme = letrasFilme + letra, parcialTipo = null, parcialLetra = null, parcialAteOffset = 0L)
        } else {
            copy(etapa = "serie", letrasSerie = letrasSerie + letra, parcialTipo = null, parcialLetra = null, parcialAteOffset = 0L)
        }

    /** Partes que faltam baixar, na ordem; feitas não voltam. */
    fun letrasRestantes(tipo: String, todas: List<String>): List<String> =
        todas.filter { it !in letrasDe(tipo) }

    fun paraJson(): String = JSONObject().apply {
        put("listaId", listaId)
        put("impressao", impressao)
        put("etapa", etapa)
        put("letrasFilme", JSONArray(letrasFilme.sorted()))
        put("letrasSerie", JSONArray(letrasSerie.sorted()))
        put("canaisProntos", canaisProntos)
        put("parcialTipo", parcialTipo ?: JSONObject.NULL)
        put("parcialLetra", parcialLetra ?: JSONObject.NULL)
        put("parcialAteOffset", parcialAteOffset)
        put("atualizadoEm", atualizadoEm)
    }.toString()

    companion object {
        fun deJson(texto: String): CheckpointLista? = runCatching {
            val o = JSONObject(texto)
            fun letras(chave: String): Set<String> {
                val arr = o.optJSONArray(chave) ?: return emptySet()
                return (0 until arr.length()).map { arr.getString(it) }.toSet()
            }
            CheckpointLista(
                listaId = o.getString("listaId"),
                impressao = o.getString("impressao"),
                etapa = o.optString("etapa", "canais"),
                letrasFilme = letras("letrasFilme"),
                letrasSerie = letras("letrasSerie"),
                canaisProntos = o.optBoolean("canaisProntos"),
                parcialTipo = o.optString("parcialTipo").takeIf { it.isNotEmpty() },
                parcialLetra = o.optString("parcialLetra").takeIf { it.isNotEmpty() },
                parcialAteOffset = o.optLong("parcialAteOffset"),
                atualizadoEm = o.optLong("atualizadoEm"),
            )
        }.getOrNull()
    }
}

/** Impressão da lista: mudou versão/contagem/endereço, mudou ela. */
fun impressaoLista(base: String, indice: IndiceNight1): String {
    val bruto = listOf(
        base,
        indice.versao.orEmpty(),
        indice.canaisDeclarados?.toString().orEmpty(),
        indice.filmesDeclarados?.toString().orEmpty(),
        indice.seriesDeclaradas?.toString().orEmpty(),
    ).joinToString("|")
    return MessageDigest.getInstance("SHA-256")
        .digest(bruto.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

enum class DecisaoRetomada { NOVA, RETOMAR, LISTA_MUDOU, OUTRA_LISTA }

/**
 * O que fazer com um checkpoint achado ao começar uma atualização:
 * mesma lista e mesma impressão retoma; impressão diferente é lista
 * que mudou no meio (recomeça nomeando); checkpoint de outra lista
 * não serve para esta.
 */
fun decisaoRetomada(
    checkpoint: CheckpointLista?,
    listaId: String,
    impressao: String,
): DecisaoRetomada = when {
    checkpoint == null -> DecisaoRetomada.NOVA
    checkpoint.listaId != listaId -> DecisaoRetomada.OUTRA_LISTA
    checkpoint.impressao != impressao -> DecisaoRetomada.LISTA_MUDOU
    else -> DecisaoRetomada.RETOMAR
}

/** Frase visível da retomada, com a parte de onde continua. */
fun fraseRetomada(oQue: String, parte: Int, total: Int): String =
    "Retomando atualização… $oQue: parte $parte de $total"

/** Guarda do checkpoint em arquivo, escrita atômica (tmp + rename). */
class ArmazemCheckpoint(private val pasta: File) {
    private val arquivo = File(pasta, "retomada-lista.json")

    fun ler(): CheckpointLista? {
        if (!arquivo.isFile) return null
        return CheckpointLista.deJson(
            runCatching { arquivo.readText() }.getOrNull() ?: return null,
        )
    }

    fun salvar(checkpoint: CheckpointLista) {
        pasta.mkdirs()
        val tmp = File(pasta, "retomada-lista.tmp.json")
        tmp.writeText(
            checkpoint.copy(atualizadoEm = System.currentTimeMillis())
                .paraJson(),
        )
        if (!tmp.renameTo(arquivo)) {
            arquivo.delete()
            check(tmp.renameTo(arquivo)) { "não consegui gravar a retomada" }
        }
    }

    fun limpar() {
        arquivo.delete()
        File(pasta, "retomada-lista.tmp.json").delete()
    }
}

/** Cancelamento pedido pela pessoa: limpa checkpoint, sem erro. */
class CancelamentoLista : Exception("atualização cancelada")

/** Falha com a etapa onde aconteceu, p/ motivo visível sem host. */
class EtapaAtualizacaoException(
    val etapa: String,
    causa: Throwable,
) : Exception(null, causa)

/**
 * Checkpoint são: etapa conhecida, letras válidas e sub-ponto
 * coerente. Checkpoint inválido/velho não pode prender a pessoa
 * num "toque para retomar" que falha sempre — recomeça limpo
 * nomeando o motivo (v0.2.31).
 */
fun checkpointValido(
    checkpoint: CheckpointLista,
    letrasValidas: List<String>,
): Boolean {
    if (checkpoint.listaId.isBlank() || checkpoint.impressao.isBlank()) {
        return false
    }
    if (checkpoint.etapa !in setOf(
            "canais", "filme", "serie", "filme-pronto", "serie-pronto",
        )
    ) return false
    val validas = letrasValidas.toSet()
    if (!validas.containsAll(checkpoint.letrasFilme)) return false
    if (!validas.containsAll(checkpoint.letrasSerie)) return false
    if (checkpoint.parcialAteOffset < 0L) return false
    val parcialTipo = checkpoint.parcialTipo
    val parcialLetra = checkpoint.parcialLetra
    if ((parcialTipo == null) != (parcialLetra == null)) return false
    if (parcialTipo != null) {
        if (parcialTipo !in setOf("filme", "serie")) return false
        if (parcialLetra !in validas) return false
        // Parte já marcada feita não tem sub-ponto vivo.
        if (parcialLetra in checkpoint.letrasDe(parcialTipo)) return false
    }
    return true
}

/** Rede que vale repetir: timeout/queda/5xx sim; 4xx não. */
fun deveRetentarRede(erro: Throwable): Boolean {
    var atual: Throwable? = erro
    while (atual != null) {
        if (atual is CancelamentoLista) return false
        if (atual is IOException) {
            val msg = atual.message.orEmpty()
            val http = msg.removePrefix("HTTP ")
                .takeIf { it != msg }?.trim()?.take(3)?.toIntOrNull()
            if (http != null) return http == 408 || http == 429 || http >= 500
            return true
        }
        atual = atual.cause
    }
    return false
}

/**
 * Motivo visível da falha em português curto: etapa + causa, sem
 * endereço/host. Nunca o genérico sozinho (v0.2.31).
 */
fun fraseErroAtualizacao(erro: Throwable): String {
    val etapa = (erro as? EtapaAtualizacaoException)?.etapa
    var atual: Throwable? = erro
    var causa = "erro inesperado"
    while (atual != null) {
        val msg = atual.message.orEmpty()
        causa = when {
            atual is SocketTimeoutException ||
                msg.contains("timeout", ignoreCase = true) ->
                "a rede demorou demais para responder"
            atual is UnknownHostException ->
                "sem conexão com a internet"
            atual is SSLException ->
                "conexão segura recusada"
            msg.startsWith("HTTP ") ->
                "o servidor respondeu ${msg.removePrefix("HTTP ")}"
            atual.javaClass.simpleName.contains("SQLite") &&
                (msg.contains("corrupt", ignoreCase = true) ||
                    msg.contains("malformed", ignoreCase = true) ||
                    msg.contains("no such table", ignoreCase = true)) ->
                "arquivo temporário danificado"
            atual.javaClass.simpleName.contains("SQLite") ->
                "falha ao gravar no aparelho (espaço?)"
            msg.contains("No space", ignoreCase = true) ->
                "sem espaço livre no aparelho"
            atual is IOException -> "a conexão caiu no meio"
            msg.isNotBlank() && !msg.contains("://") -> msg
            else -> causa
        }
        if (causa != "erro inesperado") break
        atual = atual.cause
    }
    val onde = etapa?.let { " em $it" }.orEmpty()
    return "Não consegui importar$onde: $causa. " +
        "Toque em Atualizar para retomar de onde parou."
}
