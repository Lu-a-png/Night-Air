package br.night.proto

import br.night.proto.data.RegistroErro
import br.night.proto.data.avaliarSessaoAnterior
import br.night.proto.data.decisaoAbertura
import br.night.proto.data.erroRecente
import br.night.proto.data.erroValidoParaRecuperacao
import br.night.proto.data.textoRecuperacao
import br.night.proto.data.lerAjustesJson
import br.night.proto.data.lerItensJson
import br.night.proto.data.listaVencida
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AberturaTest {

    @Test
    fun modoSeguroNaoDisparaNadaAutomatico() {
        val seguro = decisaoAbertura(
            modoSeguro = true,
            atualizarAoAbrir = true,
            retomarUltimo = true,
            temUltimoCanal = true,
        )
        assertFalse(seguro.importarAutomatico)
        assertFalse(seguro.retomarCanal)

        val normal = decisaoAbertura(
            modoSeguro = false,
            atualizarAoAbrir = true,
            retomarUltimo = true,
            temUltimoCanal = true,
        )
        assertTrue(normal.importarAutomatico)
        assertTrue(normal.retomarCanal)

        val semCanal = decisaoAbertura(
            modoSeguro = false,
            atualizarAoAbrir = false,
            retomarUltimo = true,
            temUltimoCanal = false,
        )
        assertFalse(semCanal.importarAutomatico)
        assertFalse(semCanal.retomarCanal)
    }

    @Test
    fun cicloCrashNoPlayReabreEmRecuperacaoSemRetomar() {
        // v0.2.4: crash no play em todos os titulos, depois nem abria
        // e nenhuma tela aparecia. Sessao morreu com player aberto:
        val morreuTocando = avaliarSessaoAnterior(
            aberturasSemEstabilizar = 1,
            crashRegistrado = false,
            playerEstavaAberto = true,
        )
        assertTrue(morreuTocando.crashou)
        assertTrue(morreuTocando.mostrarRecuperacao)
        assertTrue(morreuTocando.bloquearRetomada)
        // E a decisao de abertura nao retoma nem importa sozinha.
        val decisao = decisaoAbertura(
            modoSeguro = false,
            atualizarAoAbrir = true,
            retomarUltimo = true,
            temUltimoCanal = true,
            crashAnterior = morreuTocando.bloquearRetomada,
        )
        assertFalse(decisao.retomarCanal)
        assertFalse(decisao.importarAutomatico)
    }

    @Test
    fun aberturasEmendadasSemEstabilizarEntramEmRecuperacao() {
        // Crash nativo nao roda handler: contador emendado denuncia.
        assertFalse(
            avaliarSessaoAnterior(1, false, false).mostrarRecuperacao,
        )
        assertTrue(
            avaliarSessaoAnterior(2, false, false).mostrarRecuperacao,
        )
        assertTrue(
            avaliarSessaoAnterior(0, crashRegistrado = true, false)
                .mostrarRecuperacao,
        )
    }

    @Test
    fun estadoHerdadoDaVersaoQuebradaAbreSemRetomarPlayer() {
        // v0.2.5 por cima da v0.2.4 quebrada, sem apagar dados: sem
        // marcador nao da para saber se morreu, entao abre na lista
        // (sem recuperacao forcada) mas NUNCA retoma o player sozinho.
        val herdado = avaliarSessaoAnterior(
            aberturasSemEstabilizar = 0,
            crashRegistrado = false,
            playerEstavaAberto = false,
            estadoHerdadoSemMarcador = true,
        )
        assertFalse(herdado.mostrarRecuperacao)
        assertTrue(herdado.bloquearRetomada)
        val decisao = decisaoAbertura(
            modoSeguro = false,
            atualizarAoAbrir = false,
            retomarUltimo = true,
            temUltimoCanal = true,
            crashAnterior = herdado.bloquearRetomada,
        )
        assertFalse(decisao.retomarCanal)
    }

    @Test
    fun sessaoSaudavelRetomaNormalmente() {
        val saudavel = avaliarSessaoAnterior(0, false, false)
        assertFalse(saudavel.crashou)
        assertFalse(saudavel.bloquearRetomada)
        val decisao = decisaoAbertura(
            modoSeguro = false,
            atualizarAoAbrir = false,
            retomarUltimo = true,
            temUltimoCanal = true,
            crashAnterior = saudavel.bloquearRetomada,
        )
        assertTrue(decisao.retomarCanal)
    }

    @Test
    fun erroVelhoNaoReciclaNaRecuperacao() {
        // Print de 24/12: erro de 21/12 (já corrigido) aparecendo na
        // recuperação da sessão que morreu hoje tocando.
        val dia = 24L * 3_600_000L
        val agora = 1_000_000_000_000L
        val inicioSessaoQueMorreu = agora - 3_600_000L
        val erroDeTresDiasAtras = agora - 3 * dia
        assertFalse(
            erroValidoParaRecuperacao(
                erroDeTresDiasAtras, inicioSessaoQueMorreu, agora,
            ),
        )
        // Erro registrado na sessão que morreu vale.
        assertTrue(
            erroValidoParaRecuperacao(
                inicioSessaoQueMorreu + 60_000L, inicioSessaoQueMorreu, agora,
            ),
        )
        // Sem registro / registro absurdo não vale.
        assertFalse(erroValidoParaRecuperacao(null, inicioSessaoQueMorreu, agora))
        assertFalse(
            erroValidoParaRecuperacao(
                agora - 30 * dia, 0, agora,
            ),
        )
        // Estado herdado sem marcador: só erro recente força algo.
        assertFalse(erroRecente(erroDeTresDiasAtras, agora))
        assertTrue(erroRecente(agora - 3_600_000L, agora))
    }

    @Test
    fun recuperacaoSemErroNovoDizHonestamente() {
        val inicio = 1_000_000_000_000L
        val texto = textoRecuperacao(
            erroAtual = null,
            erroGuardado = "Onde: abertura (geral)\nTipo: PatternSyntaxException",
            erroGuardadoValido = false,
            playerEstavaAberto = true,
            inicioSessaoAnteriorMs = inicio,
        )
        assertTrue(texto.startsWith("O aplicativo fechou sem registrar o motivo."))
        assertTrue(texto.contains("Estava tocando quando fechou."))
        assertTrue(texto.contains("Sessão anterior começou em"))
        assertFalse(texto.contains("PatternSyntaxException"))
        // Erro válido da sessão que morreu é o que aparece.
        assertEquals(
            "erro da sessão",
            textoRecuperacao(null, "erro da sessão", true, true, inicio),
        )
        // Erro desta abertura manda sobre o guardado.
        assertEquals(
            "erro de agora",
            textoRecuperacao("erro de agora", "erro da sessão", true, false, inicio),
        )
    }

    @Test
    fun sairNormalmenteNaoDisparaRecuperacao() {
        // Saída normal limpa player/contador/crash (marcarEstavel +
        // limparPlayer): sessão anterior limpa não mostra recuperação
        // nem bloqueia retomada. Só morte tocando dispara.
        val saiuNormal = avaliarSessaoAnterior(
            aberturasSemEstabilizar = 0,
            crashRegistrado = false,
            playerEstavaAberto = false,
            inicioSessaoAnteriorMs = 1_000_000_000_000L,
        )
        assertFalse(saiuNormal.mostrarRecuperacao)
        assertFalse(saiuNormal.bloquearRetomada)
        val morreuTocando = avaliarSessaoAnterior(
            aberturasSemEstabilizar = 1,
            crashRegistrado = false,
            playerEstavaAberto = true,
            inicioSessaoAnteriorMs = 1_000_000_000_000L,
        )
        assertTrue(morreuTocando.mostrarRecuperacao)
        assertEquals(
            1_000_000_000_000L, morreuTocando.inicioSessaoAnteriorMs,
        )
    }

    @Test
    fun listaVencidaRespeitaIntervalo() {
        val agora = 1_000_000_000_000L
        assertTrue(listaVencida(null, agora, 12))
        assertTrue(listaVencida(agora - 13 * 3_600_000L, agora, 12))
        assertFalse(listaVencida(agora - 1 * 3_600_000L, agora, 12))
        // Intervalo absurdo gravado nao quebra a abertura.
        assertFalse(listaVencida(agora, agora, 0))
    }

    @Test
    fun registroDeErroNaoLevaEndereco() {
        val texto = RegistroErro.sanitizar(
            "falhou em https://exemplo.invalid/canal?token=segredo123 depois",
        )
        assertFalse(texto.contains("exemplo.invalid"))
        assertFalse(texto.contains("segredo123"))
        assertTrue(texto.contains("[endereço removido]"))
    }

    @Test
    fun ajustesDaVersaoAntigaLeemComPadraoNovo() {
        // Formato da v0.2.1: so os campos que existiam nela.
        val antigo = JSONObject(
            """
            {"trocaAutomatica":false,"retomarUltimo":true,
             "mostrarGuia":true,"proporcao":"Preencher"}
            """.trimIndent(),
        )
        val ajustes = lerAjustesJson(antigo)
        assertFalse(ajustes.trocaAutomatica)
        assertTrue(ajustes.retomarUltimo)
        assertTrue(ajustes.mostrarGuia)
        assertEquals("Preencher", ajustes.proporcao)
        // Campos novos da v0.2.2 nascem no padrao, sem derrubar.
        assertEquals("Automático", ajustes.motorPreferido)
        assertEquals("Automática", ajustes.qualidadeMaxima)
        assertEquals(32, ajustes.cacheCapasMb)
        assertFalse(ajustes.atualizarAoAbrir)
        assertFalse(ajustes.janelaFlutuante)
    }

    @Test
    fun ajustesComValorAbsurdoNaoDerrubam() {
        val ajustes = lerAjustesJson(
            JSONObject(
                """{"cacheCapasMb":999999,"intervaloAtualizacaoHoras":-5,
                    "motorPreferido":""}""",
            ),
        )
        assertEquals(32, ajustes.cacheCapasMb)
        assertEquals(12, ajustes.intervaloAtualizacaoHoras)
        assertEquals("Automático", ajustes.motorPreferido)
    }

    @Test
    fun favoritoQuebradoNaoApagaOsOutros() {
        val arr = JSONArray(
            """
            [{"chave":"canal|a","tipo":"canal","titulo":"A"},
             "quebrado",
             {"tipo":"canal","titulo":"sem chave"},
             {"chave":"filme|b|2000","tipo":"filme","titulo":"B","ano":2000}]
            """.trimIndent(),
        )
        val itens = lerItensJson(arr)
        assertEquals(2, itens.size)
        assertEquals("A", itens[0].titulo)
        assertEquals(2000, itens[1].ano)
    }
}
