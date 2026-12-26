package br.night.proto

import br.night.proto.data.Genero
import br.night.proto.data.MotorReceita
import br.night.proto.data.Night1Parser
import br.night.proto.data.Receita
import br.night.proto.data.VodParser
import br.night.proto.data.nomeDeLista
import br.night.proto.data.normalizarIdFonte
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class VodReceitaTest {

    @Test
    fun `parseia filme com audio placeholder e categoria unica`() {
        val texto = """
            @filme
            titulo: Filme Teste
            ano: 2024
            genero: Comédia, Animação
            capa: https://exemplo.invalid/capa.jpg
            sinopse: Sinopse não informada.
            colecao: Franquia Teste
            fonte: https://exemplo.invalid/a.mp4 | dub
            fonte: megafilmeshd1://filme-teste | megafilmeshd1
            fonte: mega://123?audio=leg
            @fim
            @filme
            titulo: Sem Fonte
            @fim
        """.trimIndent()
        val blocos = mutableListOf<br.night.proto.data.BlocoVod>()
        val total = VodParser.parseArquivo(StringReader(texto), "filme") { blocos += it }
        assertEquals(1, total)
        val bloco = blocos[0]
        assertEquals("Animação", bloco.titulo.categoria)
        assertNull(bloco.titulo.sinopse)
        assertEquals(listOf("Franquia Teste"), bloco.colecoes)
        assertEquals(3, bloco.fontes.size)
        assertEquals("dub", bloco.fontes[0].audio)
        assertEquals("Direto", bloco.fontes[0].astro)
        // Rótulo que é token de esquema some e áudio fica não declarado.
        assertEquals("Fênix", bloco.fontes[1].astro)
        assertNull(bloco.fontes[1].audio)
        assertNull(bloco.fontes[1].rotuloLimpo)
        // Áudio pelo parâmetro do endereço.
        assertEquals("Órion", bloco.fontes[2].astro)
        assertEquals("leg", bloco.fontes[2].audio)
    }

    @Test
    fun `parseia serie episodios reservas e sinopse real`() {
        val texto = """
            @serie
            titulo: Série Teste
            genero: Drama, Terror
            sinopse: Uma sinopse de verdade.
            ep: 0x1 | https://exemplo.invalid/especial.mp4 | dub
            ep: 1x1 | https://exemplo.invalid/e1.mp4 | dub
            ep: 1x1 | pobreflix://serie/serie-teste/1/1?audio=dub
            ep: 1x2 | https://exemplo.invalid/e2.mp4
            @fim
        """.trimIndent()
        val bloco = VodParser.parseBloco(texto, "serie")!!
        assertEquals("Terror", bloco.titulo.categoria)
        assertEquals("Uma sinopse de verdade.", bloco.titulo.sinopse)
        assertEquals(4, bloco.episodios.size)
        assertEquals(3, bloco.titulo.nEpisodios)
        assertEquals(2, bloco.titulo.nTemporadas)
        assertEquals(0, bloco.episodios[0].temporada)
        assertEquals("Capela", bloco.episodios[2].fonte.astro)
        assertEquals("dub", bloco.episodios[2].fonte.audio)
        assertNull(bloco.episodios[3].fonte.audio)
        assertNull(VodParser.parseEp("sem formato"))
    }

    @Test
    fun `genero sem declaracao e desconhecido`() {
        assertEquals("Sem categoria", Genero.categoria(null))
        assertEquals("Sem categoria", Genero.categoria(""))
        assertEquals("Doramas", Genero.categoria("Doramas"))
        assertEquals("Suspense", Genero.categoria("Thriller, Drama"))
        assertEquals("Adulto", Genero.categoria("Drama, Adulto"))
    }

    @Test
    fun `indice vod declara filmes series e linhas ep`() {
        val indice = Night1Parser.parseIndice(
            StringReader(
                "formato: night1\nversao: 2026-12-20\nfilmes: 39330\n" +
                    "series: 12185\nepisodios: 956755\n",
            ),
        )
        assertEquals(39330, indice.filmesDeclarados)
        assertEquals(12185, indice.seriesDeclaradas)
        assertEquals(956755, indice.linhasEpDeclaradas)
    }

    private val jsonReceitaItem = """
        {
          "astro": "Lyra",
          "esquema": "teste",
          "versao": 1,
          "idRegex": "^[a-z0-9][a-z0-9_-]*$",
          "dominios": ["exemplo.invalid"],
          "pedido": {
            "metodo": "GET",
            "modelo": "https://exemplo.invalid/stream/tv/{id}.json",
            "cabecalhos": {"User-Agent": "Teste"},
            "timeoutMs": 10000
          },
          "extracao": {
            "tipo": "primeiro-http",
            "caminho": "$.streams[*].url",
            "cabecalhosDoItem": "behaviorHints.proxyHeaders.request"
          },
          "cabecalhosPlay": {"User-Agent": "Fixo", "Accept": "*/*"},
          "cacheSegundos": 0
        }
    """.trimIndent()

    @Test
    fun `cabecalhos do item escolhido vencem os fixos com allowlist`() {
        val receita = Receita.parse(jsonReceitaItem)
        assertEquals(
            "behaviorHints.proxyHeaders.request",
            receita.cabecalhosDoItem,
        )
        val motor = MotorReceita(buscar = { _, _, _ ->
            """
            {"streams":[
              {"url":"https://cdn.exemplo.invalid/a.m3u8",
               "behaviorHints":{"proxyHeaders":{"request":{
                 "User-Agent":"DoItem","Referer":"https://exemplo.invalid/",
                 "X-Fora":"nao","Origin":"","Accept-Language":"pt-BR"}}}},
              {"url":"https://cdn.exemplo.invalid/b.m3u8",
               "behaviorHints":{"proxyHeaders":{"request":{"User-Agent":"OutroItem"}}}}
            ]}
            """.trimIndent()
        })
        val resolucao = motor.resolver(receita, "canal-1")
        assertEquals("https://cdn.exemplo.invalid/a.m3u8", resolucao.endereco)
        // Item vence o fixo; allowlist barra X-Fora; vazio descartado.
        assertEquals("DoItem", resolucao.cabecalhosPlay["User-Agent"])
        assertEquals("https://exemplo.invalid/", resolucao.cabecalhosPlay["Referer"])
        assertEquals("pt-BR", resolucao.cabecalhosPlay["Accept-Language"])
        assertEquals("*/*", resolucao.cabecalhosPlay["Accept"])
        assertTrue("X-Fora" !in resolucao.cabecalhosPlay)
        assertTrue("Origin" !in resolucao.cabecalhosPlay)
    }

    @Test
    fun `cabecalhos do item descarta crlf e valor longo`() {
        val receita = Receita.parse(jsonReceitaItem)
        val longo = "x".repeat(600)
        val motor = MotorReceita(buscar = { _, _, _ ->
            """{"streams":[{"url":"https://cdn.exemplo.invalid/a.m3u8",
               "behaviorHints":{"proxyHeaders":{"request":{
                 "Referer":"https://exemplo.invalid/\r\nInjected: 1",
                 "User-Agent":"$longo","Origin":"https://exemplo.invalid"}}}}]}"""
        })
        val resolucao = motor.resolver(receita, "canal-1")
        assertTrue("Referer" !in resolucao.cabecalhosPlay)
        // UA longo descartado: fica o fixo da receita.
        assertEquals("Fixo", resolucao.cabecalhosPlay["User-Agent"])
        assertEquals("https://exemplo.invalid", resolucao.cabecalhosPlay["Origin"])
    }

    @Test
    fun `normaliza id antes do motor`() {
        assertEquals("canal-1", normalizarIdFonte("tvvio://Canal-1/"))
        assertEquals("canal_2", normalizarIdFonte("ntctv://CANAL_2?x=1"))
        assertEquals("abc", normalizarIdFonte("tvplay://abc#frag"))
        assertEquals("123", normalizarIdFonte("iracema://123"))
    }

    @Test
    fun `nome de lista personalizado e sugestao`() {
        assertEquals("Meus canais", nomeDeLista("  Meus canais  ", "canais"))
        assertEquals("Canais", nomeDeLista("", "canais"))
        assertEquals("Filmes e séries", nomeDeLista(null, "vod"))
        assertEquals("Minha lista", nomeDeLista(" ", "desconhecida"))
        assertEquals(60, nomeDeLista("x".repeat(80), "canais").length)
    }

    @Test
    fun `fonte-serie expande nos episodios conhecidos e na grade`() {
        val texto = """
            @serie
            titulo: Série Reserva
            genero: Drama
            fonte-serie: kingcine://tt123 | dub
            fonte-serie: fenix://tt123 | leg
            temporadas: 1:3,2:1
            ep: 1x1 | https://exemplo.invalid/e1.mp4 | dub
            ep: 1x2 | https://exemplo.invalid/e2.mp4 | dub
            @fim
            @serie
            titulo: Só Grade
            genero: Drama
            fonte-serie: fenix://tt999
            temporadas: 1:2
            @fim
            @serie
            titulo: Sem Grade Nem Ep
            genero: Drama
            fonte-serie: kingcine://tt555 | dub
            @fim
        """.trimIndent()
        val blocos = mutableListOf<br.night.proto.data.BlocoVod>()
        VodParser.parseArquivo(StringReader(texto), "serie") { blocos += it }
        // Sem episódio conhecido nem grade, a linha não inventa episódio.
        assertEquals(2, blocos.size)
        val bloco = blocos[0]
        // 2 ep: próprios + 2 fonte-serie x 4 episódios conhecidos/grade.
        assertEquals(10, bloco.episodios.size)
        assertEquals(4, bloco.titulo.nEpisodios)
        assertEquals(2, bloco.titulo.nTemporadas)
        val doEp = bloco.episodios.filter { it.temporada == 1 && it.episodio == 3 }
        assertEquals(listOf("Castor", "Pólux"), doEp.map { it.fonte.astro })
        assertEquals(listOf("dub", "leg"), doEp.map { it.fonte.audio })
        assertTrue(doEp[0].fonte.endereco.endsWith(":1:3?audio=dub"))
        // Reservas depois das fontes próprias do episódio.
        val ep1 = bloco.episodios.filter { it.temporada == 1 && it.episodio == 1 }
        assertEquals("Direto", ep1[0].fonte.astro)
        // Só grade + fonte-serie sem áudio: válida, áudio não declarado.
        assertEquals(2, blocos[1].episodios.size)
        assertEquals("Pólux", blocos[1].episodios[0].fonte.astro)
        assertNull(blocos[1].episodios[0].fonte.audio)
    }
}
