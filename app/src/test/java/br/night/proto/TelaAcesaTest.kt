package br.night.proto

import br.night.proto.data.deveSegurarTelaAcesa
import br.night.proto.data.motivosTelaAcesa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelaAcesaTest {

    private fun motivos(
        aplicativo: Boolean = false,
        player: Boolean = false,
        lista: Boolean = false,
        programacao: Boolean = false,
        fontes: Boolean = false,
        atualizacao: Boolean = false,
    ) = motivosTelaAcesa(aplicativo, player, lista, programacao, fontes, atualizacao)

    @Test
    fun aplicativoAbertoSeguraEmQualquerAparelho() {
        // v0.2.30: sem depender de detecção de TV (Aiwa 32").
        assertTrue(
            deveSegurarTelaAcesa(true, motivos(aplicativo = true)),
        )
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
    fun ajusteDesligadoParadoNosMenusNaoSegura() {
        assertEquals(emptySet<String>(), motivos())
        assertFalse(deveSegurarTelaAcesa(true, motivos()))
    }

    @Test
    fun sincronizacaoSeguraFilmesESeriesSemSoltarNaTroca() {
        // Motivo "lista" vive do início ao fim da atualização:
        // etapa de filmes, troca para séries e gravação não
        // soltam a tela no meio (Aiwa entrou em proteção aqui).
        for (etapa in listOf("filmes", "troca", "series", "gravar")) {
            assertTrue(
                etapa,
                deveSegurarTelaAcesa(true, motivos(lista = true)),
            )
        }
        // Mesmo com o ajuste do aplicativo desligado.
        assertTrue(
            deveSegurarTelaAcesa(
                true, motivos(aplicativo = false, lista = true),
            ),
        )
    }

    @Test
    fun foraDePrimeiroPlanoSoltaMesmoComMotivo() {
        assertFalse(
            deveSegurarTelaAcesa(
                false,
                motivos(aplicativo = true, player = true, lista = true),
            ),
        )
    }
}
