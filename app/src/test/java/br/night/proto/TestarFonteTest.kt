package br.night.proto

import br.night.proto.data.Fonte
import br.night.proto.data.MotorReceita
import br.night.proto.data.Receita
import br.night.proto.data.CabecalhosFonte
import br.night.proto.data.RespostaReceita
import br.night.proto.data.resolverFonte
import br.night.proto.data.tetoPlayFonteMs
import br.night.proto.data.tetoTesteFonteMs
import br.night.proto.data.testarFonte
import br.night.proto.data.testarFontesProgressivo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regressão v0.2.1: "Testar fontes derrubando o app" e play fechando em
 * todos os títulos. Falha de receita — inclusive Error, não só
 * Exception — tem que virar "Falhou" na linha, nunca derrubar.
 */
class TestarFonteTest {

    private val jsonReceita = """
        {
          "astro": "Rigel",
          "esquema": "teste",
          "versao": 1,
          "idRegex": "^[0-9]+$",
          "dominios": ["exemplo.invalid"],
          "pedido": {
            "metodo": "GET",
            "modelo": "https://exemplo.invalid/stream/tv/fixo-{id}.json",
            "cabecalhos": {"User-Agent": "Teste"},
            "timeoutMs": 10000
          },
          "extracao": {"tipo": "primeiro-http", "caminho": "$.streams[*].url"},
          "cabecalhosPlay": {},
          "cacheSegundos": 0
        }
    """.trimIndent()

    @Test
    fun `error da receita vira Falhou sem derrubar`() {
        val receita = Receita.parse(jsonReceita)
        val motor = MotorReceita(buscar = { _, _, _ ->
            throw StackOverflowError("packer estourou")
        })
        val fonte = Fonte(endereco = "teste://42")
        assertEquals(
            "Falhou",
            testarFonte(fonte, mapOf("teste" to receita), motor),
        )
    }

    @Test
    fun `excecao da receita vira Falhou`() {
        val receita = Receita.parse(jsonReceita)
        val motor = MotorReceita(buscar = { _, _, _ ->
            throw OutOfMemoryError("corpo gigante")
        })
        assertEquals(
            "Falhou",
            testarFonte(Fonte("teste://42"), mapOf("teste" to receita), motor),
        )
    }

    @Test
    fun `endereco direto invalido vira Falhou`() {
        assertEquals(
            "Falhou",
            testarFonte(Fonte("https://"), emptyMap(), MotorReceita()),
        )
        // Esquema sem receita avisa, não derruba.
        assertEquals(
            "Sem receita",
            testarFonte(Fonte("rtsp://exemplo.invalid/live"), emptyMap(), MotorReceita()),
        )
    }

    @Test
    fun `sem receita avisa sem derrubar`() {
        assertEquals(
            "Sem receita",
            testarFonte(Fonte("desconhecido://1"), emptyMap(), MotorReceita()),
        )
    }

    @Test
    fun `testar fontes responde linha a linha sem ficar mudo`() = runBlocking {
        // v0.2.4: sequencial parecia morto. Agora cada linha responde
        // ao terminar, Error vira Falhou e fonte travada bate no teto.
        val fontes = listOf(
            Fonte("https://cdn.exemplo.invalid/a.m3u8"),
            Fonte("https://cdn.exemplo.invalid/b.m3u8"),
            Fonte("https://cdn.exemplo.invalid/c.m3u8"),
        )
        val resultados = mutableMapOf<Int, String>()
        val inicio = System.currentTimeMillis()
        testarFontesProgressivo(
            fontes, emptyMap(), MotorReceita(),
            tetoMsPorFonte = 300,
            testar = { fonte ->
                when {
                    fonte.endereco.contains("/a.") -> "OK"
                    fonte.endereco.contains("/b.") ->
                        throw StackOverflowError("receita estourou")
                    else -> {
                        Thread.sleep(5_000)
                        "OK"
                    }
                }
            },
        ) { indice, resultado -> resultados[indice] = resultado }
        val duracao = System.currentTimeMillis() - inicio
        assertEquals("OK", resultados[0])
        assertEquals("Falhou", resultados[1])
        assertEquals("Falhou", resultados[2])
        assertTrue("teto por fonte nao segurou: ${duracao}ms", duracao < 3_000)
    }

    @Test
    fun `caminho direto do play resolve sem rede`() {
        val resolvida = resolverFonte(
            Fonte("https://cdn.exemplo.invalid/filme.m3u8"),
            emptyMap(),
            MotorReceita(),
        )
        assertEquals("https://cdn.exemplo.invalid/filme.m3u8", resolvida.endereco)
    }

    @Test
    fun `caminho com receita do play resolve com transporte falso`() {
        val receita = Receita.parse(jsonReceita)
        val motor = MotorReceita(buscar = { _, _, _ ->
            """{"streams":[{"url":"https://cdn.exemplo.invalid/a.m3u8"}]}"""
        })
        val resolvida = resolverFonte(
            Fonte("teste://7"), mapOf("teste" to receita), motor,
        )
        assertEquals("https://cdn.exemplo.invalid/a.m3u8", resolvida.endereco)
    }

    @Test
    fun `teto da fonte lenta vale no teste e no play`() {
        val lenta = Receita.parse(
            """
            {
              "astro": "Castor", "esquema": "lenta", "versao": 1,
              "tetoResolucaoMs": 45000,
              "idRegex": "^(tt\\d+)$", "idVariaveis": ["tt"],
              "dominios": ["exemplo.invalid"], "cacheSegundos": 0,
              "rotas": [{"passos": [{
                "nome": "streams", "timeoutMs": 40000,
                "modelo": "https://exemplo.invalid/{tt}.json",
                "extrair": {"resultado": {"tipo": "json", "caminho": "$.url"}}
              }]}]
            }
            """.trimIndent(),
        )
        val receitas = mapOf("lenta" to lenta)
        // Teto 45s + sonda do teste (10s) / abertura no motor (15s).
        assertEquals(55_000L, tetoTesteFonteMs(Fonte("lenta://tt1"), receitas))
        assertEquals(60_000L, tetoPlayFonteMs(Fonte("lenta://tt1"), receitas))
        // Receita sem teto declarado: piso de 20s, mesmas margens.
        val comum = Receita.parse(
            jsonReceita.replace("teste", "comum"),
        )
        val receitasComum = mapOf("comum" to comum)
        assertEquals(30_000L, tetoTesteFonteMs(Fonte("comum://7"), receitasComum))
        assertEquals(35_000L, tetoPlayFonteMs(Fonte("comum://7"), receitasComum))
        // Direto/sem receita: tetos de sempre.
        assertEquals(20_000L, tetoTesteFonteMs(Fonte("https://exemplo.invalid/a"), receitas))
        assertEquals(25_000L, tetoPlayFonteMs(Fonte("https://exemplo.invalid/a"), receitas))
    }

    @Test
    fun `cabecalhos gravados nas duas chaves inclusive vindo do cache`() {
        val receita = Receita.parse(
            """
            {
              "astro": "Órion", "esquema": "teste2", "versao": 1,
              "idRegex": "^(\\d+)$", "idVariaveis": ["codigo"],
              "dominios": ["exemplo.invalid", "embed.exemplo.invalid"],
              "cabecalhosPlay": {"Referer": "{origemEmbed}/"},
              "cacheSegundos": 1800,
              "rotas": [{"passos": [
                {"nome": "dados", "modelo": "https://exemplo.invalid/dados/{codigo}",
                 "extrair": {"baseEmbed": {"tipo": "json", "caminho": "$.base"}}},
                {"nome": "embed", "modelo": "{baseEmbed}abc",
                 "variaveisBrutas": ["baseEmbed"], "guardarOrigemEm": "origemEmbed",
                 "extrair": {"resultado": {"tipo": "json", "caminho": "$.url"}}}
              ]}]
            }
            """.trimIndent(),
        )
        var pedidos = 0
        val motor = MotorReceita(transportar = { pedido ->
            pedidos++
            if (pedido.endereco.contains("/dados/")) {
                RespostaReceita(200, """{"base":"https://embed.exemplo.invalid/e/"}""")
            } else {
                RespostaReceita(200, """{"url":"https://cdn.exemplo.invalid/v.mp4"}""")
            }
        })
        val fonte = Fonte("teste2://42")
        val primeira = resolverFonte(fonte, mapOf("teste2" to receita), motor)
        // Referer da base real do embed, não fixo.
        assertEquals("https://embed.exemplo.invalid/", primeira.cabecalhos["Referer"])
        assertEquals(
            "https://embed.exemplo.invalid/",
            CabecalhosFonte.ler(fonte.endereco)["Referer"],
        )
        assertEquals(
            "https://embed.exemplo.invalid/",
            CabecalhosFonte.ler(primeira.endereco)["Referer"],
        )
        // Segunda vez vem do cache da receita: sem rede, mesmos cabeçalhos.
        val pedidosAntes = pedidos
        val segunda = resolverFonte(fonte, mapOf("teste2" to receita), motor)
        assertEquals(pedidosAntes, pedidos)
        assertEquals(primeira.endereco, segunda.endereco)
        assertEquals("https://embed.exemplo.invalid/", segunda.cabecalhos["Referer"])
    }
}
