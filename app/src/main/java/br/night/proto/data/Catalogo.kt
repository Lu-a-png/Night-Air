package br.night.proto.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.os.StatFs
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.RandomAccessFile

data class ResultadoVod(val filmes: Int, val series: Int, val versao: String?)

/**
 * Catálogo local: SQLite (o do Android, sem dependência nova) com um
 * banco por seção — filmes troca atomicamente e já fica navegável
 * enquanto as séries importam; falha numa seção não apaga a outra nem
 * o catálogo vigente. Episódio NÃO vai para o banco: os series-*.txt
 * ficam em cache no disco e cada série guarda arquivo+offset+comprimento
 * do bloco, relido sob demanda ao abrir. Importação em fluxo, arquivo
 * por arquivo, bloco a bloco — nunca o catálogo inteiro na RAM.
 */
class Catalogo(contexto: Context) {

    companion object {
        val LETRAS: List<String> =
            listOf("23") + ('A'..'Z').map { it.toString() }
    }

    private val pasta = File(contexto.filesDir, "catalogo").apply { mkdirs() }
    private val abertos = mutableMapOf<String, SQLiteDatabase>()
    private val checkpoints = ArmazemCheckpoint(pasta)

    /** Cancelamento pedido pela pessoa, por lista (v0.2.30). */
    @Volatile
    private var cancelarListaId: String? = null

    fun pedirCancelamento(listaId: String) {
        cancelarListaId = listaId
    }

    /** Toque novo não herda cancelamento velho (v0.2.31). */
    fun limparCancelamento(listaId: String) {
        if (cancelarListaId == listaId) cancelarListaId = null
    }

    private fun conferirCancelamento(listaId: String?) {
        if (listaId != null && cancelarListaId == listaId) {
            throw CancelamentoLista()
        }
    }

    /** Checkpoint pendente (retomada automática ao reabrir). */
    fun checkpointPendente(): CheckpointLista? = checkpoints.ler()

    /** Cancelar limpa checkpoint e temporários; lista vigente fica. */
    fun cancelarRetomada(listaId: String) {
        if (checkpoints.ler()?.listaId == listaId) checkpoints.limpar()
        apagarTemporarios()
        if (cancelarListaId == listaId) cancelarListaId = null
    }

    private fun apagarTemporarios() {
        // Todos os temporários, inclusive os de nome único da
        // autocura e os acompanhantes -journal/-wal/-shm.
        pasta.listFiles().orEmpty()
            .filter {
                it.name.matches(
                    Regex("(filme|serie)\\.tmp[-A-Za-z0-9]*\\.db.*"),
                )
            }
            .forEach { it.delete() }
        File(pasta, "series-cache.tmp").deleteRecursively()
        File(pasta, "canais.tmp.txt").delete()
    }

    private fun tamanhoTemporarios(): Long =
        pasta.listFiles().orEmpty()
            .filter {
                it.name.matches(
                    Regex("(filme|serie)\\.tmp[-A-Za-z0-9]*\\.db"),
                )
            }
            .sumOf { it.length() }

    /** Restos de troca interrompida não ocupam o pico à toa. */
    private fun apagarVelhos() {
        // Troca interrompida: `.old` pode ser a única cópia do
        // vigente — recupera antes de limpar resto (v0.2.33).
        recuperarTrocaInterrompida(arquivoDb("filme"))
        recuperarTrocaInterrompida(arquivoDb("serie"))
        recuperarTrocaInterrompida(File(pasta, "canais.txt"))
        recuperarTrocaInterrompida(pastaCacheSeries())
        File(pasta, "filme.db.old").delete()
        File(pasta, "serie.db.old").delete()
        File(pasta, "canais.txt.old").delete()
        File(pasta, "series-cache.old").deleteRecursively()
    }

    private fun tamanhoDe(arquivo: File): Long = when {
        arquivo.isFile -> arquivo.length()
        arquivo.isDirectory -> arquivo.walkTopDown()
            .filter { it.isFile }.sumOf { it.length() }
        else -> 0L
    }

    /**
     * Pico de espaço da atualização: catálogo vigente + temporário
     * do tamanho dele. Se não couber, diz quanto liberar antes de
     * começar, em vez de falhar no meio em loop (v0.2.32).
     */
    private fun conferirEspaco(
        etapa: String,
        indice: IndiceNight1,
        soSeries: Boolean = false,
    ) {
        apagarVelhos()
        // Filmes já prontos: o pico que falta é só o de séries.
        val vigente = (if (soSeries) 0L else {
            tamanhoDe(arquivoDb("filme"))
        }) +
            tamanhoDe(arquivoDb("serie")) +
            tamanhoDe(pastaCacheSeries()) +
            tamanhoDe(File(pasta, "canais.txt"))
        val temporario = tamanhoTemporarios() +
            tamanhoDe(File(pasta, "series-cache.tmp"))
        val necessario = espacoAdicionalNecessario(
            vigente, temporario,
            indice.filmesDeclarados ?: 0,
            indice.seriesDeclaradas ?: 0,
        )
        val livre = runCatching {
            StatFs(pasta.path).availableBytes
        }.getOrDefault(Long.MAX_VALUE)
        val falta = faltaLiberarBytes(necessario, livre)
        if (falta > 0) {
            throw EtapaAtualizacaoException(
                etapa, SemEspacoException(falta),
            )
        }
    }

    private fun arquivoDb(tipo: String) = File(pasta, "$tipo.db")
    private fun pastaCacheSeries() = File(pasta, "series-cache")

    // ---------- canais (cache do canais.txt p/ abrir sem rede) ----------

    fun carregarCanaisCache(): ResultadoImportacao? {
        val arquivo = File(pasta, "canais.txt")
        if (!arquivo.isFile || arquivo.length() == 0L) return null
        val canais = mutableListOf<Canal>()
        arquivo.inputStream().use { entrada ->
            Night1Parser.parseCanais(InputStreamReader(entrada, Charsets.UTF_8)) { canais += it }
        }
        if (canais.isEmpty()) return null
        val versao = File(pasta, "canais.versao").takeIf { it.isFile }?.readText()?.trim()
        return ResultadoImportacao(canais, versao)
    }

    /**
     * Prepara a atualização: lê o índice, decide retomar/recomeçar e
     * grava o checkpoint inicial. Devolve o checkpoint em vigor e
     * se é retomada. Lista que mudou no meio invalida o checkpoint
     * e os temporários, nomeando no progresso.
     */
    fun prepararAtualizacao(
        listaId: String,
        link: String,
        indice: IndiceNight1,
        progresso: (String) -> Unit,
    ): Pair<CheckpointLista, Boolean> {
        val base = Importador.normalizarBase(link)
        val impressao = impressaoLista(base, indice)
        val achado = checkpoints.ler()
        if (achado != null && achado.listaId == listaId &&
            !checkpointValido(achado, LETRAS)
        ) {
            progresso(
                "O ponto de retomada estava inválido; " +
                    "recomeçando a atualização…",
            )
            checkpoints.limpar()
            apagarTemporarios()
            val novo = CheckpointLista(listaId, impressao, "canais")
            checkpoints.salvar(novo)
            return novo to false
        }
        return when (decisaoRetomada(achado, listaId, impressao)) {
            DecisaoRetomada.RETOMAR -> achado!! to true
            DecisaoRetomada.LISTA_MUDOU -> {
                progresso(
                    "A lista mudou desde a interrupção; " +
                        "recomeçando a atualização…",
                )
                checkpoints.limpar()
                apagarTemporarios()
                val novo = CheckpointLista(listaId, impressao, "canais")
                checkpoints.salvar(novo)
                novo to false
            }
            DecisaoRetomada.OUTRA_LISTA, DecisaoRetomada.NOVA -> {
                // Temporário sem checkpoint válido (inclusive de
                // versão antiga do aplicativo) não é reaproveitado.
                apagarTemporarios()
                val novo = CheckpointLista(listaId, impressao, "canais")
                checkpoints.salvar(novo)
                novo to false
            }
        }
    }

    fun concluirAtualizacao(listaId: String) {
        if (checkpoints.ler()?.listaId == listaId) checkpoints.limpar()
        if (cancelarListaId == listaId) cancelarListaId = null
    }

    fun importarCanais(
        link: String,
        listaId: String? = null,
        checkpoint: CheckpointLista? = null,
    ): ResultadoImportacao {
        val base = Importador.normalizarBase(link)
        val indice = lerIndice(base)
        if (checkpoint?.canaisProntos == true) {
            carregarCanaisCache()?.let { return it }
        }
        val temporario = File(pasta, "canais.tmp.txt")
        val conn = Http.abrirStream(base + "canais.txt")
        try {
            conn.inputStream.use { entrada ->
                temporario.outputStream().use { saida ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        conferirCancelamento(listaId)
                        val lidos = entrada.read(buffer)
                        if (lidos == -1) break
                        saida.write(buffer, 0, lidos)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        val canais = mutableListOf<Canal>()
        temporario.inputStream().use { entrada ->
            Night1Parser.parseCanais(InputStreamReader(entrada, Charsets.UTF_8)) { canais += it }
        }
        check(canais.isNotEmpty()) { "nenhum canal no canais.txt" }
        trocarArquivo(temporario, File(pasta, "canais.txt"))
        File(pasta, "canais.versao").writeText(indice.versao.orEmpty())
        if (checkpoint != null) {
            checkpoints.salvar(
                checkpoint.copy(etapa = "filme", canaisProntos = true),
            )
        }
        return ResultadoImportacao(canais, indice.versao)
    }

    fun lerIndice(link: String): IndiceNight1 {
        val base = Importador.normalizarBase(link)
        var ultimo: Exception? = null
        for (tentativa in 1..3) {
            try {
                val conn = Http.abrirStream(base + "indice.txt")
                try {
                    return Night1Parser.parseIndice(
                        InputStreamReader(conn.inputStream, Charsets.UTF_8),
                    )
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                ultimo = e
                if (!deveRetentarRede(e) || tentativa == 3) break
                Thread.sleep(2000L * tentativa)
            }
        }
        throw EtapaAtualizacaoException(
            "lendo o índice da lista", ultimo!!,
        )
    }

    // ---------- importação VOD ----------

    fun importarVod(
        link: String,
        progresso: (String) -> Unit,
        aoFilmesProntos: () -> Unit = {},
        listaId: String? = null,
        checkpoint: CheckpointLista? = null,
        retomando: Boolean = false,
    ): ResultadoVod {
        val base = Importador.normalizarBase(link)
        val indice = lerIndice(base)
        check(indice.filmesDeclarados != null || indice.seriesDeclaradas != null) {
            "esta lista não declara filmes/séries"
        }
        var atual = checkpoint ?: CheckpointLista(
            listaId.orEmpty(), impressaoLista(base, indice), "filme",
        )
        conferirEspaco(
            "filmes", indice,
            soSeries = atual.etapa in setOf("serie", "serie-pronto"),
        )
        val filmes = if (atual.etapa in setOf("serie", "serie-pronto") &&
            !File(pasta, atual.tmpDe("filme")).exists() &&
            total("filme") > 0
        ) {
            // Filmes já trocaram antes da interrupção: não rebaixa.
            progresso("Retomando atualização… filmes já prontos")
            total("filme")
        } else {
            if (retomando && atual.letrasFilme.isNotEmpty()) {
                progresso(
                    fraseRetomada(
                        "filmes",
                        atual.letrasFilme.size + 1,
                        LETRAS.size,
                    ),
                )
            } else {
                progresso("Importando filmes…")
            }
            importarTipo(
                base, "filme", indice.versao, atual, listaId,
                aviso = progresso,
            ) { feito, total ->
                progresso(fraseProgressoImportacao("filmes", feito, total))
            }.also { atual = checkpoints.ler() ?: atual }
        }
        aoFilmesProntos()
        progresso("Filmes importados (${formatarNumero(filmes)}). Importando séries…")
        if (retomando && atual.letrasSerie.isNotEmpty()) {
            progresso(
                fraseRetomada(
                    "séries",
                    atual.letrasSerie.size + 1,
                    LETRAS.size,
                ),
            )
        }
        val series = importarTipo(
            base, "serie", indice.versao, atual, listaId,
            aviso = progresso,
        ) { feito, total ->
            progresso(fraseProgressoImportacao("séries", feito, total))
        }
        return ResultadoVod(filmes, series, indice.versao)
    }

    /**
     * Temporário danificado (processo morto com journal em memória
     * pode deixar o banco temporário inconsistente) não prende a
     * retomada em loop: apaga só o temporário desta etapa, zera as
     * letras dela no checkpoint e refaz a etapa nomeando o motivo.
     * A lista vigente não é tocada (v0.2.31).
     */
    private fun importarTipo(
        base: String,
        tipo: String,
        versao: String?,
        checkpointInicial: CheckpointLista,
        listaId: String?,
        aviso: (String) -> Unit = {},
        progresso: (Int, Int) -> Unit,
    ): Int {
        val nomeTipo = if (tipo == "filme") "filmes" else "séries"
        return try {
            importarTipoUmaVez(
                base, tipo, versao, checkpointInicial, listaId, progresso,
            )
        } catch (e: Exception) {
            if (e is CancelamentoLista) throw e
            if (causaGravacao(e) == null) throw e
            if (!gravacaoCuravelRefazendo(e)) {
                throw EtapaAtualizacaoException(nomeTipo, e)
            }
            // Autocura com nome ÚNICO (v0.2.33): apagar o
            // temporário danificado pode falhar em silêncio
            // (aberto/travado/acompanhante -journal preso) e
            // reabrir o mesmo nome repetia a falha em loop.
            aviso(
                "Arquivo temporário de $nomeTipo com problema; " +
                    "recomeçando esta etapa…",
            )
            fecharAberto(tipo)
            apagarBancoTemporario(
                File(pasta, checkpointInicial.tmpDe(tipo)),
            )
            if (tipo == "serie") {
                File(pasta, "series-cache.tmp").deleteRecursively()
            }
            val existentes = pasta.listFiles().orEmpty()
                .map { it.name }.toSet()
            val limpo = checkpointInicial.copy(
                etapa = tipo,
                letrasFilme = if (tipo == "filme") {
                    emptySet()
                } else {
                    checkpointInicial.letrasFilme
                },
                letrasSerie = if (tipo == "serie") {
                    emptySet()
                } else {
                    checkpointInicial.letrasSerie
                },
                parcialTipo = null, parcialLetra = null,
                parcialAteOffset = 0L,
            ).comTmp(
                tipo,
                nomeTemporarioUnico(
                    tipo, existentes, System.currentTimeMillis(),
                ),
            )
            checkpoints.salvar(limpo)
            try {
                importarTipoUmaVez(
                    base, tipo, versao, limpo, listaId, progresso,
                )
            } catch (e2: Exception) {
                if (e2 is CancelamentoLista) throw e2
                if (causaGravacao(e2) == null ||
                    !gravacaoCuravelRefazendo(e2)
                ) {
                    throw e2
                }
                // Último recurso honesto: temporários e ponto de
                // retomada apagados, lista vigente intacta. O
                // próximo toque reimporta do zero em vez de
                // retomar pro mesmo erro (v0.2.33).
                fecharAberto(tipo)
                apagarTemporarios()
                checkpoints.limpar()
                throw FalhaFinalAtualizacaoException(
                    "Não consegui importar em $nomeTipo: " +
                        (causaGravacao(e2) ?: "falha no temporário") +
                        ". Apaguei o arquivo temporário; toque em " +
                        "Atualizar para reimportar do zero. A lista " +
                        "atual continua como estava.",
                )
            }
        }
    }

    private fun importarTipoUmaVez(
        base: String,
        tipo: String,
        versao: String?,
        checkpointInicial: CheckpointLista,
        listaId: String?,
        progresso: (Int, Int) -> Unit,
    ): Int {
        val prefixo = if (tipo == "filme") "filmes" else "series"
        val nomeTipo = if (tipo == "filme") "filmes" else "séries"
        val dbTmp = File(pasta, checkpointInicial.tmpDe(tipo))
        val cacheTmp = File(pasta, "series-cache.tmp")
        var checkpoint = checkpointInicial

        // Etapa já pronta antes da interrupção: só falta trocar.
        if (checkpoint.etapa == "$tipo-pronto") {
            if (dbTmp.exists()) {
                try {
                    trocarBanco(tipo, dbTmp, cacheTmp)
                } catch (e: Exception) {
                    throw EtapaAtualizacaoException(
                        "$nomeTipo · trocando o temporário", e,
                    )
                }
            }
            val totalPronto = total(tipo)
            if (totalPronto > 0) return totalPronto
            // Troca não aconteceu e temporário sumiu: refaz a etapa.
            checkpoint = checkpoint.copy(
                etapa = tipo,
                letrasFilme = if (tipo == "filme") {
                    emptySet()
                } else {
                    checkpoint.letrasFilme
                },
                letrasSerie = if (tipo == "serie") {
                    emptySet()
                } else {
                    checkpoint.letrasSerie
                },
                parcialTipo = null, parcialLetra = null,
                parcialAteOffset = 0L,
            )
            checkpoints.salvar(checkpoint)
        }

        val retomandoTipo = dbTmp.exists() &&
            checkpoint.letrasDe(tipo).isNotEmpty()
        if (!dbTmp.exists() && checkpoint.letrasDe(tipo).isNotEmpty()) {
            // Checkpoint sem temporário não prova nada: refaz a etapa.
            checkpoint = checkpoint.copy(
                letrasFilme = if (tipo == "filme") {
                    emptySet()
                } else {
                    checkpoint.letrasFilme
                },
                letrasSerie = if (tipo == "serie") {
                    emptySet()
                } else {
                    checkpoint.letrasSerie
                },
                parcialTipo = null, parcialLetra = null,
                parcialAteOffset = 0L,
            )
            checkpoints.salvar(checkpoint)
        }
        if (tipo == "serie" && !retomandoTipo) {
            cacheTmp.deleteRecursively()
        }
        if (tipo == "serie") cacheTmp.mkdirs()
        val existiaTmp = dbTmp.exists() && dbTmp.length() > 0
        var fase = "abrindo o temporário"
        val db = try {
            SQLiteDatabase.openOrCreateDatabase(dbTmp, null)
        } catch (e: SQLiteException) {
            throw EtapaAtualizacaoException(
                "$nomeTipo · $fase", e,
            )
        }
        try {
            // Banco temporário descartável: sem fsync por lote e
            // índices só no fim (manter índice a cada inserção era
            // custo escondido, sobretudo em séries).
            db.execSQL("PRAGMA synchronous=OFF")
            // journal_mode devolve linha: rawQuery, não execSQL.
            db.rawQuery("PRAGMA journal_mode=MEMORY", null)
                .use { it.moveToFirst() }
            db.execSQL("PRAGMA temp_store=MEMORY")
            val tabelas = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table'",
                null,
            ).use { c ->
                buildSet { while (c.moveToNext()) add(c.getString(0)) }
            }
            if ("titulo" !in tabelas) {
                criarTabelas(db, comIndices = false)
                db.execSQL("PRAGMA user_version=1")
            } else {
                // Temporário de versão anterior/incompleto: schema
                // conferido antes de gravar; inválido vira autocura
                // com nome único, não erro repetido (v0.2.33).
                val colunas = db.rawQuery(
                    "PRAGMA table_info(titulo)", null,
                ).use { c ->
                    buildSet {
                        while (c.moveToNext()) add(c.getString(1))
                    }
                }
                if (!schemaTemporarioValido(tabelas, colunas)) {
                    throw SQLiteException(
                        "database disk image is malformed",
                    )
                }
                db.execSQL("PRAGMA user_version=1")
            }
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_titulo_letra_offset " +
                    "ON titulo(letra, bloco_offset)",
            )
            if (existiaTmp) {
                // Sempre que reaproveita temporário, confere —
                // não só com letras feitas (v0.2.33).
                val integro = db.rawQuery(
                    "PRAGMA quick_check(1)", null,
                ).use { c ->
                    c.moveToFirst() &&
                        c.getString(0).equals("ok", ignoreCase = true)
                }
                if (!integro) {
                    throw SQLiteException(
                        "database disk image is malformed",
                    )
                }
            }
            fase = "gravando"
            for ((indiceLetra, letra) in LETRAS.withIndex()) {
                if (letra in checkpoint.letrasDe(tipo)) continue
                conferirCancelamento(listaId)
                progresso(indiceLetra + 1, LETRAS.size)
                val nomeArquivo = "$prefixo-$letra.txt"
                // Parte com repetição: queda de rede no meio da
                // letra tenta de novo do sub-ponto confirmado,
                // antes de desistir (v0.2.31).
                var tentativa = 0
                while (true) {
                    tentativa++
                    val pularAte = if (checkpoint.parcialTipo == tipo &&
                        checkpoint.parcialLetra == letra
                    ) {
                        checkpoint.parcialAteOffset
                    } else {
                        0L
                    }
                    try {
                        apagarParcial(db, letra, pularAte)
                        val conn = try {
                            Http.abrirStream(base + nomeArquivo)
                        } catch (e: IOException) {
                            if (e.message == "HTTP 404") {
                                checkpoint = checkpoint.comLetra(tipo, letra)
                                checkpoints.salvar(checkpoint)
                                break // letra ausente: pula
                            }
                            throw e
                        }
                        try {
                            val destinoCache =
                                if (tipo == "serie") {
                                    File(cacheTmp, nomeArquivo)
                                } else {
                                    null
                                }
                            var naTransacao = 0
                            var desdeCheckpoint = 0
                            db.beginTransaction()
                            try {
                                lerBlocos(
                                    conn.inputStream,
                                    destinoCache,
                                    pularAteOffset = pularAte,
                                    conferir = {
                                        conferirCancelamento(listaId)
                                    },
                                ) { bloco, offset, len ->
                                    inserir(
                                        db, bloco, letra,
                                        nomeArquivo, offset, len,
                                    )
                                    if (++naTransacao >= 5000) {
                                        db.setTransactionSuccessful()
                                        db.endTransaction()
                                        db.beginTransaction()
                                        naTransacao = 0
                                    }
                                    if (++desdeCheckpoint >= 250) {
                                        db.setTransactionSuccessful()
                                        db.endTransaction()
                                        checkpoint = checkpoint.copy(
                                            etapa = tipo,
                                            parcialTipo = tipo,
                                            parcialLetra = letra,
                                            parcialAteOffset = offset + len,
                                        )
                                        checkpoints.salvar(checkpoint)
                                        db.beginTransaction()
                                        naTransacao = 0
                                        desdeCheckpoint = 0
                                    }
                                }
                                db.setTransactionSuccessful()
                            } finally {
                                db.endTransaction()
                            }
                        } finally {
                            conn.disconnect()
                        }
                        checkpoint = checkpoint.comLetra(tipo, letra)
                        checkpoints.salvar(checkpoint)
                        break
                    } catch (e: CancelamentoLista) {
                        throw e
                    } catch (e: SQLiteException) {
                        throw e
                    } catch (e: Exception) {
                        // Recarrega o sub-ponto que avançou nesta
                        // tentativa para a próxima não reprocessar.
                        checkpoints.ler()?.let { checkpoint = it }
                        if (!deveRetentarRede(e) || tentativa >= 3) {
                            throw EtapaAtualizacaoException(
                                (if (tipo == "filme") {
                                    "filmes"
                                } else {
                                    "séries"
                                }) + ": parte ${indiceLetra + 1} " +
                                    "de ${LETRAS.size}",
                                e,
                            )
                        }
                        conferirCancelamento(listaId)
                        Thread.sleep(2000L * tentativa)
                    }
                }
            }
            fase = "conferindo o temporário"
            val total = db.rawQuery(
                "SELECT COUNT(*) FROM titulo", null,
            ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            check(total > 0) { "nenhum título de $tipo na lista" }
            db.beginTransaction()
            try {
                db.execSQL("DELETE FROM categoria")
                db.execSQL(
                    "INSERT INTO categoria(nome,total) " +
                        "SELECT categoria, COUNT(*) FROM titulo " +
                        "GROUP BY categoria",
                )
                db.execSQL("DELETE FROM meta")
                val meta = mapOf(
                    "versao" to versao.orEmpty(),
                    "total" to total.toString(),
                    "importado_em" to System.currentTimeMillis().toString(),
                )
                for ((k, v) in meta) {
                    db.insertOrThrow("meta", null, ContentValues().apply {
                        put("chave", k); put("valor", v)
                    })
                }
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS idx_titulo_cat " +
                        "ON titulo(categoria, titulo_norm)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS idx_titulo_norm " +
                        "ON titulo(titulo_norm)",
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            db.close()
            fase = "trocando o temporário"
            // Marca pronta ANTES da troca: morrer entre marcar e
            // trocar retoma só trocando, sem rebaixar a etapa.
            checkpoint = checkpoint.copy(
                etapa = if (tipo == "filme") "serie" else "serie-pronto",
                parcialTipo = null, parcialLetra = null,
                parcialAteOffset = 0L,
            )
            // Nome do temporário fica no checkpoint até a troca
            // acontecer: morrer antes retoma trocando o arquivo
            // certo, mesmo com nome único da autocura.
            if (tipo == "serie") checkpoints.salvar(checkpoint)
            trocarBanco(tipo, dbTmp, cacheTmp)
            checkpoint = checkpoint.comTmp(tipo, null)
            if (tipo == "filme") checkpoints.salvar(checkpoint)
            return total
        } catch (e: Exception) {
            runCatching { db.close() }
            // Erro/cancelamento NÃO apaga temporário nem checkpoint:
            // é o que permite retomar. Cancelar pela pessoa limpa
            // em cancelarRetomada, chamado pela tela. Falha do
            // temporário sai nomeada com a fase interna (v0.2.33).
            if (e is SQLiteException) {
                throw EtapaAtualizacaoException(
                    "$nomeTipo · $fase", e,
                )
            }
            if (e is IllegalStateException &&
                fase == "trocando o temporário"
            ) {
                throw EtapaAtualizacaoException(
                    "$nomeTipo · $fase", e,
                )
            }
            throw e
        }
    }

    /** Apaga linhas da letra além do sub-ponto confirmado. */
    private fun apagarParcial(db: SQLiteDatabase, letra: String, ate: Long) {
        db.beginTransaction()
        try {
            val onde = "letra=? AND bloco_offset>=?"
            val args = arrayOf(letra, ate.toString())
            db.execSQL(
                "DELETE FROM fonte WHERE titulo_id IN " +
                    "(SELECT id FROM titulo WHERE $onde)",
                args,
            )
            db.execSQL(
                "DELETE FROM colecao WHERE titulo_id IN " +
                    "(SELECT id FROM titulo WHERE $onde)",
                args,
            )
            db.execSQL("DELETE FROM titulo WHERE $onde", args)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun fecharAberto(tipo: String) {
        synchronized(abertos) {
            runCatching { abertos.remove(tipo)?.close() }
        }
    }

    private fun trocarBanco(tipo: String, dbTmp: File, cacheTmp: File) {
        fecharAberto(tipo)
        trocarArquivo(dbTmp, arquivoDb(tipo))
        if (tipo == "serie" && cacheTmp.exists()) {
            val vigente = pastaCacheSeries()
            val velho = File(pasta, "series-cache.old")
            velho.deleteRecursively()
            val tinhaVigente = vigente.exists()
            if (tinhaVigente && !vigente.renameTo(velho)) {
                check(false) { "não consegui trocar o cache de séries" }
            }
            if (!cacheTmp.renameTo(vigente)) {
                if (tinhaVigente) velho.renameTo(vigente)
                check(false) { "não consegui trocar o cache de séries" }
            }
            velho.deleteRecursively()
        }
    }

    /**
     * Lê o arquivo em fluxo linha a linha (contando bytes p/ offset do
     * bloco), opcionalmente gravando os bytes crus no cache, e emite
     * cada bloco parseado com seu offset/comprimento no arquivo.
     */
    private fun lerBlocos(
        entradaBruta: java.io.InputStream,
        destinoCache: File?,
        pularAteOffset: Long = 0L,
        conferir: () -> Unit = {},
        emitir: (BlocoVod, Long, Long) -> Unit,
    ) {
        val entrada = BufferedInputStream(entradaBruta, 64 * 1024)
        val saidaCache = destinoCache?.outputStream()?.buffered()
        var offset = 0L
        var blocoInicio = -1L
        var linhasBloco = mutableListOf<String>()
        var tipoBloco = "filme"

        fun fecharBloco(fim: Long) {
            if (blocoInicio >= pularAteOffset && linhasBloco.isNotEmpty()) {
                VodParser.parseLinhasImportacao(linhasBloco, tipoBloco)
                    ?.let { bloco ->
                        emitir(bloco, blocoInicio, fim - blocoInicio)
                    }
            }
            blocoInicio = -1
            linhasBloco = mutableListOf()
        }

        fun processarLinha(crus: ByteArray, inicioLinha: Long, fimLinha: Long) {
            val linha = String(crus, Charsets.UTF_8).trim().trimStart('\uFEFF')
            when {
                linha.equals("@filme", true) || linha.equals("@serie", true) ||
                    linha.equals("@série", true) -> {
                    fecharBloco(inicioLinha)
                    tipoBloco = if (linha.equals("@filme", true)) "filme" else "serie"
                    blocoInicio = inicioLinha
                    if (blocoInicio >= pularAteOffset) linhasBloco += linha
                }
                linha.equals("@fim", true) -> {
                    if (blocoInicio >= pularAteOffset) linhasBloco += linha
                    fecharBloco(fimLinha)
                }
                blocoInicio >= pularAteOffset -> linhasBloco += linha
            }
        }

        try {
            // Leitura em blocos de 64 KB (nunca byte a byte: são ~103 MB),
            // contando bytes para o offset de cada bloco de série.
            val buffer = ByteArray(64 * 1024)
            var resto = ByteArray(0)
            var restoInicio = 0L
            while (true) {
                conferir()
                val lidos = entrada.read(buffer)
                if (lidos == -1) break
                saidaCache?.write(buffer, 0, lidos)
                var trecho = resto + buffer.copyOf(lidos)
                var pos = 0
                while (true) {
                    var quebra = -1
                    for (i in pos until trecho.size) {
                        if (trecho[i] == '\n'.code.toByte()) { quebra = i; break }
                    }
                    if (quebra == -1) break
                    processarLinha(
                        trecho.copyOfRange(pos, quebra + 1),
                        restoInicio + pos,
                        restoInicio + quebra + 1,
                    )
                    pos = quebra + 1
                }
                resto = trecho.copyOfRange(pos, trecho.size)
                restoInicio += pos
                offset = restoInicio + resto.size
            }
            if (resto.isNotEmpty()) {
                processarLinha(resto, restoInicio, restoInicio + resto.size)
                offset = restoInicio + resto.size
            }
            fecharBloco(offset)
        } finally {
            saidaCache?.close()
        }
    }

    private fun criarTabelas(
        db: SQLiteDatabase,
        comIndices: Boolean = true,
    ) {
        db.execSQL(
            "CREATE TABLE titulo(id INTEGER PRIMARY KEY, titulo TEXT, titulo_norm TEXT," +
                " ano INTEGER, categoria TEXT, generos TEXT, capa TEXT, sinopse TEXT," +
                " letra TEXT, arquivo TEXT, bloco_offset INTEGER, bloco_len INTEGER," +
                " n_fontes INTEGER, n_episodios INTEGER, n_temporadas INTEGER)",
        )
        if (comIndices) {
            db.execSQL(
                "CREATE INDEX idx_titulo_cat ON titulo(categoria, titulo_norm)",
            )
            db.execSQL("CREATE INDEX idx_titulo_norm ON titulo(titulo_norm)")
        }
        db.execSQL(
            "CREATE TABLE fonte(titulo_id INTEGER, ordem INTEGER, endereco TEXT," +
                " rotulo TEXT, referer TEXT, agente TEXT, chave TEXT, manifesto TEXT," +
                " PRIMARY KEY(titulo_id, ordem))",
        )
        db.execSQL("CREATE TABLE colecao(nome TEXT, titulo_id INTEGER)")
        db.execSQL("CREATE TABLE categoria(nome TEXT PRIMARY KEY, total INTEGER)")
        db.execSQL("CREATE TABLE meta(chave TEXT PRIMARY KEY, valor TEXT)")
    }

    private fun inserir(
        db: SQLiteDatabase,
        bloco: BlocoVod,
        letra: String,
        arquivo: String,
        offset: Long,
        len: Long,
    ) {
        val t = bloco.titulo
        // Idempotente na retomada: bloco já gravado (mesma letra e
        // deslocamento) é refeito, nunca duplicado nem constraint.
        val existentes = db.rawQuery(
            "SELECT id FROM titulo WHERE letra=? AND bloco_offset=?",
            arrayOf(letra, offset.toString()),
        ).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }
        for (velho in existentes) {
            db.delete("fonte", "titulo_id=?", arrayOf(velho.toString()))
            db.delete("colecao", "titulo_id=?", arrayOf(velho.toString()))
            db.delete("titulo", "id=?", arrayOf(velho.toString()))
        }
        val id = db.insertOrThrow("titulo", null, ContentValues().apply {
            put("titulo", t.titulo)
            put("titulo_norm", normalizarTexto(t.titulo))
            t.ano?.let { put("ano", it) }
            put("categoria", t.categoria)
            t.generos?.let { put("generos", it) }
            t.capa?.let { put("capa", it) }
            t.sinopse?.let { put("sinopse", it) }
            put("letra", letra)
            put("arquivo", arquivo)
            put("bloco_offset", offset)
            put("bloco_len", len)
            put("n_fontes", t.nFontes)
            t.nEpisodios?.let { put("n_episodios", it) }
            t.nTemporadas?.let { put("n_temporadas", it) }
        })
        // Fontes só de filme vão ao banco; episódio fica no cache em disco.
        bloco.fontes.forEachIndexed { ordem, fonte ->
            db.insertOrThrow("fonte", null, ContentValues().apply {
                put("titulo_id", id)
                put("ordem", ordem)
                put("endereco", fonte.endereco)
                fonte.rotulo?.let { put("rotulo", it) }
                fonte.referer?.let { put("referer", it) }
                fonte.agente?.let { put("agente", it) }
                fonte.chave?.let { put("chave", it) }
                fonte.manifesto?.let { put("manifesto", it) }
            })
        }
        for (colecao in bloco.colecoes) {
            db.insertOrThrow("colecao", null, ContentValues().apply {
                put("nome", colecao); put("titulo_id", id)
            })
        }
    }

    private fun trocarArquivo(novo: File, destino: File) {
        check(trocarArquivoSeguro(novo, destino)) {
            "não consegui trocar o arquivo do catálogo"
        }
    }

    // ---------- leitura paginada ----------

    private fun db(tipo: String): SQLiteDatabase? {
        val arquivo = arquivoDb(tipo)
        if (!arquivo.isFile) return null
        synchronized(abertos) {
            abertos[tipo]?.takeIf { it.isOpen }?.let { return it }
            val db = SQLiteDatabase.openDatabase(
                arquivo.path, null, SQLiteDatabase.OPEN_READONLY,
            )
            abertos[tipo] = db
            return db
        }
    }

    fun total(tipo: String): Int = meta(tipo, "total")?.toIntOrNull() ?: 0

    fun meta(tipo: String, chave: String): String? {
        val db = db(tipo) ?: return null
        db.rawQuery("SELECT valor FROM meta WHERE chave=?", arrayOf(chave)).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    fun categorias(tipo: String): List<Pair<String, Int>> {
        val db = db(tipo) ?: return emptyList()
        val saida = mutableListOf<Pair<String, Int>>()
        db.rawQuery("SELECT nome, total FROM categoria ORDER BY nome", null).use { c ->
            while (c.moveToNext()) saida += c.getString(0) to c.getInt(1)
        }
        return saida
    }

    fun pagina(
        tipo: String,
        categoria: String?,
        termo: String,
        limite: Int,
        deslocamento: Int,
        /** "Nome" | "Categoria" (ajuste de ordenação). */
        ordenacao: String = "Nome",
    ): List<TituloVod> {
        val db = db(tipo) ?: return emptyList()
        val condicoes = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (categoria != null) {
            condicoes += "categoria=?"
            args += categoria
        }
        val termoNorm = normalizarTexto(termo)
        if (termoNorm.isNotEmpty()) {
            condicoes += "titulo_norm LIKE ? ESCAPE '\\'"
            args += "%" + termoNorm.replace("%", "\\%").replace("_", "\\_") + "%"
        }
        val onde = if (condicoes.isEmpty()) "" else " WHERE " + condicoes.joinToString(" AND ")
        val sql = "SELECT id,titulo,ano,categoria,generos,capa,sinopse,letra,arquivo," +
            "bloco_offset,bloco_len,n_fontes,n_episodios,n_temporadas FROM titulo" +
            onde + if (ordenacao == "Categoria") {
                " ORDER BY categoria, titulo_norm, ano LIMIT ? OFFSET ?"
            } else {
                " ORDER BY titulo_norm, ano LIMIT ? OFFSET ?"
            }
        args += limite.toString()
        args += deslocamento.toString()
        val saida = mutableListOf<TituloVod>()
        db.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) saida += lerTitulo(c, tipo)
        }
        return saida
    }

    fun contarBusca(tipo: String, termo: String): Int {
        val db = db(tipo) ?: return 0
        val termoNorm = normalizarTexto(termo)
        if (termoNorm.isEmpty()) return total(tipo)
        db.rawQuery(
            "SELECT COUNT(*) FROM titulo WHERE titulo_norm LIKE ? ESCAPE '\\'",
            arrayOf("%" + termoNorm.replace("%", "\\%").replace("_", "\\_") + "%"),
        ).use { c -> return if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    fun titulo(tipo: String, id: Long): TituloVod? {
        val db = db(tipo) ?: return null
        db.rawQuery(
            "SELECT id,titulo,ano,categoria,generos,capa,sinopse,letra,arquivo," +
                "bloco_offset,bloco_len,n_fontes,n_episodios,n_temporadas" +
                " FROM titulo WHERE id=?",
            arrayOf(id.toString()),
        ).use { c -> return if (c.moveToFirst()) lerTitulo(c, tipo) else null }
    }

    /** Reencontra título por identidade (favorito/recente após reimportação). */
    fun buscarPorIdentidade(tipo: String, titulo: String, ano: Int?): TituloVod? {
        val db = db(tipo) ?: return null
        val sql = if (ano != null) {
            "SELECT id,titulo,ano,categoria,generos,capa,sinopse,letra,arquivo," +
                "bloco_offset,bloco_len,n_fontes,n_episodios,n_temporadas FROM titulo" +
                " WHERE titulo_norm=? AND ano=? LIMIT 1"
        } else {
            "SELECT id,titulo,ano,categoria,generos,capa,sinopse,letra,arquivo," +
                "bloco_offset,bloco_len,n_fontes,n_episodios,n_temporadas FROM titulo" +
                " WHERE titulo_norm=? LIMIT 1"
        }
        val args = if (ano != null) {
            arrayOf(normalizarTexto(titulo), ano.toString())
        } else {
            arrayOf(normalizarTexto(titulo))
        }
        db.rawQuery(sql, args).use { c ->
            return if (c.moveToFirst()) lerTitulo(c, tipo) else null
        }
    }

    fun fontesFilme(id: Long): List<Fonte> {
        val db = db("filme") ?: return emptyList()
        val saida = mutableListOf<Fonte>()
        db.rawQuery(
            "SELECT endereco,rotulo,referer,agente,chave,manifesto FROM fonte" +
                " WHERE titulo_id=? ORDER BY ordem",
            arrayOf(id.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                saida += Fonte(
                    endereco = c.getString(0),
                    rotulo = c.getString(1),
                    referer = c.getString(2),
                    agente = c.getString(3),
                    chave = c.getString(4),
                    manifesto = c.getString(5),
                )
            }
        }
        return saida
    }

    /** Episódios da série relendo só o bloco dela do cache em disco. */
    fun episodios(serie: TituloVod): List<EpisodioFonte> {
        val arquivo = File(pastaCacheSeries(), serie.arquivo)
        if (!arquivo.isFile || serie.blocoLen <= 0) return emptyList()
        val bytes = ByteArray(serie.blocoLen.toInt())
        RandomAccessFile(arquivo, "r").use { raf ->
            raf.seek(serie.blocoOffset)
            raf.readFully(bytes)
        }
        val bloco = VodParser.parseBloco(String(bytes, Charsets.UTF_8), "serie")
            ?: return emptyList()
        return bloco.episodios
    }

    private fun lerTitulo(c: android.database.Cursor, tipo: String): TituloVod =
        TituloVod(
            id = c.getLong(0),
            tipo = tipo,
            titulo = c.getString(1),
            ano = if (c.isNull(2)) null else c.getInt(2),
            categoria = c.getString(3),
            generos = c.getString(4),
            capa = c.getString(5),
            sinopse = c.getString(6),
            letra = c.getString(7).orEmpty(),
            arquivo = c.getString(8).orEmpty(),
            blocoOffset = c.getLong(9),
            blocoLen = c.getLong(10),
            nFontes = c.getInt(11),
            nEpisodios = if (c.isNull(12)) null else c.getInt(12),
            nTemporadas = if (c.isNull(13)) null else c.getInt(13),
        )
}
