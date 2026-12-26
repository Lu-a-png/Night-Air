package br.night.proto

import br.night.proto.data.formatarNumero
import br.night.proto.data.fraseProgressoImportacao
import br.night.proto.data.indiceAbaAudioPadrao
import br.night.proto.data.indicesAbasVisiveis
import br.night.proto.data.alvoBuscaMs
import br.night.proto.data.alturaVideoEmPeDp
import br.night.proto.data.linhasSegmentado
import br.night.proto.data.reservaLateralDp
import br.night.proto.data.alturaMaxFolhaDp
import br.night.proto.data.larguraNomeCanalCompactoDp
import br.night.proto.data.fracaoProgresso
import br.night.proto.data.playerDeitado
import br.night.proto.data.tamanhoVideoDp
import br.night.proto.data.tetoAlturaVideo
import br.night.proto.data.Canal
import br.night.proto.data.barrasSistemaVisiveis
import br.night.proto.data.categoriasDeCanais
import br.night.proto.data.filtrarCanaisPainel
import br.night.proto.data.AcaoVoltar
import br.night.proto.data.acaoVoltar
import br.night.proto.data.AcaoVoltarPlayer
import br.night.proto.data.acaoVoltarPlayer
import br.night.proto.data.controlesPodemSumirSozinhos
import br.night.proto.data.transportePodeSumirSozinho
import br.night.proto.data.rotuloCategoria
import org.junit.Assert.assertEquals
import org.junit.Test

class UiLogicaTest {

    @Test
    fun chipDeCategoriaMostraNomeEContagem() {
        assertEquals("Todos · 1.792", rotuloCategoria("Todos", 1792))
        assertEquals("Canais 24h · 71", rotuloCategoria("Canais 24h", 71))
        assertEquals("Animação · 1.336", rotuloCategoria("Animação", 1336))
        assertEquals("Temporada 2", rotuloCategoria("Temporada 2", null))
        // Nome em branco nunca vira chip só de número.
        assertEquals("Sem categoria · 5", rotuloCategoria("  ", 5))
    }

    @Test
    fun escritaContagensEProgresso() {
        assertEquals("1.783", formatarNumero(1783))
        assertEquals("39.330", formatarNumero(39330))
        assertEquals(
            "Importando séries: parte 17 de 27…",
            fraseProgressoImportacao("séries", 17, 27),
        )
    }

    @Test
    fun audioPadraoEscolheAbaQueExiste() {
        assertEquals(1, indiceAbaAudioPadrao(listOf("dub", "leg"), "Legendado"))
        assertEquals(0, indiceAbaAudioPadrao(listOf("leg"), "Dublado"))
        assertEquals(2, indiceAbaAudioPadrao(listOf("dub", "leg", "outras"), "Outras"))
    }

    @Test
    fun qualidadeMaximaViraTeto() {
        assertEquals(1080, tetoAlturaVideo("Automática"))
        assertEquals(720, tetoAlturaVideo("720p"))
        assertEquals(480, tetoAlturaVideo("480p"))
    }

    @Test
    fun playerDeitadoVideoOcupaTelaToda() {
        // Paisagem: vídeo é a tela inteira, controles sobrepostos.
        assertEquals(true, playerDeitado(800f, 360f, telaCheia = false, emPip = false))
        assertEquals(800f to 360f, tamanhoVideoDp(800f, 360f, false, false))
        // Tela cheia e janela flutuante também ocupam tudo,
        // mesmo se a medida ainda estiver em pé na rotação.
        assertEquals(360f to 800f, tamanhoVideoDp(360f, 800f, true, false))
        assertEquals(320f to 180f, tamanhoVideoDp(320f, 180f, false, true))
    }

    @Test
    fun playerEmPeVideo16x9NoTopoSemEspremer() {
        assertEquals(false, playerDeitado(360f, 800f, telaCheia = false, emPip = false))
        // 360 de largura em 16:9 = 202,5 de altura.
        assertEquals(202.5f, alturaVideoEmPeDp(360f, 800f), 0.01f)
        assertEquals(360f to 202.5f, tamanhoVideoDp(360f, 800f, false, false))
        // Tela baixa: teto de 45% da altura, sobra lugar pros controles.
        assertEquals(180f, alturaVideoEmPeDp(360f, 400f), 0.01f)
    }

    @Test
    fun lateralReservaEspacoProConteudoNaoPassarPorBaixo() {
        // Coluna visível: conteúdo de baixo encolhe 74 dp.
        assertEquals(74f, reservaLateralDp("Lateral", true, false), 0.01f)
        // Sem coluna (outro estilo, controles escondidos, PiP): zero.
        assertEquals(0f, reservaLateralDp("Imersivo", true, false), 0.01f)
        assertEquals(0f, reservaLateralDp("Lateral", false, false), 0.01f)
        assertEquals(0f, reservaLateralDp("Lateral", true, true), 0.01f)
    }

    @Test
    fun folhaAbracaConteudoSemVaoMorto() {
        // Celular dele em pé (~873 dp): teto 85% — folha não
        // ocupa a tela toda; deitado (~393) e projetor (~360):
        // teto 92% e o conteúdo rola dentro.
        assertEquals(873f * 0.85f, alturaMaxFolhaDp(false, 873f), 0.01f)
        assertEquals(393f * 0.92f, alturaMaxFolhaDp(true, 393f), 0.01f)
        assertEquals(360f * 0.92f, alturaMaxFolhaDp(true, 360f), 0.01f)
    }

    @Test
    fun nomeCanalCompactoCabeNoCelularDele() {
        // Redmi Note 11E Pro em pé: ~393 dp de largura. Com a
        // coluna Lateral reservada, sobram ~140 dp pro nome —
        // em 2 linhas de 15 sp cabe "24H Dois Homens e Meio".
        assertEquals(
            140f,
            larguraNomeCanalCompactoDp(393f, reservaLateralDp("Lateral", true, false)),
            0.01f,
        )
        // Sem coluna, sobra ainda mais.
        assertEquals(214f, larguraNomeCanalCompactoDp(393f, 0f), 0.01f)
    }

    @Test
    fun segmentadoDeQuatroOpcoesViraGrade2x2() {
        // Estilos do player: rótulo inteiro, sem reticências.
        assertEquals(listOf(2, 2), linhasSegmentado(4))
        assertEquals(listOf(3), linhasSegmentado(3))
        assertEquals(listOf(2), linhasSegmentado(2))
    }

    @Test
    fun barraDeProgressoInicioMeioFimEArrastar() {
        val duracao = 4_553_000L // 1:15:53, o filme do print dele
        // 0:08 é comecinho: ponto na esquerda, não na direita.
        assertEquals(0.00176f, fracaoProgresso(8_000, duracao, null), 0.0001f)
        assertEquals(0.5f, fracaoProgresso(duracao / 2, duracao, null), 0.001f)
        assertEquals(1f, fracaoProgresso(duracao, duracao, null), 0.001f)
        // Duração desconhecida ou posição herdada não jogam pro fim.
        assertEquals(0f, fracaoProgresso(8_000, 0, null), 0.001f)
        assertEquals(1f, fracaoProgresso(duracao * 2, duracao, null), 0.001f)
        // Arrastando manda na barra e o alvo da busca acompanha.
        assertEquals(0.25f, fracaoProgresso(8_000, duracao, 0.25f), 0.001f)
        assertEquals(duracao / 4, alvoBuscaMs(0.25f, duracao))
        assertEquals(duracao, alvoBuscaMs(1.5f, duracao))
        assertEquals(0L, alvoBuscaMs(-0.5f, duracao))
    }

    @Test
    fun guiaNasceEscondidaEAparceAoLigar() {
        // Padrão desligado: sem a aba Guia (índice 1).
        assertEquals(listOf(0, 2, 3, 4), indicesAbasVisiveis(mostrarGuia = false))
        // Ligar o ajuste traz a Guia de volta na hora.
        assertEquals(listOf(0, 1, 2, 3, 4), indicesAbasVisiveis(mostrarGuia = true))
    }

    @Test
    fun barrasDoSistemaSomemNoImersivoEvoltamComControles() {
        // Deitado sem controles: imersivo, barras escondidas.
        assertEquals(false, barrasSistemaVisiveis(true, false, false))
        // Tocou: controles e barras aparecem juntos.
        assertEquals(true, barrasSistemaVisiveis(true, true, false))
        // Em pé e na janela flutuante: barras normais sempre.
        assertEquals(true, barrasSistemaVisiveis(false, false, false))
        assertEquals(true, barrasSistemaVisiveis(true, false, true))
    }

    @Test
    fun atalhoDeCanaisTrocaDeCategoriaEBuscaEmTodos() {
        fun canal(nome: String, categoria: String) =
            Canal(nome, categoria, null, emptyList())
        val canais = listOf(
            canal("24H Chaves", "Canais 24h"),
            canal("Globo SP", "Globo"),
            canal("SBT", "SBT"),
            canal("24H Pica-Pau", "Canais 24h"),
        )
        assertEquals(
            listOf("Canais 24h" to 2, "Globo" to 1, "SBT" to 1),
            categoriasDeCanais(canais),
        )
        // Categoria escolhida filtra só ela; Todas (null) traz tudo.
        assertEquals(
            listOf("Globo SP"),
            filtrarCanaisPainel(canais, "Globo", "").map { it.nome },
        )
        assertEquals(4, filtrarCanaisPainel(canais, null, "").size)
        // Busca vale na lista inteira, sem acento/caixa.
        assertEquals(
            listOf("24H Chaves", "24H Pica-Pau"),
            filtrarCanaisPainel(canais, "Globo", "24h").map { it.nome },
        )
        assertEquals(
            listOf("Globo SP"),
            filtrarCanaisPainel(canais, null, "globo").map { it.nome },
        )
        assertEquals(0, filtrarCanaisPainel(canais, null, "xyz").size)
    }

    @Test
    fun voltarNoPlayerFechaPainelDepoisControlesDepoisSai() {
        // Painel aberto: voltar fecha o painel, não sai do player.
        assertEquals(
            AcaoVoltarPlayer.FECHAR_PAINEL,
            acaoVoltarPlayer(painelAberto = true, controlesVisiveis = true),
        )
        assertEquals(
            AcaoVoltarPlayer.FECHAR_PAINEL,
            acaoVoltarPlayer(painelAberto = true, controlesVisiveis = false),
        )
        // Sem painel, com controles: voltar esconde os controles.
        assertEquals(
            AcaoVoltarPlayer.ESCONDER_CONTROLES,
            acaoVoltarPlayer(painelAberto = false, controlesVisiveis = true),
        )
        // Vídeo limpo: voltar sai do player.
        assertEquals(
            AcaoVoltarPlayer.SAIR,
            acaoVoltarPlayer(painelAberto = false, controlesVisiveis = false),
        )
        // Teclado aberto fecha antes de tudo, mesmo com painel.
        assertEquals(
            AcaoVoltarPlayer.FECHAR_TECLADO,
            acaoVoltarPlayer(
                painelAberto = true, controlesVisiveis = true,
                tecladoAberto = true,
            ),
        )
        // Em pé voltar sai direto, sem esconder controle antes.
        assertEquals(
            AcaoVoltarPlayer.SAIR,
            acaoVoltarPlayer(
                painelAberto = false, controlesVisiveis = true,
                deitado = false,
            ),
        )
    }

    @Test
    fun transporteSomeSozinhoTocandoSemPainel() {
        assertEquals(true, transportePodeSumirSozinho(true, false, false))
        assertEquals(false, transportePodeSumirSozinho(true, true, false))
        assertEquals(false, transportePodeSumirSozinho(true, false, true))
        assertEquals(false, transportePodeSumirSozinho(false, false, false))
    }

    @Test
    fun voltarFechaTecladoAntesDePainelETela() {
        // Teclado aberto: voltar fecha só o teclado, mesmo com
        // painel aberto por baixo (busca, listas, ajustes).
        assertEquals(AcaoVoltar.FECHAR_TECLADO, acaoVoltar(true, true))
        assertEquals(AcaoVoltar.FECHAR_TECLADO, acaoVoltar(true, false))
        // Sem teclado: painel fecha, depois a tela volta normal.
        assertEquals(AcaoVoltar.FECHAR_PAINEL, acaoVoltar(false, true))
        assertEquals(AcaoVoltar.VOLTAR_TELA, acaoVoltar(false, false))
        // Player: teclado do atalho de canais é a primeira camada.
        assertEquals(
            AcaoVoltarPlayer.FECHAR_TECLADO,
            acaoVoltarPlayer(
                painelAberto = true, controlesVisiveis = true,
                tecladoAberto = true,
            ),
        )
        assertEquals(
            AcaoVoltarPlayer.FECHAR_PAINEL,
            acaoVoltarPlayer(
                painelAberto = true, controlesVisiveis = true,
                tecladoAberto = false,
            ),
        )
    }

    @Test
    fun controlesSoSomemSozinhosSemFocoPainelOuPausa() {
        // Tocando, sem painel e sem foco nos controles: some em 4 s.
        assertEquals(
            true,
            controlesPodemSumirSozinhos(
                controlesVisiveis = true, pausado = false,
                painelAberto = false, focoNosControles = false, deitado = true,
            ),
        )
        // Em pé nunca some sozinho: a parte de baixo é a tela e
        // sumir no meio travava a rolagem (v0.2.19).
        assertEquals(
            false,
            controlesPodemSumirSozinhos(
                controlesVisiveis = true, pausado = false,
                painelAberto = false, focoNosControles = false,
                deitado = false,
            ),
        )
        // Foco do controle dentro dos controles: fica visível.
        assertEquals(
            false,
            controlesPodemSumirSozinhos(
                controlesVisiveis = true, pausado = false,
                painelAberto = false, focoNosControles = true, deitado = true,
            ),
        )
        // Painel aberto ou pausado: fica visível.
        assertEquals(
            false,
            controlesPodemSumirSozinhos(
                controlesVisiveis = true, pausado = false,
                painelAberto = true, focoNosControles = false,
                deitado = true,
            ),
        )
        assertEquals(
            false,
            controlesPodemSumirSozinhos(
                controlesVisiveis = true, pausado = true,
                painelAberto = false, focoNosControles = false,
                deitado = true,
            ),
        )
        // Já escondidos: nada a esconder.
        assertEquals(
            false,
            controlesPodemSumirSozinhos(
                controlesVisiveis = false, pausado = false,
                painelAberto = false, focoNosControles = false,
                deitado = true,
            ),
        )
    }
}
