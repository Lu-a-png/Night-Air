package br.night.proto

import br.night.proto.data.Fonte
import br.night.proto.data.MotorReceita
import br.night.proto.data.PedidoReceita
import br.night.proto.data.Receita
import br.night.proto.data.RespostaReceita
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Receitas novas (Acrux, Aldebarã, Mimosa, Hadar, Régulo) com transporte
 * falso, fiéis aos resolvedores atuais do Night TV: rotas, filtro de
 * áudio/qualidade/promo, cabeçalhos e tetos. Sem rede; as respostas
 * falsas imitam o formato de cada cadeia.
 */
class NovasReceitasTest {

    private fun receita(arquivo: String): Receita {
        val pasta = listOf(
            File("src/main/assets/receitas"),
            File("app/src/main/assets/receitas"),
        ).first { it.isDirectory }
        return Receita.parse(File(pasta, arquivo).readText())
    }

    private fun caminho(pedido: PedidoReceita): String =
        "/" + pedido.endereco.substringAfter("://").substringAfter('/', "")

    @Test
    fun `acrux tipo pelo prefixo do codigo e qualidade sem filtro de audio`() {
        val receita = receita("acrux.json")
        assertEquals(30_000, receita.tetoResolucaoMs)
        val pedidos = mutableListOf<PedidoReceita>()
        val motor = MotorReceita(transportar = { pedido ->
            pedidos += pedido
            RespostaReceita(
                200,
                """{"streams":[
                  {"name":"Promo","externalUrl":"https://exemplo.invalid/promo"},
                  {"name":"720p Dublado","url":"https://cdn.exemplo.invalid/dub720.m3u8"},
                  {"name":"1080p Legendado","url":"https://cdn.exemplo.invalid/leg1080.m3u8",
                   "behaviorHints":{"proxyHeaders":{"request":{
                     "Referer":"https://exemplo.invalid/"}}}}
                ]}""",
            )
        })
        // Filme: prefixo td_movie; áudio não filtra (resolvedor atual
        // ignora o áudio e a qualidade manda), promo sem URL cai fora.
        val filme = motor.resolver(receita, "td_movie_abc?audio=dub", mapOf("audio" to "dub"))
        assertEquals("/stream/movie/td_movie_abc.json", caminho(pedidos[0]))
        assertEquals(20_000, pedidos[0].timeoutMs)
        assertEquals("https://cdn.exemplo.invalid/leg1080.m3u8", filme.endereco)
        assertEquals("https://exemplo.invalid/", filme.cabecalhosPlay["Referer"])
        // Série: qualquer outro código cai na rota de série.
        motor.resolver(receita, "td_series_xyz_1_2")
        assertEquals("/stream/series/td_series_xyz_1_2.json", caminho(pedidos[1]))
    }

    @Test
    fun `mimosa e hadar filme e serie com audio do bloco`() {
        for (arquivo in listOf("mimosa.json", "hadar.json")) {
            val receita = receita(arquivo)
            assertEquals(arquivo, 30_000, receita.tetoResolucaoMs)
            val pedidos = mutableListOf<PedidoReceita>()
            val motor = MotorReceita(transportar = { pedido ->
                pedidos += pedido
                RespostaReceita(
                    200,
                    """{"streams":[
                      {"name":"Promo","externalUrl":"https://exemplo.invalid/promo"},
                      {"name":"1080p Legendado","url":"https://cdn.exemplo.invalid/leg.m3u8"},
                      {"name":"720p Dublado","url":"https://cdn.exemplo.invalid/dub.m3u8"}
                    ]}""",
                )
            })
            val filme = motor.resolver(receita, "tt123?audio=dub", mapOf("audio" to "dub"))
            assertEquals(arquivo, "/stream/movie/tt123.json", caminho(pedidos[0]))
            assertEquals(arquivo, 15_000, pedidos[0].timeoutMs)
            if (arquivo == "hadar.json") {
                // Casa nova provada na frente da antiga.
                assertTrue(pedidos[0].endereco.contains("vercel.app"))
            }
            assertEquals(arquivo, "https://cdn.exemplo.invalid/dub.m3u8", filme.endereco)
            val serie = motor.resolver(receita, "tt123:2:5?audio=leg", mapOf("audio" to "leg"))
            assertEquals(arquivo, "/stream/series/tt123:2:5.json", caminho(pedidos[1]))
            assertEquals(arquivo, "https://cdn.exemplo.invalid/leg.m3u8", serie.endereco)
        }
    }

    @Test
    fun `aldebara bloco dub getVideo com repeticao e validacao do master`() {
        val receita = receita("aldebara.json")
        assertEquals(20_000, receita.tetoResolucaoMs)
        val idLeg = "a".repeat(32)
        val idDub = "b".repeat(32)
        val pedidos = mutableListOf<PedidoReceita>()
        var getVideo = 0
        val motor = MotorReceita(transportar = { pedido ->
            pedidos += pedido
            when {
                caminho(pedido).startsWith("/tt") -> RespostaReceita(
                    200,
                    """<div class="players_select_items" lang="leg">idS="$idLeg"</div>
                       <div class="players_select_items" lang="dub">idS="$idDub"</div>""",
                )
                caminho(pedido) == "/stream" -> {
                    // Bloco dub vence mesmo vindo depois do leg.
                    assertEquals(idDub, pedido.corpoFormulario?.get("idS"))
                    RespostaReceita(
                        200,
                        """{"resources":{"sources":[{"file":"https://embedplayer2.xyz/video/AbC123"}]}}""",
                    )
                }
                caminho(pedido).startsWith("/player/index.php") -> {
                    getVideo++
                    assertEquals("AbC123", pedido.corpoFormulario?.get("hash"))
                    // r = página do embed; primeira resposta vazia repete.
                    assertTrue(
                        pedido.corpoFormulario?.get("r").orEmpty().endsWith("/tt123"),
                    )
                    if (getVideo == 1) {
                        RespostaReceita(200, "{}")
                    } else {
                        RespostaReceita(
                            200,
                            """{"securedLink":"https://cdn.exemplo.invalid/master.m3u8"}""",
                        )
                    }
                }
                else -> RespostaReceita(200, "#EXTM3U") // validação do master
            }
        })
        val resolucao = motor.resolver(receita, "tt123?audio=dub", mapOf("audio" to "dub"))
        assertEquals("https://cdn.exemplo.invalid/master.m3u8", resolucao.endereco)
        assertEquals(2, getVideo)
        assertTrue(pedidos.last().endereco.contains("master.m3u8"))
    }

    @Test
    fun `regulo filme pelo involucro opcao de risco fora e playlist primeiro`() {
        val receita = receita("regulo.json")
        assertEquals(45_000, receita.tetoResolucaoMs)
        val pedidos = java.util.Collections.synchronizedList(
            mutableListOf<PedidoReceita>(),
        )
        val motor = MotorReceita(transportar = { pedido ->
            pedidos += pedido
            when {
                pedido.endereco.contains("playlist.m3u8") ->
                    RespostaReceita(200, "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1")
                caminho(pedido).startsWith("/player/index.php") ->
                    // Opção VIP corre junto e perde: sem HLS válido.
                    RespostaReceita(200, """{"securedLink":"https://cdn.exemplo.invalid/vip.m3u8","hls":false}""")
                caminho(pedido) == "/inc/Ajax.php" && pedido.metodo == "POST" -> {
                    assertEquals("search", pedido.corpoFormulario?.get("type"))
                    assertEquals("777", pedido.corpoFormulario?.get("search"))
                    RespostaReceita(
                        200,
                        """{"results":[
                          {"tmdb_id":"777","type":"tv",
                           "embed":"https://myembed.biz/errado"},
                          {"tmdb_id":"777","type":"movie",
                           "embed":"https://myembed.biz/filme777"}
                        ]}""",
                    )
                }
                caminho(pedido) == "/filme777" -> RespostaReceita(
                    200,
                    """<iframe src="https://playerflix.ink/embed/abc123?x=1&amp;y=2"></iframe>""",
                )
                caminho(pedido).startsWith("/inc/Ajax.php") -> {
                    assertTrue(pedido.endereco.contains("type=movie"))
                    assertTrue(pedido.endereco.contains("id=abc123"))
                    assertTrue(pedido.endereco.contains("season=null"))
                    RespostaReceita(
                        200,
                        """{"data":{"options":[
                          {"budget":"danger","embed":"https://watchplay.shop/perigosa",
                           "embed_id":""},
                          {"budget":"ok","embed":"https://embedplayer2.xyz/video/vip1",
                           "embed_id":"${"c".repeat(32)}"},
                          {"budget":"ok","embed":"https://watchplay.shop/assistir/9",
                           "embed_id":""}
                        ]}}""",
                    )
                }
                caminho(pedido) == "/assistir/9" -> RespostaReceita(
                    200,
                    """var x = "https:\/\/cdn.exemplo.invalid\/v\/playlist.m3u8?t=1";""",
                )
                else -> fail("pedido inesperado: ${caminho(pedido)}")
                    .let { RespostaReceita(404, "") }
            }
        })
        val resolucao = motor.resolver(receita, "777?audio=dub", mapOf("audio" to "dub"))
        // Playlist (watchplay) vem primeiro mesmo listada depois do VIP,
        // e a opção de risco nem é tentada.
        assertEquals(
            "https://cdn.exemplo.invalid/v/playlist.m3u8?t=1",
            resolucao.endereco,
        )
        assertTrue(
            resolucao.cabecalhosPlay["Referer"].orEmpty().endsWith("/assistir/9"),
        )
        assertTrue(resolucao.cabecalhosPlay["Origin"].orEmpty().startsWith("https://"))
        assertTrue(pedidos.none { it.endereco.contains("perigosa") })
    }

    @Test
    fun `regulo serie direto hash curto cai para a proxima opcao`() {
        val receita = receita("regulo.json")
        val pedidos = mutableListOf<PedidoReceita>()
        val motor = MotorReceita(transportar = { pedido ->
            pedidos += pedido
            when {
                caminho(pedido) == "/inc/Ajax.php" && pedido.metodo == "POST" ->
                    RespostaReceita(
                        200,
                        """{"results":[{"tmdb_id":888,"type":"tv",
                           "embed":"https://playerflix.ink/embed/serie888"}]}""",
                    )
                caminho(pedido).startsWith("/inc/Ajax.php") -> {
                    assertTrue(pedido.endereco.contains("type=tv"))
                    // Fiel ao resolvedor atual: id é o último segmento
                    // da página do player (série direta: o episódio).
                    assertTrue(pedido.endereco.contains("id=5"))
                    assertTrue(pedido.endereco.contains("season=2"))
                    assertTrue(pedido.endereco.contains("episode=5"))
                    RespostaReceita(
                        200,
                        """{"data":{"options":[
                          {"budget":"ok","embed":"https://embedplayer2.xyz/video/curto",
                           "embed_id":"curto"},
                          {"budget":"ok","embed":"https://vaiquecol.com/video/bom",
                           "embed_id":"${"d".repeat(32)}"}
                        ]}}""",
                    )
                }
                caminho(pedido).startsWith("/player/index.php") -> {
                    assertEquals("d".repeat(32), pedido.corpoFormulario?.get("hash"))
                    assertTrue(
                        pedido.corpoFormulario?.get("r").orEmpty()
                            .endsWith("playerflix.ink/"),
                    )
                    RespostaReceita(
                        200,
                        """{"securedLink":"https://cdn.exemplo.invalid/ep.m3u8","hls":true}""",
                    )
                }
                else -> fail("pedido inesperado: ${caminho(pedido)}")
                    .let { RespostaReceita(404, "") }
            }
        })
        val resolucao = motor.resolver(receita, "888:2:5?audio=dub", mapOf("audio" to "dub"))
        assertEquals("https://cdn.exemplo.invalid/ep.m3u8", resolucao.endereco)
        // Sem passar pelo invólucro: busca, opções e getVideo.
        assertEquals(3, pedidos.size)
    }

    @Test
    fun `teto total da resolucao barra o proximo passo sem rede`() {
        val receita = Receita.parse(
            """
            {
              "astro": "Teste", "esquema": "teste", "versao": 1,
              "tetoResolucaoMs": 30000,
              "idRegex": "^(\\d+)$", "idVariaveis": ["codigo"],
              "dominios": ["exemplo.invalid"], "cacheSegundos": 0,
              "rotas": [{"passos": [
                {"nome": "um", "modelo": "https://exemplo.invalid/um",
                 "extrair": {"meio": {"tipo": "json", "caminho": "$.meio"}}},
                {"nome": "dois", "modelo": "https://exemplo.invalid/dois",
                 "extrair": {"resultado": {"tipo": "json", "caminho": "$.url"}}}
              ]}]
            }
            """.trimIndent(),
        )
        var agora = 0L
        var pedidos = 0
        val motor = MotorReceita(
            relogioMs = { agora },
            transportar = {
                pedidos++
                agora += 31_000 // primeiro passo come o teto inteiro
                RespostaReceita(200, """{"meio":"x","url":"https://cdn.exemplo.invalid/a.m3u8"}""")
            },
        )
        try {
            motor.resolver(receita, "42")
            fail("teto estourado tinha que falhar honesto")
        } catch (e: Exception) {
            assertTrue(
                generateSequence(e as Throwable) { it.cause }
                    .any { it.message.orEmpty().contains("teto") },
            )
        }
        assertEquals(1, pedidos)
    }

    @Test
    fun `astros e audio declarado dos esquemas novos`() {
        assertEquals("Acrux", Fonte("tokudrive://td_movie_1").astro)
        assertEquals("Aldebarã", Fonte("retina://tt123").astro)
        assertEquals("Mimosa", Fonte("nika://tt123?audio=leg").astro)
        assertEquals("leg", Fonte("nika://tt123?audio=leg").audio)
        assertEquals("Hadar", Fonte("kydra://tt123:1:2?audio=dub").astro)
        assertEquals("dub", Fonte("kydra://tt123:1:2?audio=dub").audio)
        assertEquals("Régulo", Fonte("embedmovies://777?audio=dub").astro)
        assertEquals("Bellatrix", Fonte("multicanais://hbo").astro)
        assertEquals(null, Fonte("multicanais://hbo").audio)
        assertEquals("dub", Fonte("embedmovies://777?audio=dub").audio)
    }
}
