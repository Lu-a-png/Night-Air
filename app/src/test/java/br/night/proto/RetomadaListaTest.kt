package br.night.proto

import br.night.proto.data.ArmazemCheckpoint
import br.night.proto.data.CheckpointLista
import br.night.proto.data.DecisaoRetomada
import br.night.proto.data.IndiceNight1
import br.night.proto.data.VodParser
import br.night.proto.data.EtapaAtualizacaoException
import br.night.proto.data.checkpointValido
import br.night.proto.data.decisaoRetomada
import br.night.proto.data.deveRetentarRede
import br.night.proto.data.fraseErroAtualizacao
import br.night.proto.data.SemEspacoException
import br.night.proto.data.causaGravacao
import br.night.proto.data.espacoAdicionalNecessario
import br.night.proto.data.faltaLiberarBytes
import br.night.proto.data.fraseRetomada
import br.night.proto.data.gravacaoCuravelRefazendo
import br.night.proto.data.impressaoLista
import br.night.proto.data.FalhaFinalAtualizacaoException
import br.night.proto.data.apagarBancoTemporario
import br.night.proto.data.nomeTemporarioUnico
import br.night.proto.data.nomeTemporarioValido
import br.night.proto.data.recuperarTrocaInterrompida
import br.night.proto.data.schemaTemporarioValido
import br.night.proto.data.trocarArquivoSeguro
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Atualização de lista que retoma de onde parou (v0.2.30): sair do
 * aplicativo no meio — sobretudo na etapa de séries, a mais lenta —
 * não zera mais.
 */
class RetomadaListaTest {

    private val indice = IndiceNight1(
        versao = "2026-12-31",
        canaisDeclarados = 1909,
        filmesDeclarados = 40254,
        seriesDeclaradas = 12179,
    )

    @Test
    fun `sair no meio das series retoma da parte seguinte`() {
        val impressao = impressaoLista("https://exemplo/", indice)
        var checkpoint = CheckpointLista(
            "lista1", impressao, "serie", canaisProntos = true,
        )
        // Fez filmes inteiros e 10 partes de séries, saiu do app.
        for (letra in listOf("23") + ('A'..'Z').map { it.toString() }) {
            checkpoint = checkpoint.comLetra("filme", letra)
        }
        for (letra in listOf("23", "A", "B", "C", "D", "E", "F", "G", "H", "I")) {
            checkpoint = checkpoint.comLetra("serie", letra)
        }
        // Reabriu: mesma lista, mesma impressão -> retoma.
        assertEquals(
            DecisaoRetomada.RETOMAR,
            decisaoRetomada(checkpoint, "lista1", impressao),
        )
        val todas = listOf("23") + ('A'..'Z').map { it.toString() }
        assertEquals(
            listOf("J", "K", "L", "M", "N", "O", "P", "Q", "R", "S",
                "T", "U", "V", "W", "X", "Y", "Z"),
            checkpoint.letrasRestantes("serie", todas),
        )
        assertTrue(checkpoint.letrasRestantes("filme", todas).isEmpty())
        assertEquals(
            "Retomando atualização… séries: parte 11 de 27",
            fraseRetomada("séries", 11, 27),
        )
    }

    @Test
    fun `sub ponto dentro da parte de series sobrevive ao sair`() {
        val checkpoint = CheckpointLista(
            listaId = "lista1",
            impressao = "abc",
            etapa = "serie",
            letrasSerie = setOf("23", "A"),
            parcialTipo = "serie",
            parcialLetra = "B",
            parcialAteOffset = 123456L,
        )
        val relido = CheckpointLista.deJson(checkpoint.paraJson())!!
        assertEquals("serie", relido.parcialTipo)
        assertEquals("B", relido.parcialLetra)
        assertEquals(123456L, relido.parcialAteOffset)
        // Fechar a parte limpa o sub-ponto.
        val fechado = relido.comLetra("serie", "B")
        assertNull(fechado.parcialLetra)
        assertEquals(0L, fechado.parcialAteOffset)
        assertTrue("B" in fechado.letrasSerie)
    }

    @Test
    fun `lista que mudou no meio invalida o checkpoint`() {
        val antes = impressaoLista("https://exemplo/", indice)
        val depois = impressaoLista(
            "https://exemplo/",
            indice.copy(versao = "2027-01-01", seriesDeclaradas = 12200),
        )
        val checkpoint = CheckpointLista("lista1", antes, "serie")
        assertEquals(
            DecisaoRetomada.LISTA_MUDOU,
            decisaoRetomada(checkpoint, "lista1", depois),
        )
        assertEquals(
            DecisaoRetomada.OUTRA_LISTA,
            decisaoRetomada(checkpoint, "lista2", antes),
        )
        assertEquals(
            DecisaoRetomada.NOVA,
            decisaoRetomada(null, "lista1", antes),
        )
    }

    @Test
    fun `cancelar e concluir limpam o checkpoint em arquivo`() {
        val pasta = Files.createTempDirectory("retomada").toFile()
        try {
            val armazem = ArmazemCheckpoint(pasta)
            assertNull(armazem.ler())
            armazem.salvar(
                CheckpointLista("lista1", "abc", "serie",
                    letrasSerie = setOf("A")),
            )
            assertEquals(setOf("A"), armazem.ler()!!.letrasSerie)
            // Cancelar/concluir: limpar some com ele.
            armazem.limpar()
            assertNull(armazem.ler())
            assertTrue(
                pasta.listFiles().orEmpty()
                    .none { it.name.contains("retomada") },
            )
        } finally {
            pasta.deleteRecursively()
        }
    }

    @Test
    fun `contagem de importacao igual ao parse completo`() {
        val linhas = listOf(
            "@serie",
            "titulo: Série Exemplo",
            "ano: 2020",
            "genero: Drama",
            "ep: 1x1 | fonte://a | dub",
            "ep: 1x1 | fonte://b | dub",
            "ep: 1x2 | fonte://a | dub",
            "ep: 2x1 | fonte://a | dub",
            "ep: invalido sem separador",
            "ep: 3x1 |  | dub",
            "@fim",
        )
        val completo = VodParser.parseBloco(
            linhas.joinToString("\n"), "serie",
        )!!
        val contagem = VodParser.parseLinhasImportacao(linhas, "serie")!!
        assertEquals(completo.titulo.nFontes, contagem.titulo.nFontes)
        assertEquals(
            completo.titulo.nEpisodios, contagem.titulo.nEpisodios,
        )
        assertEquals(
            completo.titulo.nTemporadas, contagem.titulo.nTemporadas,
        )
        assertEquals(4, contagem.titulo.nFontes)
        assertEquals(3, contagem.titulo.nEpisodios)
        assertEquals(2, contagem.titulo.nTemporadas)
        assertTrue(contagem.episodios.isEmpty())
    }

    @Test
    fun `contagem com fonte serie e grade igual ao completo`() {
        val linhas = listOf(
            "@serie",
            "titulo: Série Grade",
            "genero: Animação",
            "temporadas: 1:3, 2:2",
            "fonte-serie: fonte://x | dub",
            "fonte-serie: fonte://y | leg",
            "@fim",
        )
        val completo = VodParser.parseBloco(
            linhas.joinToString("\n"), "serie",
        )!!
        val contagem = VodParser.parseLinhasImportacao(linhas, "serie")!!
        assertEquals(completo.titulo.nFontes, contagem.titulo.nFontes)
        assertEquals(10, contagem.titulo.nFontes)
        assertEquals(
            completo.titulo.nEpisodios, contagem.titulo.nEpisodios,
        )
        assertEquals(5, contagem.titulo.nEpisodios)
        assertEquals(2, contagem.titulo.nTemporadas)
    }

    @Test
    fun `grade sozinha sem fonte nao vira episodio`() {
        val linhas = listOf(
            "@serie",
            "titulo: Sem Fonte",
            "temporadas: 1:10",
            "@fim",
        )
        assertNull(VodParser.parseLinhasImportacao(linhas, "serie"))
        assertNull(
            VodParser.parseBloco(linhas.joinToString("\n"), "serie"),
        )
    }

    @Test
    fun `checkpoint invalido nao prende a retomada em loop`() {
        val letras = listOf("23") + ('A'..'Z').map { it.toString() }
        val bom = CheckpointLista(
            "lista1", "abc", "serie",
            letrasSerie = setOf("23", "A"),
            parcialTipo = "serie", parcialLetra = "B",
            parcialAteOffset = 10L,
        )
        assertTrue(checkpointValido(bom, letras))
        // Estados do print/velhos que falhariam sempre:
        assertFalse(checkpointValido(bom.copy(etapa = "???"), letras))
        assertFalse(
            checkpointValido(
                bom.copy(letrasSerie = setOf("XX")), letras,
            ),
        )
        assertFalse(
            checkpointValido(
                bom.copy(parcialLetra = "A"), letras,
            ),
        )
        assertFalse(
            checkpointValido(
                bom.copy(parcialAteOffset = -1L), letras,
            ),
        )
        assertFalse(
            checkpointValido(bom.copy(impressao = ""), letras),
        )
    }

    @Test
    fun `erro mostra etapa e causa sem host`() {
        val timeout = fraseErroAtualizacao(
            EtapaAtualizacaoException(
                "séries: parte 11 de 27",
                java.net.SocketTimeoutException("Read timed out"),
            ),
        )
        assertTrue(timeout.contains("séries: parte 11 de 27"))
        assertTrue(timeout.contains("demorou demais"))
        assertFalse(timeout.contains("://"))
        val http = fraseErroAtualizacao(
            EtapaAtualizacaoException(
                "lendo o índice da lista",
                java.io.IOException("HTTP 503"),
            ),
        )
        assertTrue(http.contains("servidor respondeu 503"))
        // Repetir só rede que pode voltar.
        assertTrue(
            deveRetentarRede(java.io.IOException("HTTP 503")),
        )
        assertTrue(
            deveRetentarRede(
                java.net.SocketTimeoutException("timeout"),
            ),
        )
        assertFalse(
            deveRetentarRede(java.io.IOException("HTTP 404")),
        )
        assertFalse(deveRetentarRede(IllegalStateException("x")))
    }

    // Classes com o mesmo nome simples das do Android: a
    // classificação é por nome+mensagem, testável na JVM.
    private class SQLiteConstraintException(msg: String) :
        Exception(msg)
    private class SQLiteFullException(msg: String) : Exception(msg)
    private class SQLiteException(msg: String) : Exception(msg)

    @Test
    fun `duplicado ao retomar nao vira espaco`() {
        val erro = EtapaAtualizacaoException(
            "filmes",
            SQLiteConstraintException(
                "UNIQUE constraint failed: fonte.titulo_id",
            ),
        )
        val frase = fraseErroAtualizacao(erro)
        assertTrue(frase.contains("em filmes"))
        assertTrue(frase.contains("duplicado"))
        assertFalse(frase.contains("espaço"))
        assertTrue(gravacaoCuravelRefazendo(erro))
    }

    @Test
    fun `disco cheio e espaco e nao refaz etapa`() {
        val cheio = EtapaAtualizacaoException(
            "filmes",
            SQLiteFullException("database or disk is full"),
        )
        assertTrue(
            fraseErroAtualizacao(cheio)
                .contains("sem espaço livre"),
        )
        assertFalse(gravacaoCuravelRefazendo(cheio))
        val enospc = EtapaAtualizacaoException(
            "filmes",
            java.io.IOException("write failed: ENOSPC (No space)"),
        )
        assertTrue(
            fraseErroAtualizacao(enospc)
                .contains("sem espaço livre"),
        )
    }

    @Test
    fun `falha generica do banco nao vira espaco`() {
        val frase = fraseErroAtualizacao(
            EtapaAtualizacaoException(
                "filmes", SQLiteException("disk I/O error"),
            ),
        )
        assertTrue(frase.contains("arquivo temporário"))
        assertFalse(frase.contains("espaço"))
        assertEquals(
            "arquivo temporário danificado",
            causaGravacao(
                SQLiteException("database disk image is malformed"),
            ),
        )
    }

    @Test
    fun `sem espaco diz quanto liberar`() {
        val frase = fraseErroAtualizacao(
            EtapaAtualizacaoException(
                "filmes",
                SemEspacoException(150L * 1024 * 1024),
            ),
        )
        assertTrue(frase.contains("libere pelo menos 150 MB"))
    }

    @Test
    fun `pico de espaco desconta temporario ja gravado`() {
        val mb = 1024L * 1024L
        // Vigente 130 MB, temporário já com 100 MB: faltam ~43 MB.
        assertEquals(
            43L * mb,
            espacoAdicionalNecessario(130L * mb, 100L * mb),
        )
        // Temporário completo: nada adicional.
        assertEquals(
            0L, espacoAdicionalNecessario(130L * mb, 200L * mb),
        )
        // Primeira importação estima pelos declarados.
        assertTrue(
            espacoAdicionalNecessario(0L, 0L, 40254, 12179) >
                140L * mb,
        )
        assertEquals(50L * mb, faltaLiberarBytes(150L * mb, 100L * mb))
        assertEquals(0L, faltaLiberarBytes(90L * mb, 100L * mb))
    }

    @Test
    fun `autocura usa nome unico e checkpoint guarda o nome`() {
        val existentes = setOf("filme.tmp.db", "filme.tmp-100.db")
        assertEquals(
            "filme.tmp-100-1.db",
            nomeTemporarioUnico("filme", existentes, 100L),
        )
        assertTrue(nomeTemporarioValido("filme", "filme.tmp-100-1.db"))
        assertFalse(nomeTemporarioValido("filme", "../filme.db"))
        assertFalse(nomeTemporarioValido("filme", "serie.tmp.db"))
        val checkpoint = CheckpointLista(
            "lista1", "abc", "filme",
        ).comTmp("filme", "filme.tmp-100-1.db")
        val relido = CheckpointLista.deJson(checkpoint.paraJson())!!
        assertEquals("filme.tmp-100-1.db", relido.tmpDe("filme"))
        assertEquals("serie.tmp.db", relido.tmpDe("serie"))
        val letras = listOf("23") + ('A'..'Z').map { it.toString() }
        assertTrue(checkpointValido(relido, letras))
        assertFalse(
            checkpointValido(
                relido.copy(tmpFilme = "../filme.db"), letras,
            ),
        )
    }

    @Test
    fun `schema velho do temporario nao e reaproveitado`() {
        val tabelas = setOf(
            "titulo", "fonte", "colecao", "categoria", "meta",
        )
        val colunas = setOf(
            "id", "titulo", "categoria", "letra", "arquivo",
            "bloco_offset", "bloco_len",
        )
        assertTrue(schemaTemporarioValido(tabelas, colunas))
        // Temporário de versão anterior sem letra/offset:
        assertFalse(
            schemaTemporarioValido(
                tabelas, colunas - setOf("letra", "bloco_offset"),
            ),
        )
        assertFalse(
            schemaTemporarioValido(tabelas - "meta", colunas),
        )
        assertEquals(
            "arquivo temporário danificado",
            causaGravacao(
                SQLiteException("no such column: letra"),
            ),
        )
    }

    @Test
    fun `troca que falha restaura vigente e interrompida recupera`() {
        val pasta = Files.createTempDirectory("troca").toFile()
        try {
            val destino = File(pasta, "filme.db")
            destino.writeText("vigente")
            // Novo não existe: rename falha, vigente volta.
            assertFalse(
                trocarArquivoSeguro(
                    File(pasta, "filme.tmp.db"), destino,
                ),
            )
            assertEquals("vigente", destino.readText())
            // Troca interrompida: só `.old` sobrou.
            val velho = File(pasta, "filme.db.old")
            destino.renameTo(velho)
            assertTrue(recuperarTrocaInterrompida(destino))
            assertEquals("vigente", destino.readText())
            // Troca boa substitui e não deixa `.old`.
            val novo = File(pasta, "filme.tmp-1.db")
            novo.writeText("novo")
            assertTrue(trocarArquivoSeguro(novo, destino))
            assertEquals("novo", destino.readText())
            assertFalse(velho.exists())
        } finally {
            pasta.deleteRecursively()
        }
    }

    @Test
    fun `apagar temporario leva acompanhantes junto`() {
        val pasta = Files.createTempDirectory("tmp").toFile()
        try {
            val tmp = File(pasta, "filme.tmp.db")
            listOf("", "-journal", "-wal", "-shm").forEach {
                File(tmp.path + it).writeText("x")
            }
            apagarBancoTemporario(tmp)
            assertTrue(pasta.listFiles().orEmpty().isEmpty())
        } finally {
            pasta.deleteRecursively()
        }
    }

    @Test
    fun `falha final nomeia fase interna e ultimo recurso`() {
        val frase = fraseErroAtualizacao(
            EtapaAtualizacaoException(
                "filmes · abrindo o temporário",
                SQLiteException("disk I/O error"),
            ),
        )
        assertTrue(frase.contains("filmes · abrindo o temporário"))
        assertTrue(frase.contains("arquivo temporário"))
        val final = fraseErroAtualizacao(
            FalhaFinalAtualizacaoException(
                "Não consegui importar em filmes: falha. " +
                    "Apaguei o arquivo temporário; toque em " +
                    "Atualizar para reimportar do zero.",
            ),
        )
        assertTrue(final.contains("reimportar do zero"))
        assertFalse(final.contains("retomar de onde parou"))
    }
}
