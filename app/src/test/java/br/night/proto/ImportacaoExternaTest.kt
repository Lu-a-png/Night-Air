package br.night.proto

import br.night.proto.data.AgrupadorExterno
import br.night.proto.data.FalhaDetectorException
import br.night.proto.data.M3uParser
import br.night.proto.data.TiposLista
import br.night.proto.data.XtreamParser
import br.night.proto.data.credencialXtreamDoLink
import br.night.proto.data.fraseErroExterna
import br.night.proto.data.montarLinkXtream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/** M3U torto + Xtream de amostra, sem servidor/credencial real. */
class ImportacaoExternaTest {

    private val m3uTorto = """
        #EXTM3U url-tvg="https://exemplo.com/guia.xml.gz"
        #EXTINF:-1 tvg-id="canal1" tvg-logo="https://exemplo.com/logo.png" group-title="Abertos",Canal Um
        https://exemplo.com/canal1.m3u8
        #EXTINF:-1 tvg-id="canal1" group-title="Abertos",Canal Um
        https://exemplo.com/canal1-reserva.m3u8
        #EXTINF:-1 group-title="Abertos",Canal Um
        https://exemplo.com/canal1.m3u8
        #EXTINF:-1 group-title="Filmes",Um Filme (2020)
        #EXTVLCOPT:http-referrer=https://exemplo.com/
        #EXTVLCOPT:http-user-agent=AgenteTeste/1.0
        https://exemplo.com/filme.mp4
        #EXTINF:-1 group-title="Séries",Minha Série S01E02
        https://exemplo.com/serie-s01e02.mp4
        #EXTINF:-1 group-title="Séries",Minha Série S01E01
        https://exemplo.com/serie-s01e01.mp4
        #EXTINF:-1 group-title="Adulto",Canal Adulto
        https://exemplo.com/adulto.m3u8
        #EXTINF:-1,Sem Atributo Nenhum
        https://exemplo.com/sem-atributo.m3u8
        https://exemplo.com/orfao.m3u8
    """.trimIndent()

    @Test
    fun m3uTortoClassificaAgrupaERespeitaTipos() {
        val agrupador = AgrupadorExterno()
        val cabecalho = M3uParser.parse(
            ByteArrayInputStream(m3uTorto.toByteArray()),
            TiposLista.TODOS,
        ) { agrupador.adicionar(it) }
        assertEquals("https://exemplo.com/guia.xml.gz", cabecalho.epgUrl)
        // Canal Um (2 fontes, URL igual descartada) + Adulto +
        // Sem Atributo + órfão = 4 canais.
        assertEquals(4, agrupador.total(TiposLista.CANAIS))
        assertEquals(1, agrupador.total(TiposLista.FILMES))
        assertEquals(2, agrupador.total(TiposLista.SERIES))
        val canalUm = agrupador.grupos().first {
            it.primeiro.nome == "Canal Um"
        }
        assertEquals(2, canalUm.fontes.size)
        assertEquals("canal1", canalUm.primeiro.epgId)
        val filme = agrupador.grupos().first {
            it.primeiro.tipo == TiposLista.FILMES
        }
        assertEquals(2020, filme.primeiro.ano)
        assertEquals("https://exemplo.com/", filme.fontes[0].referer)
        assertEquals("AgenteTeste/1.0", filme.fontes[0].agente)
        val adulto = agrupador.grupos().first {
            it.primeiro.nome == "Canal Adulto"
        }
        assertEquals("Adulto +18", adulto.primeiro.categoria)
        val ep = agrupador.grupos().first {
            it.primeiro.temporada == 1 && it.primeiro.episodio == 2
        }
        assertEquals("Minha Série", ep.primeiro.nome)

        // Tipo desligado não importa.
        val soCanais = AgrupadorExterno()
        M3uParser.parse(
            ByteArrayInputStream(m3uTorto.toByteArray()),
            setOf(TiposLista.CANAIS),
        ) { soCanais.adicionar(it) }
        assertEquals(0, soCanais.total(TiposLista.FILMES))
        assertEquals(0, soCanais.total(TiposLista.SERIES))
    }

    @Test
    fun m3uGzip() {
        val saida = ByteArrayOutputStream()
        GZIPOutputStream(saida).use {
            it.write(m3uTorto.toByteArray())
        }
        val agrupador = AgrupadorExterno()
        M3uParser.parse(
            ByteArrayInputStream(saida.toByteArray()),
            TiposLista.TODOS,
        ) { agrupador.adicionar(it) }
        assertEquals(4, agrupador.total(TiposLista.CANAIS))
    }

    @Test
    fun xtreamContaECredencialSemVazar() {
        val link = montarLinkXtream(
            "painel.exemplo.com:8080", "usuario teste", "senha-secreta",
        )
        val cred = credencialXtreamDoLink(link)!!
        assertEquals("https://painel.exemplo.com:8080", cred.servidor)
        assertEquals("usuario teste", cred.usuario)
        val conta = XtreamParser.conta(
            """{"user_info":{"auth":1,"status":"Active",
            "exp_date":"1893456000","active_cons":"1",
            "max_connections":"2"}}""",
        )
        assertTrue(conta.ativa)
        assertTrue(conta.frase().contains("vence em"))
        assertFalse(conta.frase().contains("senha"))
        try {
            XtreamParser.conta(
                """{"user_info":{"auth":0,"status":"Disabled"}}""",
            )
            fail("login recusado devia falhar")
        } catch (e: FalhaDetectorException) {
            assertTrue(e.frase.contains("Login recusado"))
            assertFalse(e.frase.contains("senha-secreta"))
        }
        val frase = fraseErroExterna(
            "painel", java.io.IOException("HTTP 403"),
        )
        assertFalse(frase.contains("exemplo"))
        assertFalse(frase.contains("senha"))
    }

    @Test
    fun xtreamStreamsEEpisodios() {
        val cred = credencialXtreamDoLink(
            montarLinkXtream("https://painel.exemplo.com", "u", "p"),
        )!!
        val cats = XtreamParser.categorias(
            """[{"category_id":"1","category_name":"Abertos"},
            {"category_id":"2","category_name":"Adulto"}]""",
        )
        val agrupador = AgrupadorExterno()
        XtreamParser.aoVivo(
            """[{"stream_id":10,"name":"Canal X","category_id":"1",
            "stream_icon":"https://exemplo.com/x.png",
            "epg_channel_id":"x.tv"},
            {"stream_id":11,"name":"Canal Y","category_id":"2",
            "is_adult":1}]""",
            cats, cred,
        ) { agrupador.adicionar(it) }
        XtreamParser.filmes(
            """[{"stream_id":20,"name":"Filme X","category_id":"1",
            "container_extension":"mkv","plot":"Uma sinopse."}]""",
            cats, cred,
        ) { agrupador.adicionar(it) }
        XtreamParser.series(
            """[{"series_id":30,"name":"Série X","category_id":"1",
            "cover":"https://exemplo.com/c.jpg","plot":"Outra."}]""",
            cats,
        ) { agrupador.adicionar(it) }
        assertEquals(2, agrupador.total(TiposLista.CANAIS))
        assertEquals(1, agrupador.total(TiposLista.FILMES))
        assertEquals(1, agrupador.total(TiposLista.SERIES))
        val filme = agrupador.grupos().first {
            it.primeiro.tipo == TiposLista.FILMES
        }
        assertEquals("Uma sinopse.", filme.primeiro.sinopse)
        assertTrue(filme.fontes[0].endereco.endsWith("/movie/u/p/20.mkv"))
        val adulto = agrupador.grupos().first {
            it.primeiro.nome == "Canal Y"
        }
        assertEquals("Adulto +18", adulto.primeiro.categoria)

        val eps = XtreamParser.episodiosSerie(
            """{"episodes":{"1":[
            {"id":"99","season":1,"episode_num":2,
            "container_extension":"mp4"},
            {"id":"98","season":1,"episode_num":1,
            "container_extension":"mp4"}]}}""",
            cred,
        )
        assertEquals(2, eps.size)
        assertEquals(1, eps[0].episodio)
        assertTrue(eps[0].fonte.endereco.endsWith("/series/u/p/98.mp4"))
    }
}
