package br.night.proto

import br.night.proto.data.FormatoLista
import br.night.proto.data.IndiceNight1
import br.night.proto.data.ListaInfo
import br.night.proto.data.TiposLista
import br.night.proto.data.impressaoLista
import br.night.proto.data.lerTiposJson
import br.night.proto.data.sugerirTipos
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tipos marcáveis em combinação (2027-01-02): migração com os
 * três, pelo menos um, etapas só do ligado e declarado,
 * sugestão pelo conteúdo e impressão muda com a seleção.
 */
class TiposListaTest {

    @Test
    fun listaAntigaNasceComOsTres() {
        val lista = ListaInfo(
            id = "x", nome = "Lista", link = "https://exemplo.com",
            tipo = "desconhecida",
        )
        assertEquals(TiposLista.TODOS, lista.tipos)
        assertEquals(TiposLista.TODOS, lerTiposJson(null))
        assertEquals(TiposLista.TODOS, lerTiposJson(JSONArray()))
        assertEquals(
            TiposLista.TODOS,
            lerTiposJson(JSONArray(listOf("estranho"))),
        )
        assertEquals(
            setOf(TiposLista.CANAIS, TiposLista.SERIES),
            lerTiposJson(JSONArray(listOf("series", "canais"))),
        )
    }

    @Test
    fun combinacaoSalvaERotulo() {
        val tipos = setOf(TiposLista.FILMES, TiposLista.CANAIS)
        assertEquals("Canais + Filmes", TiposLista.rotuloCombinacao(tipos))
        assertEquals(
            "Séries",
            TiposLista.rotuloCombinacao(setOf(TiposLista.SERIES)),
        )
        val lista = ListaInfo(
            id = "x", nome = "Lista", link = "https://exemplo.com",
            tipo = "desconhecida", tipos = tipos,
        )
        assertEquals(tipos, lista.tipos)
    }

    @Test
    fun peloMenosUmObrigatorio() {
        var tipos = TiposLista.TODOS
        tipos = TiposLista.alternar(tipos, TiposLista.CANAIS, false)
        tipos = TiposLista.alternar(tipos, TiposLista.FILMES, false)
        assertEquals(setOf(TiposLista.SERIES), tipos)
        // Desligar o último não desliga.
        tipos = TiposLista.alternar(tipos, TiposLista.SERIES, false)
        assertEquals(setOf(TiposLista.SERIES), tipos)
        tipos = TiposLista.alternar(tipos, TiposLista.CANAIS, true)
        assertEquals(
            setOf(TiposLista.CANAIS, TiposLista.SERIES), tipos,
        )
    }

    @Test
    fun soCanaisNaoImportaVodEReligarTraz() {
        val soCanais = TiposLista.etapas(
            setOf(TiposLista.CANAIS),
            temCanais = true, temFilmes = true, temSeries = true,
        )
        assertTrue(soCanais.canais)
        assertFalse(soCanais.filmes)
        assertFalse(soCanais.series)
        assertFalse(soCanais.temVod)

        val religado = TiposLista.etapas(
            TiposLista.TODOS,
            temCanais = true, temFilmes = true, temSeries = true,
        )
        assertTrue(religado.canais && religado.filmes && religado.series)

        // Ligado mas não declarado não roda; nenhum casa = aviso.
        val semCasa = TiposLista.etapas(
            setOf(TiposLista.FILMES),
            temCanais = true, temFilmes = false, temSeries = false,
        )
        assertFalse(semCasa.alguma)
    }

    @Test
    fun secoesEscondemDesligado() {
        assertEquals(
            listOf(0),
            TiposLista.secoesVisiveis(listOf(setOf(TiposLista.CANAIS))),
        )
        assertEquals(
            listOf(0, 1, 2),
            TiposLista.secoesVisiveis(
                listOf(
                    setOf(TiposLista.CANAIS),
                    setOf(TiposLista.FILMES, TiposLista.SERIES),
                ),
            ),
        )
        assertEquals(listOf(0, 1, 2), TiposLista.secoesVisiveis(emptyList()))
    }

    @Test
    fun sugestaoPeloConteudo() {
        val indice = """
            formato: night1
            canais: 1909
        """.trimIndent().toByteArray()
        assertEquals(
            setOf(TiposLista.CANAIS),
            sugerirTipos(FormatoLista.NIGHT1, indice),
        )
        val vod = """
            formato: night1
            filmes: 100
            series: 20
        """.trimIndent().toByteArray()
        assertEquals(
            setOf(TiposLista.FILMES, TiposLista.SERIES),
            sugerirTipos(FormatoLista.NIGHT1, vod),
        )
        val m3uFilme = """
            #EXTM3U
            #EXTINF:-1 group-title="Filmes",Um filme
            https://exemplo.com/filme.mp4
        """.trimIndent().toByteArray()
        assertEquals(
            setOf(TiposLista.FILMES),
            sugerirTipos(FormatoLista.M3U, m3uFilme),
        )
        val m3uCanal = """
            #EXTM3U
            #EXTINF:-1 group-title="Abertos",Canal Um
            https://exemplo.com/canal.m3u8
        """.trimIndent().toByteArray()
        assertEquals(
            setOf(TiposLista.CANAIS),
            sugerirTipos(FormatoLista.M3U, m3uCanal),
        )
        assertEquals(
            TiposLista.TODOS,
            sugerirTipos(FormatoLista.XTREAM, ByteArray(0)),
        )
        assertEquals(
            setOf(TiposLista.CANAIS),
            sugerirTipos(FormatoLista.XMLTV, ByteArray(0)),
        )
    }

    @Test
    fun impressaoMudaComTipos() {
        val indice = IndiceNight1("1", 10, 20, 30)
        assertNotEquals(
            impressaoLista("https://exemplo.com/", indice, TiposLista.TODOS),
            impressaoLista(
                "https://exemplo.com/", indice,
                setOf(TiposLista.CANAIS),
            ),
        )
    }
}
