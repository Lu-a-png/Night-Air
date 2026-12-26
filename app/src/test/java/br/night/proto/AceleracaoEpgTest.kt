package br.night.proto

import br.night.proto.data.CancelamentoReceita
import br.night.proto.data.Canal
import br.night.proto.data.CarregadorEpg
import br.night.proto.data.FaixaMidia
import br.night.proto.data.Fonte
import br.night.proto.data.GuiaEpg
import br.night.proto.data.ItemSalvo
import br.night.proto.data.MotorReceita
import br.night.proto.data.PedidoReceita
import br.night.proto.data.Receita
import br.night.proto.data.RespostaReceita
import br.night.proto.data.chaveNomeEpg
import br.night.proto.data.chavesNomeEpg
import br.night.proto.data.entraContinuar
import br.night.proto.data.fontePreResolvivel
import br.night.proto.data.fontesEpgDoAjuste
import br.night.proto.data.itensContinuar
import br.night.proto.data.mostrarBotaoFaixas
import br.night.proto.data.posicaoRetomarMs
import br.night.proto.data.rotuloFaixa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Aceleração da v0.2.11 (cache com teto/validade, corrida, cancelamento,
 * prazo no salto, validação de conteúdo, mapeamento), Guia EPG,
 * Continuar assistindo e faixas — lógica pura e transporte falso.
 */
class AceleracaoEpgTest {

    private fun receitaTeste(extra: String = "", passos: String): Receita =
        Receita.parse(
            """
            {
              "astro": "Teste", "esquema": "teste", "versao": 1,
              "idRegex": "^(\\d+)$", "idVariaveis": ["codigo"],
              "dominios": ["exemplo.invalid", ".exemplo.invalid"],
              "cacheSegundos": 0, $extra
              "rotas": [{"passos": [$passos]}]
            }
            """.trimIndent(),
        )

    private val passoSimples = """
        {"nome": "um", "modelo": "https://exemplo.invalid/v/{codigo}",
         "extrair": {"resultado": {"tipo": "json", "caminho": "$.url"}}}
    """

    @Test
    fun `cache atravessa resolucoes e respeita teto LRU`() {
        val pedidos = AtomicInteger(0)
        val motor = MotorReceita(transportar = { pedido ->
            pedidos.incrementAndGet()
            val codigo = pedido.endereco.substringAfterLast('/')
            RespostaReceita(
                200,
                """{"url":"https://cdn.exemplo.invalid/$codigo.m3u8"}""",
            )
        })
        val receita = receitaTeste(passos = passoSimples)
        motor.resolver(receita, "1")
        motor.resolver(receita, "1")
        assertEquals(1, pedidos.get())
        // Enche além do teto: o mais antigo sai, o recente fica.
        for (i in 2..200) motor.resolver(receita, i.toString())
        val antes = pedidos.get()
        motor.resolver(receita, "200")
        assertEquals(antes, pedidos.get())
        motor.resolver(receita, "1")
        assertEquals(antes + 1, pedidos.get())
    }

    @Test
    fun `validade pelo token e ao vivo fora do cache`() {
        var agora = 1_700_000_000_000L
        val pedidos = AtomicInteger(0)
        val motor = MotorReceita(
            relogioMs = { agora },
            transportar = {
                pedidos.incrementAndGet()
                val expira = agora / 1000 + 3600
                RespostaReceita(
                    200,
                    """{"url":"https://cdn.exemplo.invalid/a.m3u8?expires=$expira"}""",
                )
            },
        )
        val receita = receitaTeste(passos = passoSimples)
        motor.resolver(receita, "7")
        agora += 30 * 60_000L
        motor.resolver(receita, "7")
        assertEquals(1, pedidos.get())
        // Perto de expirar (margem de 2 min), resolve de novo.
        agora += 29 * 60_000L
        motor.resolver(receita, "7")
        assertEquals(2, pedidos.get())

        val aoVivo = receitaTeste(extra = "\"aoVivo\": true,", passos = passoSimples)
        motor.resolver(aoVivo, "8")
        motor.resolver(aoVivo, "8")
        assertEquals(4, pedidos.get())
        assertFalse(motor.podeCachear(aoVivo, "8"))
        assertFalse(motor.podeCachear(receita, "tv/canal"))
        assertTrue(motor.podeCachear(receita, "7"))
    }

    @Test
    fun `timeout do salto limitado pelo restante do teto`() {
        var agora = 0L
        val timeouts = Collections.synchronizedList(mutableListOf<Int>())
        val motor = MotorReceita(
            relogioMs = { agora },
            transportar = { pedido ->
                timeouts += pedido.timeoutMs
                // Primeiro salto consome 15 s do teto de 20 s; o
                // segundo tem que nascer com só 5 s de prazo.
                if (timeouts.size == 1) agora += 15_000
                RespostaReceita(
                    200,
                    """{"meio":"x","url":"https://cdn.exemplo.invalid/a.m3u8"}""",
                )
            },
        )
        val receita = Receita.parse(
            """
            {
              "astro": "Teste", "esquema": "teste", "versao": 1,
              "tetoResolucaoMs": 20000,
              "idRegex": "^(\\d+)$", "idVariaveis": ["codigo"],
              "dominios": ["exemplo.invalid"], "cacheSegundos": 0,
              "rotas": [{"passos": [
                {"nome": "um", "timeoutMs": 10000,
                 "modelo": "https://exemplo.invalid/um",
                 "extrair": {"meio": {"tipo": "json", "caminho": "$.meio"}}},
                {"nome": "dois", "timeoutMs": 10000,
                 "modelo": "https://exemplo.invalid/dois",
                 "extrair": {"resultado": {"tipo": "json", "caminho": "$.url"}}}
              ]}]
            }
            """.trimIndent(),
        )
        motor.resolver(receita, "42")
        assertEquals(listOf(10_000, 5_000), timeouts.toList())
    }

    @Test
    fun `corrida primeira que entrega vence e cancela a outra`() {
        val cancelada = CountDownLatch(1)
        val receita = receitaTeste(
            passos = """
            {"nome": "opcoes", "paraCadaValores": ["lenta", "rapida"],
             "variavelItem": "opcao", "limiteCandidatos": 2, "paralelo": true,
             "subpassos": [
               {"nome": "tentar", "modelo": "https://exemplo.invalid/{opcao}",
                "extrair": {"resultado": {"tipo": "json", "caminho": "$.url"}}}
             ]}
            """,
        )
        val motor = MotorReceita(transportar = { pedido ->
            if (pedido.endereco.endsWith("lenta")) {
                // Espera até ser cancelada (sinal do motor).
                val limite = System.currentTimeMillis() + 10_000
                while (pedido.cancelamento?.cancelado != true &&
                    System.currentTimeMillis() < limite
                ) {
                    try {
                        Thread.sleep(10)
                    } catch (e: InterruptedException) {
                        // O motor interrompe o perdedor; o sinal de
                        // cancelamento é quem manda sair.
                    }
                }
                if (pedido.cancelamento?.cancelado == true) {
                    cancelada.countDown()
                }
                throw java.io.IOException("lenta cancelada")
            }
            Thread.sleep(50)
            RespostaReceita(
                200,
                """{"url":"https://cdn.exemplo.invalid/rapida.m3u8"}""",
            )
        })
        val resolucao = motor.resolver(receita, "1")
        assertEquals("https://cdn.exemplo.invalid/rapida.m3u8", resolucao.endereco)
        assertTrue(cancelada.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun `cancelamento do pre-resolver para o pedido em voo`() {
        val comecou = CountDownLatch(1)
        val receita = receitaTeste(passos = passoSimples)
        val motor = MotorReceita(transportar = { pedido ->
            comecou.countDown()
            val limite = System.currentTimeMillis() + 10_000
            while (pedido.cancelamento?.cancelado != true &&
                System.currentTimeMillis() < limite
            ) {
                Thread.sleep(10)
            }
            pedido.cancelamento?.conferir()
            RespostaReceita(200, """{"url":"https://cdn.exemplo.invalid/a.m3u8"}""")
        })
        val cancelamento = CancelamentoReceita()
        var erro: Throwable? = null
        val fio = Thread {
            try {
                motor.resolver(receita, "9", cancelamento = cancelamento)
            } catch (e: Throwable) {
                erro = e
            }
        }
        fio.start()
        assertTrue(comecou.await(5, TimeUnit.SECONDS))
        cancelamento.cancelar()
        fio.join(5_000)
        assertFalse(fio.isAlive)
        assertTrue(erro != null)
    }

    @Test
    fun `validacao de conteudo derruba para o modelo reserva`() {
        val receita = receitaTeste(
            passos = """
            {"nome": "watch",
             "modelos": ["https://exemplo.invalid/v1", "https://exemplo.invalid/v2"],
             "extrair": {"resultado": {"tipo": "json", "caminho": "$.url"}},
             "validarExtraido": {"variavel": "resultado", "contem": "#EXTM3U",
               "cabecalhos": {"User-Agent": "Teste"}}}
            """,
        )
        val motor = MotorReceita(transportar = { pedido ->
            when {
                pedido.endereco.endsWith("/v1") -> RespostaReceita(
                    200, """{"url":"https://cdn.exemplo.invalid/morta.m3u8"}""",
                )
                pedido.endereco.endsWith("/v2") -> RespostaReceita(
                    200, """{"url":"https://cdn.exemplo.invalid/viva.m3u8"}""",
                )
                pedido.endereco.contains("morta") ->
                    RespostaReceita(200, "<html>sem manifesto</html>")
                else -> RespostaReceita(200, "#EXTM3U\n#EXT-X-ENDLIST")
            }
        })
        assertEquals(
            "https://cdn.exemplo.invalid/viva.m3u8",
            motor.resolver(receita, "3").endereco,
        )
    }

    @Test
    fun `par por dominio cai para o proximo e lembra o bom`() {
        val pedidos = Collections.synchronizedList(mutableListOf<String>())
        val receita = Receita.parse(
            """
            {
              "astro": "Teste", "esquema": "teste", "versao": 1,
              "idRegex": "^(\\d+)$", "idVariaveis": ["codigo"],
              "dominios": ["a.exemplo.invalid", "b.exemplo.invalid"],
              "cacheSegundos": 0,
              "rotas": [{"passos": [
                {"nome": "dominios",
                 "paraCadaValores": ["a.exemplo.invalid", "b.exemplo.invalid"],
                 "variavelItem": "dominio", "limiteCandidatos": 2,
                 "subpassos": [
                   {"nome": "dados", "modelo": "https://{dominio}/dados",
                    "variaveisBrutas": ["dominio"],
                    "extrair": {"meio": {"tipo": "json", "caminho": "$.meio"}}},
                   {"nome": "embed", "modelo": "https://{dominio}/embed",
                    "variaveisBrutas": ["dominio"],
                    "extrair": {"resultado": {"tipo": "json", "caminho": "$.url"}}}
                 ]}
              ]}]
            }
            """.trimIndent(),
        )
        val motor = MotorReceita(transportar = { pedido ->
            pedidos += pedido.endereco
            when {
                pedido.endereco.contains("a.exemplo") &&
                    pedido.endereco.endsWith("/dados") ->
                    RespostaReceita(200, """{"meio":"x"}""")
                pedido.endereco.contains("a.exemplo") ->
                    RespostaReceita(404, "")
                else -> RespostaReceita(
                    200,
                    """{"meio":"x","url":"https://cdn.exemplo.invalid/b.m3u8"}""",
                )
            }
        })
        motor.resolver(receita, "1")
        // a respondeu dados mas o embed falhou: caiu para b inteiro.
        assertEquals(4, pedidos.size)
        pedidos.clear()
        motor.resolver(receita, "2")
        // Último domínio bom vai primeiro na próxima resolução.
        assertTrue(pedidos.first().contains("b.exemplo"))
        assertEquals(2, pedidos.size)
    }

    @Test
    fun `cache de mapeamento pula a busca e invalida se tudo falhar`() {
        val pedidos = Collections.synchronizedList(mutableListOf<String>())
        var falharDepois = false
        val receita = receitaTeste(
            passos = """
            {"nome": "busca", "modelo": "https://exemplo.invalid/busca/{codigo}",
             "mapaChave": "{codigo}", "mapaVariaveis": ["meio"],
             "mapaValidadeDias": 7,
             "extrair": {"meio": {"tipo": "json", "caminho": "$.meio"}}},
            {"nome": "final", "modelo": "https://exemplo.invalid/final/{meio}",
             "extrair": {"resultado": {"tipo": "json", "caminho": "$.url"}}}
            """,
        )
        val motor = MotorReceita(transportar = { pedido ->
            pedidos += pedido.endereco
            when {
                pedido.endereco.contains("/busca/") ->
                    RespostaReceita(200, """{"meio":"abc"}""")
                falharDepois -> RespostaReceita(500, "")
                else -> RespostaReceita(
                    200, """{"url":"https://cdn.exemplo.invalid/a.m3u8"}""",
                )
            }
        })
        motor.resolver(receita, "5")
        assertEquals(2, pedidos.size)
        motor.resolver(receita, "6")
        // Outro código: busca de novo. Mesmo código com cache de
        // resolução vencido não dá para simular sem relógio; usa outro
        // motor com o mesmo mapeamento em memória não — então confere
        // a invalidação: falha total usando mapa apaga o mapa.
        falharDepois = true
        try {
            motor.resolver(receita, "7")
            fail("tinha que falhar")
        } catch (e: Exception) {
            // esperado
        }
        falharDepois = false
        pedidos.clear()
        motor.resolver(receita, "7")
        assertTrue(pedidos.any { it.contains("/busca/7") })
    }

    @Test
    fun `mapeamento acerta na segunda resolucao sem cache de endereco`() {
        var agora = 1_700_000_000_000L
        val buscas = AtomicInteger(0)
        val receita = receitaTeste(
            passos = """
            {"nome": "busca", "modelo": "https://exemplo.invalid/busca/{codigo}",
             "mapaChave": "{codigo}", "mapaVariaveis": ["meio"],
             "mapaValidadeDias": 0,
             "extrair": {"meio": {"tipo": "json", "caminho": "$.meio"}}},
            {"nome": "final", "modelo": "https://exemplo.invalid/final/{meio}",
             "extrair": {"resultado": {"tipo": "json", "caminho": "$.url"}}}
            """,
        )
        val motor = MotorReceita(
            relogioMs = { agora },
            transportar = { pedido ->
                if (pedido.endereco.contains("/busca/")) {
                    buscas.incrementAndGet()
                    RespostaReceita(200, """{"meio":"abc"}""")
                } else {
                    RespostaReceita(
                        200, """{"url":"https://cdn.exemplo.invalid/a.m3u8"}""",
                    )
                }
            },
        )
        motor.resolver(receita, "5")
        agora += 31 * 60_000L // cache de endereço (30 min) vence
        motor.resolver(receita, "5")
        assertEquals(1, buscas.get())
    }

    @Test
    fun `formato simples tenta a base reserva`() {
        val receita = Receita.parse(
            """
            {
              "astro": "Teste", "esquema": "teste", "versao": 1, "aoVivo": true,
              "idRegex": "^[a-z0-9-]+$",
              "dominios": ["a.exemplo.invalid", "b.exemplo.invalid"],
              "cacheSegundos": 0,
              "pedido": {"modelos": [
                "https://a.exemplo.invalid/tv/{id}.json",
                "https://b.exemplo.invalid/tv/{id}.json"
              ], "timeoutMs": 6000},
              "extracao": {"tipo": "primeiro-http", "caminho": "$.streams[*].url"}
            }
            """.trimIndent(),
        )
        val motor = MotorReceita(buscar = { endereco, _, _ ->
            if (endereco.contains("a.exemplo")) {
                throw java.io.IOException("base fora")
            }
            """{"streams":[{"url":"https://cdn.exemplo.invalid/live.m3u8"}]}"""
        })
        assertEquals(
            "https://cdn.exemplo.invalid/live.m3u8",
            motor.resolver(receita, "canal-1").endereco,
        )
        assertFalse(
            fontePreResolvivel(
                Fonte("teste://canal-1"), mapOf("teste" to receita), motor,
            ),
        )
    }

    @Test
    fun `epg parseia casa por id e nome e mostra agora e proximo`() {
        val agora = CarregadorEpg.parseDataXmltv("20261224120000 -0300")
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="globo.br"><display-name>Globo SP</display-name></channel>
              <channel id="hbo.br"><display-name>HBO</display-name></channel>
              <programme start="20261224110000 -0300" stop="20261224130000 -0300" channel="globo.br">
                <title>Jornal do Meio-Dia</title><desc>Notícias</desc>
              </programme>
              <programme start="20261224130000 -0300" stop="20261224140000 -0300" channel="globo.br">
                <title>Novela da Tarde</title>
              </programme>
              <programme start="20261224113000 -0300" stop="20261224123000 -0300" channel="hbo.br">
                <title>Filme da Manhã</title>
              </programme>
            </tv>
        """.trimIndent()
        val parcial = CarregadorEpg.parseXmltv(
            ByteArrayInputStream(xml.toByteArray()), agora,
        )
        assertEquals(2, parcial.nomes.size)
        assertEquals(2, parcial.programas["globo.br"]?.size)

        val indice = mutableMapOf<String, String>()
        for ((id, listaNomes) in parcial.nomes) {
            if (parcial.programas[id].isNullOrEmpty()) continue
            indice.putIfAbsent(chaveNomeEpg(id), id)
            for (nome in listaNomes) {
                val chave = chaveNomeEpg(nome)
                if (chave.isNotEmpty()) indice.putIfAbsent(chave, id)
            }
        }
        val guia = GuiaEpg(
            programasPorCanal = parcial.programas,
            indiceNome = indice,
            canaisEpg = parcial.nomes.size,
            totalProgramas = parcial.programas.values.sumOf { it.size },
        )
        val canalGlobo = Canal(
            nome = "Globo SP (1080p)", categoria = "Abertos", logo = null,
            fontes = emptyList(),
        )
        val par = guia.agoraProximo(canalGlobo, agora)
        val agoraProg = par?.first
        val proximo = par?.second
        assertEquals("Jornal do Meio-Dia", agoraProg?.titulo)
        assertEquals("Novela da Tarde", proximo?.titulo)
        assertTrue((agoraProg?.progresso(agora) ?: 0f) in 0.4f..0.6f)
        // Por tvg-id, mesmo com nome diferente na lista.
        val canalHbo = Canal(
            nome = "HBO Filmes", categoria = "Filmes", logo = null,
            fontes = emptyList(), epgId = "hbo.br",
        )
        assertEquals(
            "Filme da Manhã", guia.agoraProximo(canalHbo, agora)?.first?.titulo,
        )
        // Sem casamento: nada inventado.
        val semPar = Canal(
            nome = "Canal Inventado XYZ", categoria = "Outros", logo = null,
            fontes = emptyList(),
        )
        assertNull(guia.agoraProximo(semPar, agora))
        assertEquals(2, guia.contarCasados(listOf(canalGlobo, canalHbo, semPar)))
        assertEquals(chaveNomeEpg("Globo SP (1080p)"), chaveNomeEpg("globo-sp"))
        assertEquals(chaveNomeEpg("HBO HD"), chaveNomeEpg("hbo"))
        // Prefixo de região/sufixo de país das fontes reais (v0.2.13):
        // o canal "GNT" casa com o id/display do epgshare BR1.
        assertTrue("gnt" in chavesNomeEpg("São Paulo/SP  GNT"))
        assertTrue("gnt" in chavesNomeEpg("São.Paulo/SP..GNT.br"))
        assertTrue("hbo" in chavesNomeEpg("HBO.br"))
        assertTrue("cinesucessos" in chavesNomeEpg("Pluto TV Cine Sucessos"))
        assertTrue("globo" in chavesNomeEpg("Globo SP"))
        assertTrue(agora > 0)
        assertEquals(
            0L, CarregadorEpg.parseDataXmltv("lixo"),
        )
        assertEquals(
            listOf("https://a.invalid/epg.xml", "https://b.invalid/e.xml.gz"),
            fontesEpgDoAjuste(
                "https://a.invalid/epg.xml\nhttps://b.invalid/e.xml.gz\nnada",
            ),
        )
    }

    @Test
    fun `continuar assistindo regras de entrada e retomada`() {
        fun item(pos: Long, dur: Long, tipo: String = "filme") = ItemSalvo(
            chave = "k$pos", tipo = tipo, titulo = "Filme",
            posicaoMs = pos, duracaoMs = dur, quando = pos,
        )
        assertTrue(entraContinuar(item(600_000, 3_600_000)))
        assertFalse(entraContinuar(item(10_000, 3_600_000)))
        assertFalse(entraContinuar(item(3_500_000, 3_600_000))) // >95%
        assertFalse(entraContinuar(item(600_000, 3_600_000, "canal")))
        assertEquals(595_000, posicaoRetomarMs(600_000, 3_600_000))
        assertEquals(0, posicaoRetomarMs(3_500_000, 3_600_000))
        assertEquals(0, posicaoRetomarMs(5_000, 3_600_000))
        val fileira = itensContinuar(
            listOf(item(600_000, 3_600_000), item(700_000, 3_600_000)),
        )
        assertEquals(2, fileira.size)
        assertEquals(700_000, fileira.first().posicaoMs)
    }

    @Test
    fun `faixas rotulo e botao so com escolha real`() {
        assertEquals("Português", rotuloFaixa("audio", "por", null))
        assertEquals("Inglês", rotuloFaixa("legenda", "en", null))
        assertEquals("Dublado · Português", rotuloFaixa("audio", "pt", "Dublado"))
        val audio = FaixaMidia("audio", "pt", null, true, 0, 0)
        val legenda = FaixaMidia("legenda", "pt", null, false, 1, 0)
        assertFalse(mostrarBotaoFaixas(listOf(audio), emptyList()))
        assertTrue(mostrarBotaoFaixas(listOf(audio, audio), emptyList()))
        assertTrue(mostrarBotaoFaixas(listOf(audio), listOf(legenda)))
        assertNull(null)
    }
}
