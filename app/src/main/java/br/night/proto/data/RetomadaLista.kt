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
    /** Nome do banco temporário de cada etapa. A autocura usa nome
     *  único por tentativa: apagar o temporário danificado pode
     *  falhar em silêncio (arquivo aberto/travado) e reabrir o mesmo
     *  nome repetia a mesma falha em loop (v0.2.33). */
    val tmpFilme: String? = null,
    val tmpSerie: String? = null,
) {
    fun tmpDe(tipo: String): String =
        (if (tipo == "filme") tmpFilme else tmpSerie)
            ?: "$tipo.tmp.db"

    fun comTmp(tipo: String, nome: String?): CheckpointLista =
        if (tipo == "filme") copy(tmpFilme = nome)
        else copy(tmpSerie = nome)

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
        put("tmpFilme", tmpFilme ?: JSONObject.NULL)
        put("tmpSerie", tmpSerie ?: JSONObject.NULL)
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
                tmpFilme = o.optString("tmpFilme")
                    .takeIf { it.isNotEmpty() },
                tmpSerie = o.optString("tmpSerie")
                    .takeIf { it.isNotEmpty() },
            )
        }.getOrNull()
    }
}

/** Impressão da lista: mudou versão/contagem/endereço, mudou ela. */
fun impressaoLista(
    base: String,
    indice: IndiceNight1,
    tipos: Set<String> = TiposLista.TODOS,
): String {
    val bruto = listOf(
        base,
        TiposLista.ORDEM.filter { it in tipos }.joinToString(","),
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
    if (!nomeTemporarioValido("filme", checkpoint.tmpFilme)) return false
    if (!nomeTemporarioValido("serie", checkpoint.tmpSerie)) return false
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

/** Sem espaço de verdade, com quanto falta liberar (v0.2.32). */
class SemEspacoException(val faltaBytes: Long) :
    Exception("sem espaço livre no aparelho")

fun formatarMB(bytes: Long): String {
    val mb = (bytes + 1024L * 1024L - 1) / (1024L * 1024L)
    return "$mb MB"
}

/**
 * Espaço adicional que a atualização ainda precisa no pico: o
 * temporário final tem tamanho parecido com o catálogo vigente
 * (bancos + cache de séries), menos o temporário que já está no
 * disco, com margem de 10%. Na primeira importação, sem vigente,
 * estima pelos títulos declarados (filme ~1 KB no banco, série
 * ~8,5 KB contando o cache de episódios).
 */
fun espacoAdicionalNecessario(
    vigenteBytes: Long,
    temporarioBytes: Long,
    filmesDeclarados: Int = 0,
    seriesDeclaradas: Int = 0,
): Long {
    val estimado = if (vigenteBytes > 0) {
        vigenteBytes * 11 / 10
    } else {
        filmesDeclarados.toLong() * 1024L +
            seriesDeclaradas.toLong() * 8704L
    }
    return (estimado - temporarioBytes).coerceAtLeast(0L)
}

/** Quanto falta liberar; 0 quando cabe. */
fun faltaLiberarBytes(necessarioAdicional: Long, livreBytes: Long): Long =
    (necessarioAdicional - livreBytes).coerceAtLeast(0L)

/**
 * Causa de falha de gravação nomeada pelo que ela é: espaço só
 * quando é espaço (disco cheio), duplicado/danificado/travado com
 * o próprio nome. Antes qualquer falha do banco temporário virava
 * "espaço?" e prendia a pessoa num loop sem saída (v0.2.32).
 */
fun causaGravacao(erro: Throwable): String? {
    var atual: Throwable? = erro
    while (atual != null) {
        val nome = atual.javaClass.simpleName
        val msg = atual.message.orEmpty()
        val causa = when {
            atual is SemEspacoException ->
                "sem espaço livre no aparelho; libere pelo menos " +
                    formatarMB(atual.faltaBytes)
            nome == "SQLiteFullException" ||
                msg.contains("database or disk is full", true) ||
                msg.contains("no space", true) ||
                msg.contains("ENOSPC", true) ->
                "sem espaço livre no aparelho"
            nome == "SQLiteConstraintException" ||
                msg.contains("constraint", true) ->
                "registro duplicado ao retomar"
            msg.contains("corrupt", true) ||
                msg.contains("malformed", true) ||
                msg.contains("not a database", true) ||
                msg.contains("no such table", true) ||
                msg.contains("no such column", true) ||
                msg.contains("has no column", true) ->
                "arquivo temporário danificado"
            nome == "SQLiteDatabaseLockedException" ||
                msg.contains("database is locked", true) ||
                msg.contains("database table is locked", true) ->
                "arquivo temporário em uso por outra atualização"
            nome == "SQLiteReadOnlyDatabaseException" ||
                msg.contains("readonly", true) ||
                msg.contains("read-only", true) ->
                "arquivo temporário travado para gravação"
            nome == "SQLiteCantOpenDatabaseException" ||
                msg.contains("unable to open", true) ->
                "não consegui abrir o arquivo temporário"
            nome.contains("SQLite") ->
                "falha no arquivo temporário do catálogo"
            else -> null
        }
        if (causa != null) return causa
        atual = atual.cause
    }
    return null
}

/** Falha que refazer a etapa do zero pode curar (não é espaço). */
fun gravacaoCuravelRefazendo(erro: Throwable): Boolean {
    val causa = causaGravacao(erro) ?: return false
    return !causa.startsWith("sem espaço")
}

/**
 * Motivo visível da falha em português curto: etapa + causa, sem
 * endereço/host. Nunca o genérico sozinho (v0.2.31).
 */
fun fraseErroAtualizacao(erro: Throwable): String {
    (erro as? FalhaFinalAtualizacaoException)?.let { return it.frase }
    val etapa = (erro as? EtapaAtualizacaoException)?.etapa
    var atual: Throwable? = erro
    var causa = causaGravacao(erro) ?: "erro inesperado"
    while (causa == "erro inesperado" && atual != null) {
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

/** Nome de temporário seguro: só o nome, da própria etapa. */
fun nomeTemporarioValido(tipo: String, nome: String?): Boolean {
    if (nome == null) return true
    return nome.matches(Regex("$tipo\\.tmp[-A-Za-z0-9]*\\.db"))
}

/** Nome único que ainda não existe na pasta (autocura v0.2.33). */
fun nomeTemporarioUnico(
    tipo: String,
    existentes: Set<String>,
    agora: Long,
): String {
    var candidato = "$tipo.tmp-$agora.db"
    var n = 1
    while (candidato in existentes) {
        candidato = "$tipo.tmp-$agora-${n++}.db"
    }
    return candidato
}

/** Apaga banco temporário e os acompanhantes dele. */
fun apagarBancoTemporario(arquivo: File) {
    arquivo.delete()
    File(arquivo.path + "-journal").delete()
    File(arquivo.path + "-wal").delete()
    File(arquivo.path + "-shm").delete()
}

/**
 * Troca com restauração: se o novo não entrar, o vigente volta
 * pro lugar. Antes, falha no rename deixava o destino vazio e a
 * limpeza de `.old` apagava a única cópia (v0.2.33).
 */
fun trocarArquivoSeguro(novo: File, destino: File): Boolean {
    val velho = File(destino.path + ".old")
    velho.delete()
    val tinhaDestino = destino.exists()
    if (tinhaDestino && !destino.renameTo(velho)) return false
    if (!novo.renameTo(destino)) {
        if (tinhaDestino) velho.renameTo(destino)
        return false
    }
    velho.delete()
    return true
}

/**
 * Troca interrompida no meio: destino sumiu e `.old` é a única
 * cópia — volta pro lugar em vez de ser limpo como resto.
 */
fun recuperarTrocaInterrompida(destino: File): Boolean {
    val velho = File(destino.path + ".old")
    if (!destino.exists() && velho.exists()) {
        return velho.renameTo(destino)
    }
    return false
}

/** Schema mínimo do temporário; velho/incompleto é descartado. */
fun schemaTemporarioValido(
    tabelas: Set<String>,
    colunasTitulo: Set<String>,
): Boolean {
    val tabelasOk = tabelas.containsAll(
        setOf("titulo", "fonte", "colecao", "categoria", "meta"),
    )
    val colunasOk = colunasTitulo.containsAll(
        setOf("id", "titulo", "categoria", "letra", "arquivo",
            "bloco_offset", "bloco_len"),
    )
    return tabelasOk && colunasOk
}

/** Falha final já com a frase pronta (último recurso nomeado). */
class FalhaFinalAtualizacaoException(val frase: String) :
    Exception(frase)
