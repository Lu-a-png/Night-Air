package br.night.proto.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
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

    private val pasta = File(contexto.filesDir, "catalogo").apply { mkdirs() }
    private val abertos = mutableMapOf<String, SQLiteDatabase>()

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

    fun importarCanais(link: String): ResultadoImportacao {
        val base = Importador.normalizarBase(link)
        val indice = lerIndice(base)
        val temporario = File(pasta, "canais.tmp.txt")
        val conn = Http.abrirStream(base + "canais.txt")
        try {
            conn.inputStream.use { entrada ->
                temporario.outputStream().use { saida -> entrada.copyTo(saida) }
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
        return ResultadoImportacao(canais, indice.versao)
    }

    fun lerIndice(link: String): IndiceNight1 {
        val base = Importador.normalizarBase(link)
        val conn = Http.abrirStream(base + "indice.txt")
        try {
            return Night1Parser.parseIndice(
                InputStreamReader(conn.inputStream, Charsets.UTF_8),
            )
        } finally {
            conn.disconnect()
        }
    }

    // ---------- importação VOD ----------

    fun importarVod(
        link: String,
        progresso: (String) -> Unit,
        aoFilmesProntos: () -> Unit = {},
    ): ResultadoVod {
        val base = Importador.normalizarBase(link)
        val indice = lerIndice(base)
        check(indice.filmesDeclarados != null || indice.seriesDeclaradas != null) {
            "esta lista não declara filmes/séries"
        }
        progresso("Importando filmes…")
        val filmes = importarTipo(base, "filme", indice.versao) { feito, total ->
            progresso(fraseProgressoImportacao("filmes", feito, total))
        }
        aoFilmesProntos()
        progresso("Filmes importados (${formatarNumero(filmes)}). Importando séries…")
        val series = importarTipo(base, "serie", indice.versao) { feito, total ->
            progresso(fraseProgressoImportacao("séries", feito, total))
        }
        return ResultadoVod(filmes, series, indice.versao)
    }

    private fun importarTipo(
        base: String,
        tipo: String,
        versao: String?,
        progresso: (Int, Int) -> Unit,
    ): Int {
        val prefixo = if (tipo == "filme") "filmes" else "series"
        val letras = listOf("23") + ('A'..'Z').map { it.toString() }
        val dbTmp = File(pasta, "$tipo.tmp.db")
        dbTmp.delete()
        val cacheTmp = File(pasta, "series-cache.tmp")
        if (tipo == "serie") {
            cacheTmp.deleteRecursively()
            cacheTmp.mkdirs()
        }
        val db = SQLiteDatabase.openOrCreateDatabase(dbTmp, null)
        var total = 0
        try {
            criarTabelas(db)
            val contagemCategoria = mutableMapOf<String, Int>()
            var naTransacao = 0
            db.beginTransaction()
            try {
                for ((indiceLetra, letra) in letras.withIndex()) {
                    progresso(indiceLetra + 1, letras.size)
                    val nomeArquivo = "$prefixo-$letra.txt"
                    val conn = try {
                        Http.abrirStream(base + nomeArquivo)
                    } catch (e: IOException) {
                        if (e.message == "HTTP 404") continue // letra ausente: pula
                        throw e
                    }
                    try {
                        val destinoCache =
                            if (tipo == "serie") File(cacheTmp, nomeArquivo) else null
                        lerBlocos(conn.inputStream, destinoCache) { bloco, offset, len ->
                            inserir(db, bloco, letra, nomeArquivo, offset, len)
                            contagemCategoria.merge(bloco.titulo.categoria, 1, Int::plus)
                            total++
                            if (++naTransacao >= 500) {
                                db.setTransactionSuccessful()
                                db.endTransaction()
                                db.beginTransaction()
                                naTransacao = 0
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                }
                for ((nome, qtd) in contagemCategoria) {
                    db.insert("categoria", null, ContentValues().apply {
                        put("nome", nome); put("total", qtd)
                    })
                }
                val meta = mapOf(
                    "versao" to versao.orEmpty(),
                    "total" to total.toString(),
                    "importado_em" to System.currentTimeMillis().toString(),
                )
                for ((k, v) in meta) {
                    db.insert("meta", null, ContentValues().apply {
                        put("chave", k); put("valor", v)
                    })
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            db.close()
            dbTmp.delete()
            if (tipo == "serie") cacheTmp.deleteRecursively()
            throw e
        }
        db.close()
        check(total > 0) { "nenhum título de $tipo na lista" }
        // Troca atômica: fecha o banco vigente e renomeia o novo por cima.
        synchronized(abertos) { abertos.remove(tipo)?.close() }
        trocarArquivo(dbTmp, arquivoDb(tipo))
        if (tipo == "serie") {
            val vigente = pastaCacheSeries()
            val velho = File(pasta, "series-cache.old")
            velho.deleteRecursively()
            if (vigente.exists()) vigente.renameTo(velho)
            check(cacheTmp.renameTo(vigente)) { "não consegui trocar o cache de séries" }
            velho.deleteRecursively()
        }
        return total
    }

    /**
     * Lê o arquivo em fluxo linha a linha (contando bytes p/ offset do
     * bloco), opcionalmente gravando os bytes crus no cache, e emite
     * cada bloco parseado com seu offset/comprimento no arquivo.
     */
    private fun lerBlocos(
        entradaBruta: java.io.InputStream,
        destinoCache: File?,
        emitir: (BlocoVod, Long, Long) -> Unit,
    ) {
        val entrada = BufferedInputStream(entradaBruta, 64 * 1024)
        val saidaCache = destinoCache?.outputStream()?.buffered()
        var offset = 0L
        var blocoInicio = -1L
        var linhasBloco = mutableListOf<String>()
        var tipoBloco = "filme"

        fun fecharBloco(fim: Long) {
            if (blocoInicio >= 0 && linhasBloco.isNotEmpty()) {
                val texto = linhasBloco.joinToString("\n")
                VodParser.parseBloco(texto, tipoBloco)?.let { bloco ->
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
                    linhasBloco += linha
                }
                linha.equals("@fim", true) -> {
                    if (blocoInicio >= 0) linhasBloco += linha
                    fecharBloco(fimLinha)
                }
                blocoInicio >= 0 -> linhasBloco += linha
            }
        }

        try {
            // Leitura em blocos de 64 KB (nunca byte a byte: são ~103 MB),
            // contando bytes para o offset de cada bloco de série.
            val buffer = ByteArray(64 * 1024)
            var resto = ByteArray(0)
            var restoInicio = 0L
            while (true) {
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

    private fun criarTabelas(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE titulo(id INTEGER PRIMARY KEY, titulo TEXT, titulo_norm TEXT," +
                " ano INTEGER, categoria TEXT, generos TEXT, capa TEXT, sinopse TEXT," +
                " letra TEXT, arquivo TEXT, bloco_offset INTEGER, bloco_len INTEGER," +
                " n_fontes INTEGER, n_episodios INTEGER, n_temporadas INTEGER)",
        )
        db.execSQL("CREATE INDEX idx_titulo_cat ON titulo(categoria, titulo_norm)")
        db.execSQL("CREATE INDEX idx_titulo_norm ON titulo(titulo_norm)")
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
        val id = db.insert("titulo", null, ContentValues().apply {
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
            db.insert("fonte", null, ContentValues().apply {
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
            db.insert("colecao", null, ContentValues().apply {
                put("nome", colecao); put("titulo_id", id)
            })
        }
    }

    private fun trocarArquivo(novo: File, destino: File) {
        val velho = File(destino.path + ".old")
        velho.delete()
        if (destino.exists()) destino.renameTo(velho)
        check(novo.renameTo(destino)) { "não consegui trocar ${destino.name}" }
        velho.delete()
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
