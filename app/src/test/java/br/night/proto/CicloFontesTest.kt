package br.night.proto

import br.night.proto.data.Fonte
import br.night.proto.data.TETO_CICLO_FONTES
import br.night.proto.data.mensagemNaoTocouCiclo
import br.night.proto.data.ordemCicloFontes
import br.night.proto.data.proximoIndiceCiclo
import br.night.proto.data.totalFontesMesmoAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Ciclo de fontes (o usuário, 2026-12-24): fonte clicada que não
 * toca tenta as outras do mesmo áudio em ciclo, dando a volta, até
 * uma tocar ou todas tentadas uma vez. Endereços de exemplo.
 */
class CicloFontesTest {

    private fun fonte(audio: String?): Fonte = Fonte(
        endereco = "https://exemplo.invalid/canal.m3u8",
        rotulo = audio,
    )

    @Test
    fun `comeca no meio e da a volta`() {
        val fontes = listOf(fonte("dub"), fonte("dub"), fonte("dub"), fonte("dub"))
        assertEquals(listOf(2, 3, 0, 1), ordemCicloFontes(fontes, 2))
        assertEquals(listOf(0, 1, 2, 3), ordemCicloFontes(fontes, 0))
        assertEquals(listOf(3, 0, 1, 2), ordemCicloFontes(fontes, 3))
    }

    @Test
    fun `esgota o audio sem cruzar para outro`() {
        val fontes = listOf(
            fonte("dub"), fonte("leg"), fonte("dub"),
            fonte("leg"), fonte("dub"),
        )
        assertEquals(listOf(2, 4, 0), ordemCicloFontes(fontes, 2))
        assertEquals(listOf(1, 3), ordemCicloFontes(fontes, 1))
        assertEquals(3, totalFontesMesmoAudio(fontes, 0))
        assertEquals(2, totalFontesMesmoAudio(fontes, 1))
        // Canal sem áudio declarado = Outras, ciclo entre elas.
        val canais = listOf(fonte(null), fonte("dub"), fonte(null))
        assertEquals(listOf(0, 2), ordemCicloFontes(canais, 0))
        assertEquals(listOf(2, 0), ordemCicloFontes(canais, 2))
    }

    @Test
    fun `todas falham uma vez so e o ciclo esgota`() {
        val fontes = listOf(fonte(null), fonte(null), fonte(null))
        val ordem = ordemCicloFontes(fontes, 1)
        val tentadas = mutableSetOf<Int>()
        val visitadas = mutableListOf<Int>()
        var atual: Int? = ordem.first()
        while (atual != null) {
            visitadas += atual
            tentadas += atual
            atual = proximoIndiceCiclo(ordem, tentadas)
        }
        assertEquals(listOf(1, 2, 0), visitadas)
        assertEquals(visitadas.size, visitadas.distinct().size)
        assertNull(proximoIndiceCiclo(ordem, tentadas))
    }

    @Test
    fun `para ao tocar sem tentar as restantes`() {
        val fontes = listOf(fonte("dub"), fonte("dub"), fonte("dub"), fonte("dub"))
        val ordem = ordemCicloFontes(fontes, 2)
        // Falha, falha, toca: visita 2, 3, 0 e para — 1 não é tentada.
        val resultados = mapOf(2 to false, 3 to false, 0 to true, 1 to true)
        val tentadas = mutableSetOf<Int>()
        val visitadas = mutableListOf<Int>()
        var atual: Int? = ordem.first()
        while (atual != null) {
            visitadas += atual
            tentadas += atual
            if (resultados[atual] == true) break
            atual = proximoIndiceCiclo(ordem, tentadas)
        }
        assertEquals(listOf(2, 3, 0), visitadas)
    }

    @Test
    fun `teto do ciclo corta com ordem certa`() {
        val fontes = List(12) { fonte("dub") }
        assertEquals(TETO_CICLO_FONTES, ordemCicloFontes(fontes, 0).size)
        assertEquals(
            listOf(10, 11, 0, 1, 2, 3, 4, 5),
            ordemCicloFontes(fontes, 10),
        )
    }

    @Test
    fun `mensagem so diz nenhuma com todas do audio tentadas`() {
        // Falha isolada com outras existindo: só aquela fonte.
        assertEquals(
            "Fonte 3 · Bellatrix não tocou",
            mensagemNaoTocouCiclo(2, "Bellatrix", null, tentadas = 1, totalMesmoAudio = 3),
        )
        // Todas do áudio tentadas: nenhuma daquele áudio.
        assertEquals(
            "não tocou em nenhuma fonte",
            mensagemNaoTocouCiclo(2, "Bellatrix", null, tentadas = 3, totalMesmoAudio = 3),
        )
        assertEquals(
            "nenhuma fonte dublada tocou",
            mensagemNaoTocouCiclo(0, "Órion", "dub", tentadas = 4, totalMesmoAudio = 4),
        )
        assertEquals(
            "nenhuma fonte legendada tocou",
            mensagemNaoTocouCiclo(1, "Vega", "leg", tentadas = 2, totalMesmoAudio = 2),
        )
        // Teto cortou com fonte sobrando: diz quantas tentou.
        assertEquals(
            "nenhuma das 8 fontes tentadas tocou",
            mensagemNaoTocouCiclo(
                7, "Castor", "dub",
                tentadas = TETO_CICLO_FONTES, totalMesmoAudio = 12,
            ),
        )
        // Sem parêntese cortado na faixa em nenhum caso.
        for (texto in listOf(
            mensagemNaoTocouCiclo(2, "Bellatrix", null, 1, 3),
            mensagemNaoTocouCiclo(2, "Bellatrix", null, 3, 3),
            mensagemNaoTocouCiclo(0, "Órion", "dub", 4, 4),
        )) {
            assertFalse(texto.contains("("))
        }
    }
}
