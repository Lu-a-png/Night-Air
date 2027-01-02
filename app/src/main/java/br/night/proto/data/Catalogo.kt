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

data class ResultadoExterna(
    val canais: Int,
    val filmes: Int,
    val series: Int,
    val epgUrl: String? = null,
    val contaFrase: String? = null,
)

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
        // União: canais Night1 + canais de cada lista externa.
        // Importar M3U/Xtream não apaga o Night1 vigente, e
        // atualizar o Night1 não apaga as externas.
        val agrupador = AgrupadorExterno()
        var achou = false
        val arquivos = listOf(File(pasta, "canais.txt")) +
            pastasExternas().map { File(it, "canais.txt") }
        for (arquivo in arquivos) {
            if (!arquivo.isFile || arquivo.length() == 0L) continue
            achou = true
            arquivo.inputStream().use { entrada ->
                Night1Parser.parseCanais(
                    InputStreamReader(entrada, Charsets.UTF_8),
                ) { canal ->
                    canal.fontes.forEach { fonte ->
                        agrupador.adicionar(
                            ItemExterno(
                                tipo = TiposLista.CANAIS,
                                nome = canal.nome,
                                categoria = canal.categoria,
                                logo = canal.logo,
                                epgId = canal.epgId,
                                fonte = fonte,
                            ),
                        )
                    }
                }
            }
        }
        if (!achou) return null
        val canais = agrupador.grupos()
            .filter { it.primeiro.tipo == TiposLista.CANAIS }
            .map { grupo ->
                Canal(
                    grupo.primeiro.nome, grupo.primeiro.categoria,
                    grupo.primeiro.logo, grupo.fontes.toList(),
                    grupo.primeiro.epgId,
                )
            }
        if (canais.isEmpty()) return null
        val versao = File(pasta, "canais.versao")
            .takeIf { it.isFile }?.readText()?.trim()
        return ResultadoImportacao(canais, versao)
    }

    /** Pastas de catálogo das listas externas, ordem estável. */
    fun pastasExternas(): List<File> {
        val base = File(pasta, "listas")
        return base.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.endsWith(".tmp") &&
                !it.name.endsWith(".old") }
            .sortedBy { it.name }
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
        tipos: Set<String> = TiposLista.TODOS,
        progresso: (String) -> Unit,
    ): Pair<CheckpointLista, Boolean> {
        val base = Importador.normalizarBase(link)
        // Tipos na impressão: mudar a seleção invalida a
        // retomada antiga em vez de retomar etapa desligada.
        val impressao = impressaoLista(base, indice, tipos)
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
        return carregarCanaisCache()
            ?: ResultadoImportacao(canais, indice.versao)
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
        importarFilmes: Boolean = true,
        importarSeries: Boolean = true,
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
        // Tipo desligado não baixa nem importa; o banco vigente
        // fica intacto (favorito/histórico seguem, religar traz).
        val filmes = if (!importarFilmes) {
            total("filme")
        } else if (atual.etapa in setOf("serie", "serie-pronto") &&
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
        if (!importarSeries) {
            if (importarFilmes) {
                progresso("Filmes importados (${formatarNumero(filmes)}).")
            }
            return ResultadoVod(filmes, total("serie"), indice.versao)
        }
        if (importarFilmes) {
            progresso("Filmes importados (${formatarNumero(filmes)}). Importando séries…")
        } else {
            progresso("Importando séries…")
        }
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
            runCatching { abertos.remove("$tipo|")?.close() }
        }
    }

    private fun fecharExternos() {
        synchronized(abertos) {
            val chaves = abertos.keys.filter { it.contains('|') }
            for (chave in chaves) {
                runCatching { abertos.remove(chave)?.close() }
            }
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

    /** Banco global (Night1) + bancos por lista externa. */
    private fun dbs(tipo: String): List<Pair<String, SQLiteDatabase>> {
        val saida = mutableListOf<Pair<String, SQLiteDatabase>>()
        val arquivos = listOf("" to arquivoDb(tipo)) +
            pastasExternas().map { it.name to File(it, "$tipo.db") }
        for ((origem, arquivo) in arquivos) {
            if (!arquivo.isFile) continue
            val chave = "$tipo|$origem"
            synchronized(abertos) {
                val aberto = abertos[chave]?.takeIf { it.isOpen }
                if (aberto != null) {
                    saida += origem to aberto
                } else {
                    val db = runCatching {
                        SQLiteDatabase.openDatabase(
                            arquivo.path, null,
                            SQLiteDatabase.OPEN_READONLY,
                        )
                    }.getOrNull()
                    if (db != null) {
                        abertos[chave] = db
                        saida += origem to db
                    }
                }
            }
        }
        return saida
    }

    private fun db(tipo: String): SQLiteDatabase? =
        dbs(tipo).firstOrNull { it.first.isEmpty() }?.second
            ?: dbs(tipo).firstOrNull()?.second

    /** Id exposto: global como está; externo com faixa por lista. */
    private fun idExposto(origem: String, id: Long): Long {
        if (origem.isEmpty()) return id
        val indice = pastasExternas().indexOfFirst { it.name == origem }
        return (indice + 1) * 1_000_000_000_000L + id
    }

    private fun origemDoId(id: Long): Pair<String, Long> {
        if (id < 1_000_000_000_000L) return "" to id
        val indice = (id / 1_000_000_000_000L).toInt() - 1
        val origem = pastasExternas().getOrNull(indice)?.name ?: ""
        return origem to (id % 1_000_000_000_000L)
    }

    fun total(tipo: String): Int = dbs(tipo).sumOf { (_, db) ->
        runCatching {
            db.rawQuery(
                "SELECT valor FROM meta WHERE chave='total'", null,
            ).use { c ->
                if (c.moveToFirst()) c.getString(0).toIntOrNull() ?: 0 else 0
            }
        }.getOrDefault(0)
    }

    fun meta(tipo: String, chave: String): String? {
        val db = db(tipo) ?: return null
        db.rawQuery("SELECT valor FROM meta WHERE chave=?", arrayOf(chave)).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    fun categorias(tipo: String): List<Pair<String, Int>> {
        val soma = mutableMapOf<String, Int>()
        for ((_, db) in dbs(tipo)) {
            runCatching {
                db.rawQuery("SELECT nome, total FROM categoria", null).use { c ->
                    while (c.moveToNext()) {
                        soma[c.getString(0)] =
                            (soma[c.getString(0)] ?: 0) + c.getInt(1)
                    }
                }
            }
        }
        return soma.entries.sortedBy { it.key }.map { it.key to it.value }
    }

    fun pagina(
        tipo: String,
        categoria: String?,
        termo: String,
        limite: Int,
        deslocamento: Int,
        ordenacao: String = "Nome",
    ): List<TituloVod> {
        val todos = mutableListOf<TituloVod>()
        for ((origem, db) in dbs(tipo)) {
            val condicoes = mutableListOf<String>()
            val args = mutableListOf<String>()
            if (categoria != null) {
                condicoes += "categoria=?"
                args += categoria
            }
            val termoNorm = normalizarTexto(termo)
            if (termoNorm.isNotEmpty()) {
                condicoes += "titulo_norm LIKE ? ESCAPE '\\'"
                args += "%" + termoNorm.replace("%", "\\%")
                    .replace("_", "\\_") + "%"
            }
            val onde = if (condicoes.isEmpty()) "" else
                " WHERE " + condicoes.joinToString(" AND ")
            val sql = "SELECT id,titulo,ano,categoria,generos,capa,sinopse,letra,arquivo," +
                "bloco_offset,bloco_len,n_fontes,n_episodios,n_temporadas FROM titulo" +
                onde + if (ordenacao == "Categoria") {
                    " ORDER BY categoria, titulo_norm, ano LIMIT ?"
                } else {
                    " ORDER BY titulo_norm, ano LIMIT ?"
                }
            args += (deslocamento + limite).toString()
            runCatching {
                db.rawQuery(sql, args.toTypedArray()).use { c ->
                    while (c.moveToNext()) {
                        val titulo = lerTitulo(c, tipo)
                        todos += titulo.copy(
                            id = idExposto(origem, titulo.id),
                        )
                    }
                }
            }
        }
        val ordenados = if (ordenacao == "Categoria") {
            todos.sortedWith(
                compareBy({ it.categoria }, { normalizarTexto(it.titulo) }, { it.ano ?: 0 }),
            )
        } else {
            todos.sortedWith(
                compareBy({ normalizarTexto(it.titulo) }, { it.ano ?: 0 }),
            )
        }
        return ordenados.drop(deslocamento).take(limite)
    }

    fun contarBusca(tipo: String, termo: String): Int {
        val termoNorm = normalizarTexto(termo)
        if (termoNorm.isEmpty()) return total(tipo)
        return dbs(tipo).sumOf { (_, db) ->
            runCatching {
                db.rawQuery(
                    "SELECT COUNT(*) FROM titulo WHERE titulo_norm LIKE ? ESCAPE '\\'",
                    arrayOf(
                        "%" + termoNorm.replace("%", "\\%")
                            .replace("_", "\\_") + "%",
                    ),
                ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            }.getOrDefault(0)
        }
    }

    fun titulo(tipo: String, id: Long): TituloVod? {
        val (origem, idReal) = origemDoId(id)
        val db = dbs(tipo).firstOrNull { it.first == origem }?.second
            ?: return null
        db.rawQuery(
            "SELECT id,titulo,ano,categoria,generos,capa,sinopse,letra,arquivo," +
                "bloco_offset,bloco_len,n_fontes,n_episodios,n_temporadas" +
                " FROM titulo WHERE id=?",
            arrayOf(idReal.toString()),
        ).use { c ->
            return if (c.moveToFirst()) {
                lerTitulo(c, tipo).copy(id = id)
            } else {
                null
            }
        }
    }

    /** Reencontra título por identidade (favorito/recente após reimportação). */
    fun buscarPorIdentidade(tipo: String, titulo: String, ano: Int?): TituloVod? {
        for ((origem, db) in dbs(tipo)) {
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
            val achado = runCatching {
                db.rawQuery(sql, args).use { c ->
                    if (c.moveToFirst()) lerTitulo(c, tipo) else null
                }
            }.getOrNull()
            if (achado != null) {
                return achado.copy(id = idExposto(origem, achado.id))
            }
        }
        return null
    }

    fun fontesFilme(id: Long): List<Fonte> {
        val (origem, idReal) = origemDoId(id)
        val db = dbs("filme").firstOrNull { it.first == origem }?.second
            ?: return emptyList()
        val saida = mutableListOf<Fonte>()
        db.rawQuery(
            "SELECT endereco,rotulo,referer,agente,chave,manifesto FROM fonte" +
                " WHERE titulo_id=? ORDER BY ordem",
            arrayOf(idReal.toString()),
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
        val arquivo = if (serie.arquivo.startsWith("listas/")) {
            File(pasta, serie.arquivo)
        } else {
            File(pastaCacheSeries(), serie.arquivo)
        }
        if (!arquivo.isFile || serie.blocoLen <= 0) return emptyList()
        val bytes = ByteArray(serie.blocoLen.toInt())
        RandomAccessFile(arquivo, "r").use { raf ->
            raf.seek(serie.blocoOffset)
            raf.readFully(bytes)
        }
        val bloco = VodParser.parseBloco(String(bytes, Charsets.UTF_8), "serie")
            ?: return emptyList()
        // Série Xtream: episódios sob demanda na API do painel.
        val marcador = bloco.episodios.firstOrNull()
            ?.fonte?.endereco
            ?.takeIf { it.startsWith("xtreamserie://") }
        if (marcador != null) {
            val serieId = marcador.removePrefix("xtreamserie://")
            val listaId = serie.arquivo.split('/').getOrNull(1)
            val link = listaId?.let {
                File(pasta, "listas/$it/origem.txt")
                    .takeIf { f -> f.isFile }?.readText()?.trim()
            }
            val cred = link?.let { credencialXtreamDoLink(it) }
                ?: return emptyList()
            val json = baixarTexto(
                cred.api(
                    "get_series_info",
                    mapOf("series_id" to serieId),
                ),
            )
            return XtreamParser.episodiosSerie(json, cred)
        }
        return bloco.episodios
    }

    internal fun baixarTexto(endereco: String): String {
        var ultimo: Exception? = null
        for (tentativa in 1..3) {
            try {
                val conn = Http.abrirStream(endereco, timeoutMs = 30_000)
                try {
                    return conn.inputStream.bufferedReader(
                        Charsets.UTF_8,
                    ).readText()
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                ultimo = e
                if (!deveRetentarRede(e) || tentativa == 3) break
                Thread.sleep(2000L * tentativa)
            }
        }
        throw ultimo!!
    }

    /**
     * Importa lista M3U/Xtream pra pasta própria dela
     * (listas/<id>/), com temporário + troca atômica: o
     * catálogo Night1 vigente nunca é apagado, e a leitura
     * junta tudo. Checkpoint por etapa no temporário: sair no
     * meio retoma sem rebaixar etapa pronta. Cancelar limpa.
     */
    fun importarExterna(
        lista: ListaInfo,
        progresso: (String) -> Unit,
    ): ResultadoExterna {
        val base = File(pasta, "listas").apply { mkdirs() }
        val destino = File(base, lista.id)
        val temporaria = File(base, lista.id + ".tmp")
        val checkpointArq = File(temporaria, "checkpoint.txt")
        val impressao = lista.formato + "|" +
            TiposLista.ORDEM.filter { it in lista.tipos }
                .joinToString(",") + "|" + lista.link.hashCode()
        val retomando = checkpointArq.isFile &&
            checkpointArq.readText().startsWith(impressao)
        if (!retomando) {
            temporaria.deleteRecursively()
            temporaria.mkdirs()
            checkpointArq.writeText(impressao)
        } else {
            progresso("Retomando atualização…")
        }
        try {
            val agrupador = AgrupadorExterno()
            var epgUrl: String? = null
            var contaFrase: String? = null
            when (lista.formato) {
                FormatoLista.M3U -> {
                    progresso("Importando lista…")
                    val conn = Http.abrirStream(
                        normalizarLinkLista(lista.link),
                        timeoutMs = 60_000,
                    )
                    try {
                        val cabecalho = M3uParser.parse(
                            conn.inputStream, lista.tipos,
                            conferir = { conferirCancelamento(lista.id) },
                        ) { item -> agrupador.adicionar(item) }
                        epgUrl = cabecalho.epgUrl
                    } finally {
                        conn.disconnect()
                    }
                }
                FormatoLista.XTREAM -> {
                    val cred = credencialXtreamDoLink(lista.link)
                        ?: throw FalhaDetectorException(
                            "Não reconheci os dados do painel nesta " +
                                "lista. Confira servidor, usuário e " +
                                "senha; nada foi apagado.",
                        )
                    progresso("Entrando no painel…")
                    val conta = XtreamParser.conta(
                        baixarTexto(cred.api()),
                    )
                    contaFrase = conta.frase().takeIf { it.isNotEmpty() }
                    epgUrl = cred.epgXmltv()
                    if (TiposLista.CANAIS in lista.tipos) {
                        conferirCancelamento(lista.id)
                        progresso("Importando canais…")
                        val cats = XtreamParser.categorias(
                            baixarTexto(cred.api("get_live_categories")),
                        )
                        XtreamParser.aoVivo(
                            baixarTexto(cred.api("get_live_streams")),
                            cats, cred,
                        ) { agrupador.adicionar(it) }
                        checkpointArq.writeText("$impressao|canais")
                    }
                    if (TiposLista.FILMES in lista.tipos) {
                        conferirCancelamento(lista.id)
                        progresso("Importando filmes…")
                        val cats = XtreamParser.categorias(
                            baixarTexto(cred.api("get_vod_categories")),
                        )
                        XtreamParser.filmes(
                            baixarTexto(cred.api("get_vod_streams")),
                            cats, cred,
                        ) { agrupador.adicionar(it) }
                        checkpointArq.writeText("$impressao|filmes")
                    }
                    if (TiposLista.SERIES in lista.tipos) {
                        conferirCancelamento(lista.id)
                        progresso("Importando séries…")
                        val cats = XtreamParser.categorias(
                            baixarTexto(cred.api("get_series_categories")),
                        )
                        XtreamParser.series(
                            baixarTexto(cred.api("get_series")),
                            cats,
                        ) { agrupador.adicionar(it) }
                        checkpointArq.writeText("$impressao|series")
                    }
                }
                else -> throw FalhaDetectorException(
                    FormatoLista.avisoNaoSuportado(lista.formato)
                        ?: "Formato não reconhecido.",
                )
            }
            conferirCancelamento(lista.id)
            val resultado = escreverExterna(
                agrupador, temporaria, lista, epgUrl, contaFrase,
            )
            check(
                resultado.canais + resultado.filmes +
                    resultado.series > 0,
            ) { "nenhum item dos tipos escolhidos nesta lista" }
            // Origem guardada só no aparelho (episódio Xtream
            // sob demanda relê daqui); nunca vai pra tela/log.
            File(temporaria, "origem.txt").writeText(lista.link)
            checkpointArq.delete()
            fecharExternos()
            val velha = File(base, lista.id + ".old")
            velha.deleteRecursively()
            val tinhaDestino = destino.exists()
            if (tinhaDestino && !destino.renameTo(velha)) {
                check(false) { "não consegui trocar o catálogo da lista" }
            }
            if (!temporaria.renameTo(destino)) {
                if (tinhaDestino) velha.renameTo(destino)
                check(false) { "não consegui trocar o catálogo da lista" }
            }
            velha.deleteRecursively()
            return resultado
        } catch (e: CancelamentoLista) {
            temporaria.deleteRecursively()
            throw e
        } catch (e: Exception) {
            // Temporário/checkpoint ficam pra retomar; vigente intacto.
            if (e is FalhaDetectorException) throw e
            throw FalhaDetectorException(
                fraseErroExterna(
                    when (lista.formato) {
                        FormatoLista.XTREAM -> "painel"
                        else -> "lista"
                    },
                    e,
                ),
            )
        }
    }

    private fun limparTextoExterno(texto: String): String =
        texto.replace('|', ' ').replace('\n', ' ').trim()

    private fun escreverExterna(
        agrupador: AgrupadorExterno,
        dir: File,
        lista: ListaInfo,
        epgUrl: String?,
        contaFrase: String?,
    ): ResultadoExterna {
        dir.mkdirs()
        val grupos = agrupador.grupos()
        // Canais em formato Night1 (mesmo leitor da união).
        val canais = grupos.filter { it.primeiro.tipo == TiposLista.CANAIS }
        File(dir, "canais.txt").bufferedWriter(Charsets.UTF_8).use { w ->
            for (grupo in canais) {
                val item = grupo.primeiro
                w.write("@canal\n")
                w.write("nome: ${limparTextoExterno(item.nome)}\n")
                if (item.categoria.isNotBlank()) {
                    w.write(
                        "categoria: ${limparTextoExterno(item.categoria)}\n",
                    )
                }
                item.logo?.let { w.write("logo: $it\n") }
                item.epgId?.let { w.write("epg: $it\n") }
                for (fonte in grupo.fontes) {
                    w.write("fonte: ${fonte.endereco}")
                    fonte.rotulo?.let {
                        w.write(" | ${limparTextoExterno(it)}")
                    }
                    fonte.referer?.let { w.write(" | referer=$it") }
                    fonte.agente?.let { w.write(" | agente=$it") }
                    w.write("\n")
                }
                w.write("@fim\n")
            }
        }
        val filmes = grupos.filter { it.primeiro.tipo == TiposLista.FILMES }
        escreverBancoExterno(File(dir, "filme.db"), filmes)
        // Séries: um bloco por série com linhas ep:.
        val seriesGrupos = grupos.filter {
            it.primeiro.tipo == TiposLista.SERIES
        }
        val porSerie = seriesGrupos.groupBy {
            normalizarTexto(it.primeiro.nome) + "|" +
                normalizarTexto(it.primeiro.categoria)
        }
        val cacheDir = File(dir, "series-cache").apply { mkdirs() }
        val arquivoCache = File(cacheDir, "externa.txt")
        val blocos = mutableListOf<Triple<ItemExterno, Long, Long>>()
        arquivoCache.outputStream().buffered().use { saida ->
            var offset = 0L
            for ((_, eps) in porSerie) {
                val primeiro = eps.first().primeiro
                val texto = buildString {
                    append("@serie\n")
                    append("titulo: ${limparTextoExterno(primeiro.nome)}\n")
                    if (primeiro.categoria.isNotBlank()) {
                        append(
                            "categoria: " +
                                "${limparTextoExterno(primeiro.categoria)}\n",
                        )
                    }
                    primeiro.logo?.let { append("capa: $it\n") }
                    primeiro.sinopse?.let {
                        append("sinopse: ${limparTextoExterno(it)}\n")
                    }
                    for (grupo in eps) {
                        val item = grupo.primeiro
                        val t = item.temporada ?: 1
                        val e = item.episodio ?: 1
                        for (fonte in grupo.fontes) {
                            append("ep: ${t}x$e | ${fonte.endereco}")
                            fonte.referer?.let {
                                append(" | referer=$it")
                            }
                            fonte.agente?.let { append(" | agente=$it") }
                            append("\n")
                        }
                    }
                    append("@fim\n")
                }
                val bytes = texto.toByteArray(Charsets.UTF_8)
                saida.write(bytes)
                blocos += Triple(
                    primeiro, offset, bytes.size.toLong(),
                )
                offset += bytes.size
            }
        }
        escreverBancoSeriesExterno(
            File(dir, "serie.db"), blocos, lista.id, epsPorSerie(porSerie),
        )
        return ResultadoExterna(
            canais = canais.size,
            filmes = filmes.size,
            series = porSerie.size,
            epgUrl = epgUrl,
            contaFrase = contaFrase,
        )
    }

    private fun epsPorSerie(
        porSerie: Map<String, List<AgrupadorExterno.Grupo>>,
    ): Map<String, Int> = porSerie.mapValues { (_, eps) ->
        eps.map {
            (it.primeiro.temporada ?: 1) to (it.primeiro.episodio ?: 1)
        }.distinct().size
    }

    private fun escreverBancoExterno(
        arquivo: File,
        grupos: List<AgrupadorExterno.Grupo>,
    ) {
        arquivo.delete()
        val db = SQLiteDatabase.openOrCreateDatabase(arquivo, null)
        try {
            criarTabelas(db)
            db.beginTransaction()
            try {
                for (grupo in grupos) {
                    val item = grupo.primeiro
                    val id = db.insertOrThrow(
                        "titulo", null, ContentValues().apply {
                            put("titulo", item.nome)
                            put("titulo_norm", normalizarTexto(item.nome))
                            item.ano?.let { put("ano", it) }
                            put("categoria", item.categoria)
                            item.logo?.let { put("capa", it) }
                            item.sinopse?.let { put("sinopse", it) }
                            put("letra", "")
                            put("arquivo", "")
                            put("bloco_offset", 0L)
                            put("bloco_len", 0L)
                            put("n_fontes", grupo.fontes.size)
                        },
                    )
                    grupo.fontes.forEachIndexed { ordem, fonte ->
                        db.insertOrThrow(
                            "fonte", null, ContentValues().apply {
                                put("titulo_id", id)
                                put("ordem", ordem)
                                put("endereco", fonte.endereco)
                                fonte.rotulo?.let { put("rotulo", it) }
                                fonte.referer?.let { put("referer", it) }
                                fonte.agente?.let { put("agente", it) }
                            },
                        )
                    }
                }
                finalizarBancoExterno(db, grupos.size)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } finally {
            db.close()
        }
    }

    private fun escreverBancoSeriesExterno(
        arquivo: File,
        blocos: List<Triple<ItemExterno, Long, Long>>,
        listaId: String,
        epsPorSerie: Map<String, Int>,
    ) {
        arquivo.delete()
        val db = SQLiteDatabase.openOrCreateDatabase(arquivo, null)
        try {
            criarTabelas(db)
            db.beginTransaction()
            try {
                for ((item, offset, len) in blocos) {
                    val chave = normalizarTexto(item.nome) + "|" +
                        normalizarTexto(item.categoria)
                    db.insertOrThrow(
                        "titulo", null, ContentValues().apply {
                            put("titulo", item.nome)
                            put("titulo_norm", normalizarTexto(item.nome))
                            item.ano?.let { put("ano", it) }
                            put("categoria", item.categoria)
                            item.logo?.let { put("capa", it) }
                            item.sinopse?.let { put("sinopse", it) }
                            put("letra", "")
                            put(
                                "arquivo",
                                "listas/$listaId/series-cache/externa.txt",
                            )
                            put("bloco_offset", offset)
                            put("bloco_len", len)
                            put("n_fontes", epsPorSerie[chave] ?: 0)
                            put("n_episodios", epsPorSerie[chave] ?: 0)
                        },
                    )
                }
                finalizarBancoExterno(db, blocos.size)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } finally {
            db.close()
        }
    }

    private fun finalizarBancoExterno(db: SQLiteDatabase, total: Int) {
        db.execSQL(
            "INSERT INTO categoria(nome,total) " +
                "SELECT categoria, COUNT(*) FROM titulo GROUP BY categoria",
        )
        db.insertOrThrow("meta", null, ContentValues().apply {
            put("chave", "total"); put("valor", total.toString())
        })
        db.insertOrThrow("meta", null, ContentValues().apply {
            put("chave", "importado_em")
            put("valor", System.currentTimeMillis().toString())
        })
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
