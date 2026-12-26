package br.night.proto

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
 * Parse das 20 receitas dos assets e extensões do motor de rotas com
 * transporte falso (sem rede). Domínios de exemplo em tudo que é
 * montado aqui; das receitas reais só astro/esquema/estrutura.
 */
class TodasReceitasTest {

    private fun pastaReceitas(): File {
        val candidatas = listOf(
            File("src/main/assets/receitas"),
            File("app/src/main/assets/receitas"),
        )
        return candidatas.firstOrNull { it.isDirectory }
            ?: fail("pasta de receitas não achada a partir de ${File(".").absolutePath}")
                .let { candidatas[0] }
    }

    @Test
    fun `parseia as 20 receitas dos assets`() {
        val arquivos = pastaReceitas().listFiles { f -> f.extension == "json" }
            .orEmpty().sortedBy { it.name }
        assertEquals(20, arquivos.size)
        val receitas = arquivos.map { Receita.parse(it.readText()) }
        assertEquals(
            setOf(
                "Altair", "Antares", "Capela", "Deneb", "Fênix", "Lyra",
                "Órion", "Polaris", "Rigel", "Sirius", "Spica", "Vega", "Castor", "Pólux",
                "Acrux", "Aldebarã", "Mimosa", "Hadar", "Régulo", "Bellatrix",
            ),
            receitas.map { it.astro }.toSet(),
        )
        // Um esquema por astro, sem duplicar.
        assertEquals(20, receitas.map { it.esquema }.distinct().size)
        // Tetos de resolução na régua do Night TV.
        val tetos = receitas.associate { it.astro to it.tetoResolucaoMs }
        assertEquals(45_000, tetos["Castor"])
        assertEquals(45_000, tetos["Régulo"])
        for (astro in listOf("Pólux", "Mimosa", "Hadar", "Acrux")) {
            assertEquals(astro, 30_000, tetos[astro])
        }
        for ((astro, teto) in tetos) {
            if (astro !in setOf("Castor", "Régulo", "Pólux", "Mimosa", "Hadar", "Acrux")) {
                assertEquals(astro, 20_000, teto)
            }
        }
        for (receita in receitas) {
            assertTrue(receita.dominios.isNotEmpty())
            assertTrue(receita.cacheSegundos >= 0)
            if (receita.rotas.isEmpty()) {
                assertTrue(receita.modelo != null)
            } else {
                assertTrue(receita.idVariaveis.isNotEmpty())
                for (rota in receita.rotas) {
                    assertTrue(rota.passos.isNotEmpty())
                }
            }
        }
    }

    private fun receitaRotas(corpo: String): Receita = Receita.parse(
        """
        {
          "astro": "Teste", "esquema": "teste", "versao": 1,
          "idRegex": "^(filme|serie)/([A-Za-z0-9-]+)(?:/(\\d+)/(\\d+))?(?:\\?audio=(dub|leg))?$",
          "idVariaveis": ["tipo", "codigo", "temporada", "episodio", "audioQuery"],
          "idMinusculas": ["tipo"],
          "dominios": ["exemplo.invalid", "embed.exemplo.invalid", ".embed.exemplo.invalid"],
          "variaveis": {
            "audioFinal": {"primeiraDe": ["audioQuery", "audio"], "padrao": "dub"},
            "campo": {"de": "audioFinal",
                      "mapa": {"leg": "servers_leg", "dub": "servers_dub"},
                      "padrao": "servers_dub"}
          },
          "cabecalhosPlay": {"User-Agent": "Teste", "Referer": "{origem}/"},
          "cacheSegundos": 0,
          $corpo
        }
        """.trimIndent(),
    )

    @Test
    fun `rotas encadeiam post formulario cookies e extracoes`() {
        val receita = receitaRotas(
            """
            "rotas": [{"passos": [
              {"nome": "dados", "metodo": "GET",
               "modelo": "https://exemplo.invalid/dados/{tipo}/{codigo}",
               "guardarOrigemEm": "origem",
               "extrair": {
                 "codigoEmbed": {"tipo": "pares", "caminhoModelo": "$.{campo}",
                                 "chave": "host", "ignorarValores": ["hide"]},
                 "baseEmbed": {"tipo": "json-filtro", "caminho": "$.players[*]",
                               "campoFiltro": "label", "valorFiltro": "host",
                               "filtroMinusculas": true, "campoValor": "url",
                               "opcional": true,
                               "padraoValor": "https://embed.exemplo.invalid/e/"}
               }},
              {"nome": "embed", "metodo": "POST",
               "modelo": "{baseEmbed}{codigoEmbed}",
               "variaveisBrutas": ["baseEmbed"],
               "corpoFormulario": {"acao": "abrir", "audio": "{audioFinal}"},
               "extrair": {"resultado": {"tipo": "json",
                                         "caminhos": ["$.link", "$.reserva"]}}}
            ]}],
            "resultado": {"variavel": "resultado"}
            """,
        )
        val pedidos = mutableListOf<PedidoReceita>()
        val motor = MotorReceita(transportar = { pedido ->
            pedidos += pedido
            when {
                pedido.endereco.contains("/dados/") -> RespostaReceita(
                    200,
                    """{"servers_dub":"host=AbC123&outro=hide",
                        "players":[{"label":"Host","url":"https://embed.exemplo.invalid/e/"}]}""",
                    mapOf("Set-Cookie" to listOf("sessao=xyz; Path=/")),
                )
                else -> {
                    assertEquals("POST", pedido.metodo)
                    assertEquals("abrir", pedido.corpoFormulario?.get("acao"))
                    assertEquals("dub", pedido.corpoFormulario?.get("audio"))
                    RespostaReceita(200, """{"reserva":"https://cdn.exemplo.invalid/v.mp4"}""")
                }
            }
        })
        // Caixa do código preservada (id cru), áudio pelo parâmetro.
        val resolucao = motor.resolver(receita, "filme/AbC-9?audio=dub")
        assertEquals("https://cdn.exemplo.invalid/v.mp4", resolucao.endereco)
        assertEquals("https://exemplo.invalid/", resolucao.cabecalhosPlay["Referer"])
        assertTrue(pedidos[0].endereco.endsWith("/dados/filme/AbC-9"))
        assertTrue(pedidos[1].endereco.endsWith("/e/AbC123"))
    }

    @Test
    fun `cookie de sessao volta so para o mesmo host`() {
        val receita = receitaRotas(
            """
            "rotas": [{"passos": [
              {"nome": "um", "modelo": "https://exemplo.invalid/um",
               "extrair": {"x": {"tipo": "regex", "padrao": "x=(\\d+)"}}},
              {"nome": "dois", "modelo": "https://exemplo.invalid/dois/{x}",
               "extrair": {"resultado": {"tipo": "regex",
                                         "padrao": "(https://[^\" ]+\\.mp4)"}}}
            ]}]
            """,
        )
        val cookiesVistos = mutableListOf<String?>()
        val motor = MotorReceita(transportar = { pedido ->
            cookiesVistos += pedido.cabecalhos["Cookie"]
            if (pedido.endereco.endsWith("/um")) {
                RespostaReceita(200, "x=7", mapOf("Set-Cookie" to listOf("s=1; Path=/")))
            } else {
                RespostaReceita(200, "https://cdn.exemplo.invalid/a.mp4")
            }
        })
        motor.resolver(receita, "filme/abc")
        assertEquals(null, cookiesVistos[0])
        assertEquals("s=1", cookiesVistos[1])
    }

    @Test
    fun `quando escolhe rota e falha cai para a proxima`() {
        val receita = receitaRotas(
            """
            "rotas": [
              {"quando": {"audioFinal": "leg"}, "passos": [
                {"nome": "leg", "modelo": "https://exemplo.invalid/leg",
                 "extrair": {"resultado": {"tipo": "regex",
                                           "padrao": "(https://[^\" ]+)"}}}]},
              {"passos": [
                {"nome": "reserva", "modelo": "https://exemplo.invalid/reserva",
                 "extrair": {"resultado": {"tipo": "regex",
                                           "padrao": "(https://[^\" ]+)"}}}]}
            ]
            """,
        )
        val motor = MotorReceita(transportar = { pedido ->
            if (pedido.endereco.endsWith("/leg")) {
                RespostaReceita(403, "bloqueado")
            } else {
                RespostaReceita(200, "https://cdn.exemplo.invalid/reserva.mp4")
            }
        })
        assertEquals(
            "https://cdn.exemplo.invalid/reserva.mp4",
            motor.resolver(receita, "filme/abc?audio=leg").endereco,
        )
    }

    @Test
    fun `paraCada tenta candidatos e secao obrigatoria nao troca de aba`() {
        val receita = receitaRotas(
            """
            "rotas": [{"passos": [
              {"nome": "player", "modelo": "https://exemplo.invalid/player",
               "extrair": {
                 "token": {"tipo": "regex",
                           "padrao": "player_token\\s*=\\s*'([^']+)'"},
                 "opcoes": {"tipo": "regex", "padrao": "data-id=\"([^\"]+)\"",
                            "todos": true, "limite": 3,
                            "secaoPadrao": "aba data-target=\"(\\d)\"(.*?)(?=aba|$)",
                            "secaoValor": "1", "secaoObrigatoria": true}
               }},
              {"nome": "candidatas", "paraCada": "opcoes", "limiteCandidatos": 3,
               "subpassos": [
                 {"nome": "opcao", "metodo": "POST",
                  "modelo": "https://exemplo.invalid/api",
                  "corpoFormulario": {"video_id": "{item}", "token": "{token}"},
                  "extrair": {"embed": {"tipo": "json", "caminho": "$.data.url",
                                        "transformacoes": ["base64"]}}},
                 {"nome": "embed", "modelo": "{embed}",
                  "extrair": {"resultado": {"tipo": "regex",
                                            "padrao": "(https://[^\\s\"']+\\.m3u8)",
                                            "preTransformacoes": ["desescapar-barras"]}}}
               ]}
            ]}]
            """,
        )
        val embedB64 = "aHR0cHM6Ly9jZG4uZXhlbXBsby5pbnZhbGlkL2VtYmVk" // https://cdn.exemplo.invalid/embed
        val motor = MotorReceita(transportar = { pedido ->
            when {
                pedido.endereco.endsWith("/player") -> RespostaReceita(
                    200,
                    """
                    player_token = 'tok'
                    aba data-target="2" data-id="leg1"
                    aba data-target="1" data-id="dub1" data-id="dub2"
                    """.trimIndent(),
                )
                pedido.endereco.endsWith("/api") -> {
                    // Só a segunda opção da aba dub entrega embed.
                    if (pedido.corpoFormulario?.get("video_id") == "dub2") {
                        RespostaReceita(200, """{"data":{"url":"$embedB64"}}""")
                    } else {
                        RespostaReceita(200, """{"data":{"url":""}}""")
                    }
                }
                else -> RespostaReceita(
                    200,
                    """{"file":"https:\/\/cdn.exemplo.invalid\/v.m3u8"}""",
                )
            }
        })
        // Embed extraído aponta para host não declarado: o passo tem que
        // recusar, mesmo com a cadeia inteira montada.
        try {
            motor.resolver(receita, "filme/abc?audio=dub")
            fail("embed fora dos domínios declarados tinha que falhar")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("não resolveu"))
        }
    }

    @Test
    fun `paraCada fecha no candidato que responde`() {
        val receita = receitaRotas(
            """
            "rotas": [{"passos": [
              {"nome": "lista", "modelo": "https://exemplo.invalid/lista",
               "extrair": {"ids": {"tipo": "regex", "padrao": "idS=\"([0-9A-Fa-f]+)\"",
                                   "todos": true, "distintos": true, "limite": 2}}},
              {"nome": "candidatos", "paraCada": "ids", "limiteCandidatos": 2,
               "subpassos": [
                 {"nome": "video", "metodo": "POST",
                  "modelo": "https://exemplo.invalid/video",
                  "corpoFormulario": {"idS": "{item}"},
                  "repeticoes": 2,
                  "extrair": {"resultado": {"tipo": "json",
                                            "caminho": "$.link"}}}]}
            ]}]
            """,
        )
        var chamadasVideo = 0
        val motor = MotorReceita(transportar = { pedido ->
            if (pedido.endereco.endsWith("/lista")) {
                RespostaReceita(200, """idS="AAAA" idS="AAAA" idS="BBBB" """)
            } else {
                chamadasVideo++
                if (pedido.corpoFormulario?.get("idS") == "BBBB") {
                    RespostaReceita(200, """{"link":"https://cdn.exemplo.invalid/b.m3u8"}""")
                } else {
                    RespostaReceita(200, """{"link":""}""")
                }
            }
        })
        assertEquals(
            "https://cdn.exemplo.invalid/b.m3u8",
            motor.resolver(receita, "serie/abc/1/2").endereco,
        )
        // AAAA repetido 2x (repeticoes) e BBBB 1x.
        assertEquals(3, chamadasVideo)
    }

    @Test
    fun `packer e preferencia de definicao`() {
        val receita = receitaRotas(
            """
            "rotas": [{"passos": [
              {"nome": "embed", "modelo": "https://exemplo.invalid/embed",
               "extrair": {"resultado": {"tipo": "regex",
                                         "padrao": "wurl=\"([^\"]+)\"",
                                         "preTransformacoes": ["desempacotar-packer"],
                                         "transformacoes": ["url-absoluta"]}}}
            ]}]
            """,
        )
        val motor = MotorReceita(transportar = {
            RespostaReceita(
                200,
                "eval(function(p,a,c,k,e,d){}('0=\"//cdn.exemplo.invalid/v.mp4\"'," +
                    "36,1,'wurl'.split('|')))",
            )
        })
        assertEquals(
            "https://cdn.exemplo.invalid/v.mp4",
            motor.resolver(receita, "filme/abc").endereco,
        )

        val receitaDados = receitaRotas(
            """
            "rotas": [{"passos": [
              {"nome": "detalhe", "modelo": "https://exemplo.invalid/detalhe",
               "extrair": {"dados": {"tipo": "regex",
                                     "padrao": "__DADOS__\"[^>]*>(.*?)</script>",
                                     "dotAll": true}}},
              {"nome": "midia", "fonteVariavel": "dados",
               "extrair": {"resultado": {"tipo": "json-filtro",
                                         "caminho": "$.lista[*]",
                                         "campoFiltro": "definicao",
                                         "valoresPreferidos": ["SD", "FD"],
                                         "campoValor": "url"}}}
            ]}]
            """,
        )
        val motorDados = MotorReceita(transportar = {
            RespostaReceita(
                200,
                """<script id="__DADOS__">{"lista":[
                     {"definicao":"FD","url":"https://cdn.exemplo.invalid/fd.m3u8"},
                     {"definicao":"SD","url":"https://cdn.exemplo.invalid/sd.m3u8"}]}
                   </script>""",
            )
        })
        assertEquals(
            "https://cdn.exemplo.invalid/sd.m3u8",
            motorDados.resolver(receitaDados, "filme/abc").endereco,
        )
    }

    @Test
    fun `nao repete status declarado e modelos alternativos`() {
        val receita = receitaRotas(
            """
            "rotas": [{"passos": [
              {"nome": "ajax", "metodo": "POST",
               "modelos": ["https://exemplo.invalid/ajax",
                           "https://exemplo.invalid/ajax-reserva"],
               "repeticoes": 2, "naoRepetirStatus": [403],
               "extrair": {"resultado": {"tipo": "json", "caminho": "$.link"}}}
            ]}]
            """,
        )
        val tentativas = mutableListOf<String>()
        val motor = MotorReceita(transportar = { pedido ->
            tentativas += pedido.endereco
            if (pedido.endereco.endsWith("/ajax")) {
                RespostaReceita(403, "bloqueado")
            } else {
                RespostaReceita(200, """{"link":"https://cdn.exemplo.invalid/a.m3u8"}""")
            }
        })
        assertEquals(
            "https://cdn.exemplo.invalid/a.m3u8",
            motor.resolver(receita, "filme/abc").endereco,
        )
        // 403 não repetiu no primeiro modelo; caiu direto para o reserva.
        assertEquals(2, tentativas.size)
    }

    @Test
    fun `modelo de passo fora dos dominios e recusado no parse`() {
        try {
            receitaRotas(
                """
                "rotas": [{"passos": [
                  {"nome": "x", "modelo": "https://outro.invalid/x",
                   "extrair": {"resultado": {"tipo": "regex", "padrao": "(https://.+)"}}}
                ]}]
                """,
            )
            fail("modelo fora dos domínios tinha que falhar no parse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("domínios"))
        }
    }

    @Test
    fun `formato simples prefere direta antes do proxy`() {
        val receita = Receita.parse(
            """
            {
              "astro": "Teste", "esquema": "teste", "versao": 1,
              "idRegex": "^[a-z0-9-]+$",
              "dominios": ["proxy.exemplo.invalid"],
              "pedido": {"metodo": "GET",
                         "modelo": "https://proxy.exemplo.invalid/stream/{id}.json",
                         "cabecalhos": {}, "timeoutMs": 10000},
              "extracao": {"tipo": "primeiro-http", "caminho": "$.streams[*].url",
                           "cabecalhosDoItem": "behaviorHints.proxyHeaders.request",
                           "preferirForaDosDominios": true},
              "cabecalhosPlay": {}, "cacheSegundos": 0
            }
            """.trimIndent(),
        )
        val motor = MotorReceita(buscar = { _, _, _ ->
            """{"streams":[
                 {"url":"https://proxy.exemplo.invalid/p.m3u8",
                  "behaviorHints":{"proxyHeaders":{"request":{"Referer":"https://proxy.exemplo.invalid/"}}}},
                 {"url":"https://cdn.exemplo.invalid/direta.m3u8",
                  "behaviorHints":{"proxyHeaders":{"request":{"Referer":"https://cdn.exemplo.invalid/"}}}}
               ]}"""
        })
        val resolucao = motor.resolver(receita, "canal-1")
        assertEquals("https://cdn.exemplo.invalid/direta.m3u8", resolucao.endereco)
        assertEquals("https://cdn.exemplo.invalid/", resolucao.cabecalhosPlay["Referer"])
    }

    @Test
    fun `base64 puro e id fora do padrao`() {
        assertEquals(
            "https://exemplo.invalid/x",
            MotorReceita.decodificarBase64("aHR0cHM6Ly9leGVtcGxvLmludmFsaWQveA=="),
        )
        val receita = receitaRotas(
            """
            "rotas": [{"passos": [
              {"nome": "x", "modelo": "https://exemplo.invalid/x",
               "extrair": {"resultado": {"tipo": "regex", "padrao": "(https://.+)"}}}
            ]}]
            """,
        )
        val motor = MotorReceita(transportar = { RespostaReceita(200, "https://a.invalid/") })
        try {
            motor.resolver(receita, "../etc")
            fail("id fora do padrão tinha que falhar")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("padrão"))
        }
    }

    @Test
    fun `json-streams descarta promo pontua audio e qualidade e traz cabecalhos`() {
        val receita = Receita.parse(
            """
            {
              "astro": "Castor", "esquema": "teste", "versao": 1,
              "tetoResolucaoMs": 45000,
              "idRegex": "^(tt\\d+)(?::(\\d+):(\\d+))?/?(?:\\?(.*))?$",
              "idVariaveis": ["tt", "temporada", "episodio", "query"],
              "dominios": ["exemplo.invalid"],
              "variaveis": {"audioFinal": {"primeiraDe": ["audio"]}},
              "cabecalhosPlay": {"User-Agent": "Fixo"},
              "cacheSegundos": 0,
              "rotas": [
                {"quando": {"temporada": "*"}, "passos": [{
                  "nome": "streams", "timeoutMs": 40000,
                  "modelo": "https://exemplo.invalid/stream/series/{tt}:{temporada}:{episodio}.json",
                  "extrair": {"resultado": {"tipo": "json-streams",
                    "caminho": "$.streams[*]", "campoValor": "url",
                    "camposRotulo": ["name", "title"], "audioVariavel": "audioFinal",
                    "cabecalhosDoItem": "behaviorHints.proxyHeaders.request"}}
                }]},
                {"quando": {"tt": "*"}, "passos": [{
                  "nome": "streams", "timeoutMs": 40000,
                  "modelo": "https://exemplo.invalid/stream/movie/{tt}.json",
                  "extrair": {"resultado": {"tipo": "json-streams",
                    "caminho": "$.streams[*]", "campoValor": "url",
                    "camposRotulo": ["name", "title"], "audioVariavel": "audioFinal",
                    "cabecalhosDoItem": "behaviorHints.proxyHeaders.request"}}
                }]}
              ],
              "resultado": {"variavel": "resultado"}
            }
            """.trimIndent(),
        )
        assertEquals(45_000, receita.tetoResolucaoMs)
        val pedidos = mutableListOf<String>()
        val motor = MotorReceita(transportar = { pedido ->
            pedidos += pedido.endereco
            RespostaReceita(
                200,
                """
                {"streams":[
                  {"name":"Promo","externalUrl":"https://exemplo.invalid/promo"},
                  {"name":"1080p Legendado","url":"https://cdn.exemplo.invalid/leg.m3u8"},
                  {"name":"720p Dublado","url":"https://cdn.exemplo.invalid/dub720.m3u8"},
                  {"name":"1080p Dublado","url":"https://cdn.exemplo.invalid/dub1080.m3u8",
                   "behaviorHints":{"proxyHeaders":{"request":{
                     "User-Agent":"DoItem","Referer":"https://exemplo.invalid/"}}}},
                  {"name":"4K Dual","url":"https://cdn.exemplo.invalid/dual4k.m3u8"}
                ]}
                """.trimIndent(),
            )
        })
        val serie = motor.resolver(receita, "tt123:2:5?audio=dub", mapOf("audio" to "dub"))
        assertEquals("https://cdn.exemplo.invalid/dub1080.m3u8", serie.endereco)
        assertEquals("DoItem", serie.cabecalhosPlay["User-Agent"])
        assertEquals("https://exemplo.invalid/", serie.cabecalhosPlay["Referer"])
        assertTrue(pedidos[0].endsWith("/stream/series/tt123:2:5.json"))
        // Sem áudio declarado: qualidade manda, dual não inventa áudio.
        val filme = motor.resolver(receita, "tt123")
        assertEquals("https://cdn.exemplo.invalid/leg.m3u8", filme.endereco)
        assertTrue(pedidos[1].endsWith("/stream/movie/tt123.json"))
    }
}
