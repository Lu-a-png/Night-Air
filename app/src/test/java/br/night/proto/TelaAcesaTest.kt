package br.night.proto

import br.night.proto.data.deveSegurarTelaAcesa
import br.night.proto.data.motivosTelaAcesa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelaAcesaTest {

    private fun motivos(
        tv: Boolean = false,
        player: Boolean = false,
        lista: Boolean = false,
        programacao: Boolean = false,
        fontes: Boolean = false,
        atualizacao: Boolean = false,
    ) = motivosTelaAcesa(tv, player, lista, programacao, fontes, atualizacao)

    @Test
    fun tvComAplicativoAbertoSegura() {
        assertTrue(deveSegurarTelaAcesa(true, motivos(tv = true)))
    }

    @Test
    fun playerSeguraEmQualquerAparelho() {
        assertTrue(deveSegurarTelaAcesa(true, motivos(player = true)))
    }

    @Test
    fun trabalhoLongoSegura() {
        assertTrue(deveSegurarTelaAcesa(true, motivos(lista = true)))
        assertTrue(deveSegurarTelaAcesa(true, motivos(programacao = true)))
        assertTrue(deveSegurarTelaAcesa(true, motivos(fontes = true)))
        assertTrue(deveSegurarTelaAcesa(true, motivos(atualizacao = true)))
    }

    @Test
    fun celularParadoNosMenusNaoSegura() {
        assertEquals(emptySet<String>(), motivos())
        assertFalse(deveSegurarTelaAcesa(true, motivos()))
    }

    @Test
    fun foraDePrimeiroPlanoSoltaMesmoComMotivo() {
        assertFalse(
            deveSegurarTelaAcesa(
                false,
                motivos(tv = true, player = true, lista = true),
            ),
        )
    }
}
