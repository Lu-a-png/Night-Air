package br.night.proto.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Conjunto único de ícones do protótipo: mesmo estilo de linha
 * (traço 2, pontas arredondadas, grade 24), sem emoji nem glifo de
 * fonte. O preenchido só marca estado (favorito ativo, play/pausa).
 * A cor vem do tint de quem usa — selecionado amarelo, resto cinza.
 */
object Icones {

    private fun linha(nome: String, bloco: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = nome,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = bloco,
            )
        }.build()

    private fun cheio(nome: String, bloco: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = nome,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
                pathBuilder = bloco,
            )
        }.build()

    val Inicio: ImageVector = linha("inicio") {
        moveTo(4f, 11f); lineTo(12f, 4f); lineTo(20f, 11f)
        moveTo(6f, 9.5f); lineTo(6f, 20f); lineTo(18f, 20f); lineTo(18f, 9.5f)
        moveTo(10f, 20f); lineTo(10f, 14f); lineTo(14f, 14f); lineTo(14f, 20f)
    }

    val Guia: ImageVector = linha("guia") {
        moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
        moveTo(4f, 9.5f); lineTo(20f, 9.5f)
        moveTo(9.5f, 9.5f); lineTo(9.5f, 19f)
        moveTo(15f, 9.5f); lineTo(15f, 19f)
    }

    val Coracao: ImageVector = linha("coracao") {
        moveTo(12f, 20f)
        curveTo(6f, 16f, 3.5f, 12.8f, 3.5f, 9.3f)
        curveTo(3.5f, 6.4f, 5.7f, 4.5f, 8.2f, 4.5f)
        curveTo(9.8f, 4.5f, 11.2f, 5.3f, 12f, 6.5f)
        curveTo(12.8f, 5.3f, 14.2f, 4.5f, 15.8f, 4.5f)
        curveTo(18.3f, 4.5f, 20.5f, 6.4f, 20.5f, 9.3f)
        curveTo(20.5f, 12.8f, 18f, 16f, 12f, 20f)
        close()
    }

    val CoracaoCheio: ImageVector = cheio("coracao-cheio") {
        moveTo(12f, 20.5f)
        curveTo(5.5f, 16.2f, 3f, 12.7f, 3f, 9.2f)
        curveTo(3f, 6f, 5.4f, 4f, 8.1f, 4f)
        curveTo(9.8f, 4f, 11.3f, 4.9f, 12f, 6.2f)
        curveTo(12.7f, 4.9f, 14.2f, 4f, 15.9f, 4f)
        curveTo(18.6f, 4f, 21f, 6f, 21f, 9.2f)
        curveTo(21f, 12.7f, 18.5f, 16.2f, 12f, 20.5f)
        close()
    }

    val Listas: ImageVector = linha("listas") {
        moveTo(9f, 6f); lineTo(20f, 6f)
        moveTo(9f, 12f); lineTo(20f, 12f)
        moveTo(9f, 18f); lineTo(20f, 18f)
        moveTo(4f, 6f); lineTo(4.01f, 6f)
        moveTo(4f, 12f); lineTo(4.01f, 12f)
        moveTo(4f, 18f); lineTo(4.01f, 18f)
    }

    val Ajustes: ImageVector = linha("ajustes") {
        moveTo(4f, 7f); lineTo(13f, 7f)
        moveTo(17f, 7f); lineTo(20f, 7f)
        moveTo(4f, 12f); lineTo(7f, 12f)
        moveTo(11f, 12f); lineTo(20f, 12f)
        moveTo(4f, 17f); lineTo(15f, 17f)
        moveTo(19f, 17f); lineTo(20f, 17f)
        // círculos dos controles deslizantes
        moveTo(15f, 4.8f)
        arcTo(2.2f, 2.2f, 0f, false, true, 15f, 9.2f)
        arcTo(2.2f, 2.2f, 0f, false, true, 15f, 4.8f)
        moveTo(9f, 9.8f)
        arcTo(2.2f, 2.2f, 0f, false, true, 9f, 14.2f)
        arcTo(2.2f, 2.2f, 0f, false, true, 9f, 9.8f)
        moveTo(17f, 14.8f)
        arcTo(2.2f, 2.2f, 0f, false, true, 17f, 19.2f)
        arcTo(2.2f, 2.2f, 0f, false, true, 17f, 14.8f)
    }

    val Busca: ImageVector = linha("busca") {
        moveTo(11f, 4.5f)
        arcTo(6.5f, 6.5f, 0f, false, true, 11f, 17.5f)
        arcTo(6.5f, 6.5f, 0f, false, true, 11f, 4.5f)
        moveTo(16f, 16f); lineTo(20.5f, 20.5f)
    }

    val Voltar: ImageVector = linha("voltar") {
        moveTo(14.5f, 5f); lineTo(8f, 12f); lineTo(14.5f, 19f)
    }

    val AvancarUm: ImageVector = linha("avancar-um") {
        moveTo(9.5f, 5f); lineTo(16f, 12f); lineTo(9.5f, 19f)
    }

    val Fechar: ImageVector = linha("fechar") {
        moveTo(6f, 6f); lineTo(18f, 18f)
        moveTo(18f, 6f); lineTo(6f, 18f)
    }

    val Play: ImageVector = cheio("play") {
        moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close()
    }

    val Pausa: ImageVector = cheio("pausa") {
        moveTo(7f, 5f); lineTo(10.5f, 5f); lineTo(10.5f, 19f); lineTo(7f, 19f); close()
        moveTo(13.5f, 5f); lineTo(17f, 5f); lineTo(17f, 19f); lineTo(13.5f, 19f); close()
    }

    val Retroceder: ImageVector = linha("retroceder") {
        moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
        moveTo(19f, 6f); lineTo(13f, 12f); lineTo(19f, 18f)
    }

    val Avancar: ImageVector = linha("avancar") {
        moveTo(5f, 6f); lineTo(11f, 12f); lineTo(5f, 18f)
        moveTo(13f, 6f); lineTo(19f, 12f); lineTo(13f, 18f)
    }

    val TelaCheia: ImageVector = linha("tela-cheia") {
        moveTo(4f, 9f); lineTo(4f, 4f); lineTo(9f, 4f)
        moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f)
        moveTo(20f, 15f); lineTo(20f, 20f); lineTo(15f, 20f)
        moveTo(9f, 20f); lineTo(4f, 20f); lineTo(4f, 15f)
    }

    val SairTelaCheia: ImageVector = linha("sair-tela-cheia") {
        moveTo(9f, 4f); lineTo(9f, 9f); lineTo(4f, 9f)
        moveTo(20f, 9f); lineTo(15f, 9f); lineTo(15f, 4f)
        moveTo(15f, 20f); lineTo(15f, 15f); lineTo(20f, 15f)
        moveTo(4f, 15f); lineTo(9f, 15f); lineTo(9f, 20f)
    }

    /** Trocar fonte: duas setas em sentidos opostos. */
    val Fonte: ImageVector = linha("fonte") {
        moveTo(4f, 8f); lineTo(17f, 8f)
        moveTo(14f, 5f); lineTo(17.5f, 8f); lineTo(14f, 11f)
        moveTo(20f, 16f); lineTo(7f, 16f)
        moveTo(10f, 13f); lineTo(6.5f, 16f); lineTo(10f, 19f)
    }

    /** Áudio/legenda: balão com linhas de legenda. */
    val Legenda: ImageVector = linha("legenda") {
        moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 16f); lineTo(12f, 16f)
        lineTo(7f, 20f); lineTo(7f, 16f); lineTo(4f, 16f); close()
        moveTo(7f, 9f); lineTo(17f, 9f)
        moveTo(7f, 12.5f); lineTo(14f, 12.5f)
    }

    val Proporcao: ImageVector = linha("proporcao") {
        moveTo(3.5f, 7f); lineTo(20.5f, 7f); lineTo(20.5f, 17f); lineTo(3.5f, 17f); close()
        moveTo(3.5f, 10f); lineTo(20.5f, 10f)
    }

    val Detalhes: ImageVector = linha("detalhes") {
        moveTo(12f, 4f)
        arcTo(8f, 8f, 0f, false, true, 12f, 20f)
        arcTo(8f, 8f, 0f, false, true, 12f, 4f)
        moveTo(12f, 11f); lineTo(12f, 16f)
        moveTo(12f, 7.8f); lineTo(12.01f, 7.8f)
    }

    val Tv: ImageVector = linha("tv") {
        moveTo(3.5f, 7f); lineTo(20.5f, 7f); lineTo(20.5f, 17.5f); lineTo(3.5f, 17.5f); close()
        moveTo(9f, 20.5f); lineTo(15f, 20.5f)
        moveTo(12f, 17.5f); lineTo(12f, 20.5f)
    }

    val Filme: ImageVector = linha("filme") {
        moveTo(4.5f, 4f); lineTo(19.5f, 4f); lineTo(19.5f, 20f); lineTo(4.5f, 20f); close()
        moveTo(8.5f, 4f); lineTo(8.5f, 20f)
        moveTo(15.5f, 4f); lineTo(15.5f, 20f)
        moveTo(4.5f, 8.5f); lineTo(8.5f, 8.5f)
        moveTo(4.5f, 15.5f); lineTo(8.5f, 15.5f)
        moveTo(15.5f, 8.5f); lineTo(19.5f, 8.5f)
        moveTo(15.5f, 15.5f); lineTo(19.5f, 15.5f)
    }

    val Serie: ImageVector = linha("serie") {
        moveTo(12f, 4f); lineTo(20.5f, 8.5f); lineTo(12f, 13f); lineTo(3.5f, 8.5f); close()
        moveTo(3.5f, 13f); lineTo(12f, 17.5f); lineTo(20.5f, 13f)
        moveTo(3.5f, 17.5f); lineTo(12f, 22f); lineTo(20.5f, 17.5f)
    }

    val Editar: ImageVector = linha("editar") {
        moveTo(5f, 19f); lineTo(5.8f, 15.2f); lineTo(16.5f, 4.5f)
        lineTo(19.5f, 7.5f); lineTo(8.8f, 18.2f); close()
        moveTo(14.5f, 6.5f); lineTo(17.5f, 9.5f)
    }

    val Lixeira: ImageVector = linha("lixeira") {
        moveTo(4.5f, 6.5f); lineTo(19.5f, 6.5f)
        moveTo(9.5f, 6.5f); lineTo(9.5f, 4.5f); lineTo(14.5f, 4.5f); lineTo(14.5f, 6.5f)
        moveTo(6.5f, 6.5f); lineTo(7.2f, 19.5f); lineTo(16.8f, 19.5f); lineTo(17.5f, 6.5f)
        moveTo(10f, 10.5f); lineTo(10.3f, 16f)
        moveTo(14f, 10.5f); lineTo(13.7f, 16f)
    }

    // Seta circular de atualizar: arco quase fechado (cerca de 300 graus,
    // centro 12,12, raio 7,92) terminando na ponta de seta no canto
    // superior direito. Conferido renderizado: o desenho anterior tinha
    // raio menor que a distancia entre as pontas do arco, o sistema
    // reescalava e sobrava um gancho de um quarto de circulo.
    val Atualizar: ImageVector = linha("atualizar") {
        moveTo(21.68f, 4.96f); lineTo(21.68f, 10.24f); lineTo(16.4f, 10.24f)
        moveTo(19.47f, 14.64f)
        arcTo(7.92f, 7.92f, 0f, true, true, 17.61f, 6.4f)
        lineTo(21.68f, 10.24f)
    }

    val Importar: ImageVector = linha("importar") {
        moveTo(12f, 4f); lineTo(12f, 15f)
        moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
        moveTo(4.5f, 17f); lineTo(4.5f, 20f); lineTo(19.5f, 20f); lineTo(19.5f, 17f)
    }

    val Confirmar: ImageVector = linha("confirmar") {
        moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 6.5f)
    }

    val Relogio: ImageVector = linha("relogio") {
        moveTo(12f, 4f)
        arcTo(8f, 8f, 0f, false, true, 12f, 20f)
        arcTo(8f, 8f, 0f, false, true, 12f, 4f)
        moveTo(12f, 8f); lineTo(12f, 12.5f); lineTo(15.5f, 14f)
    }

    /** Castor: estrela dupla — duas estrelas ligadas. */
    val Castor: ImageVector = linha("castor") {
        moveTo(8f, 5f); lineTo(9.2f, 8.8f); lineTo(13f, 10f)
        lineTo(9.2f, 11.2f); lineTo(8f, 15f); lineTo(6.8f, 11.2f)
        lineTo(3f, 10f); lineTo(6.8f, 8.8f); close()
        moveTo(17f, 11f); lineTo(17.9f, 13.9f); lineTo(20.8f, 14.8f)
        lineTo(17.9f, 15.7f); lineTo(17f, 18.6f); lineTo(16.1f, 15.7f)
        lineTo(13.2f, 14.8f); lineTo(16.1f, 13.9f); close()
        moveTo(10.5f, 12.5f); lineTo(14.5f, 14f)
    }

    /** Pólux: estrela única com anel, par do Castor. */
    val Polux: ImageVector = linha("polux") {
        moveTo(12f, 4f); lineTo(13.6f, 9.2f); lineTo(19f, 10.6f)
        lineTo(14.8f, 14f); lineTo(16f, 19.4f); lineTo(12f, 16.4f)
        lineTo(8f, 19.4f); lineTo(9.2f, 14f); lineTo(5f, 10.6f)
        lineTo(10.4f, 9.2f); close()
        moveTo(4f, 20.5f); lineTo(20f, 20.5f)
    }

    /** Acrux: Cruz do Sul — eixo vertical, braço curto e a quinta fora. */
    val Acrux: ImageVector = linha("acrux") {
        moveTo(12f, 4f); lineTo(12f, 17f)
        moveTo(4.5f, 9.5f); lineTo(19.5f, 9.5f)
        moveTo(12f, 2.2f); lineTo(12.01f, 2.2f)
        moveTo(4.5f, 9.5f); lineTo(4.51f, 9.5f)
        moveTo(19.5f, 9.5f); lineTo(19.51f, 9.5f)
        moveTo(16f, 14f); lineTo(16.01f, 14f)
        // estrela do pé da cruz, a mais brilhante
        moveTo(12f, 16.8f); lineTo(13f, 19.2f); lineTo(15.5f, 20.2f)
        lineTo(13f, 21.2f); lineTo(12f, 23.6f); lineTo(11f, 21.2f)
        lineTo(8.5f, 20.2f); lineTo(11f, 19.2f); close()
    }

    /** Aldebarã: olho do touro — olho aberto com a estrela no centro. */
    val Aldebara: ImageVector = linha("aldebara") {
        moveTo(2.5f, 12f)
        curveTo(6f, 6.5f, 9.5f, 4.5f, 12f, 4.5f)
        curveTo(14.5f, 4.5f, 18f, 6.5f, 21.5f, 12f)
        curveTo(18f, 17.5f, 14.5f, 19.5f, 12f, 19.5f)
        curveTo(9.5f, 19.5f, 6f, 17.5f, 2.5f, 12f)
        close()
        moveTo(12f, 8.5f)
        arcTo(3.5f, 3.5f, 0f, false, true, 12f, 15.5f)
        arcTo(3.5f, 3.5f, 0f, false, true, 12f, 8.5f)
        moveTo(12f, 11.8f); lineTo(12.01f, 11.8f)
    }

    /** Mimosa: flor em pompom — esfera pontilhada com cabinho e folha. */
    val Mimosa: ImageVector = linha("mimosa") {
        moveTo(12f, 4f)
        arcTo(5f, 5f, 0f, false, true, 12f, 14f)
        arcTo(5f, 5f, 0f, false, true, 12f, 4f)
        moveTo(12f, 4f); lineTo(12f, 2f)
        moveTo(8.5f, 5.2f); lineTo(7.2f, 3.6f)
        moveTo(15.5f, 5.2f); lineTo(16.8f, 3.6f)
        moveTo(7.2f, 9f); lineTo(5.2f, 8.4f)
        moveTo(16.8f, 9f); lineTo(18.8f, 8.4f)
        // grãozinhos do pompom, espalhados sem simetria de rosto
        moveTo(10f, 6.8f); lineTo(10.01f, 6.8f)
        moveTo(14.2f, 7.4f); lineTo(14.21f, 7.4f)
        moveTo(11.4f, 9.6f); lineTo(11.41f, 9.6f)
        moveTo(15f, 11f); lineTo(15.01f, 11f)
        moveTo(9.2f, 11.4f); lineTo(9.21f, 11.4f)
        moveTo(12f, 14f)
        curveTo(12f, 17f, 11f, 19.5f, 8.5f, 21.5f)
        moveTo(12f, 16.5f)
        curveTo(14.5f, 15.5f, 16.5f, 15.5f, 18.5f, 16.5f)
        curveTo(16.5f, 18.5f, 14.5f, 19f, 12.3f, 18.2f)
    }

    /** Hadar: estrela com anel inclinado tipo Saturno e companheira. */
    val Hadar: ImageVector = linha("hadar") {
        moveTo(12f, 5f); lineTo(13.3f, 9.7f); lineTo(17.5f, 11f)
        lineTo(13.3f, 12.3f); lineTo(12f, 17f); lineTo(10.7f, 12.3f)
        lineTo(6.5f, 11f); lineTo(10.7f, 9.7f); close()
        // anel inclinado: frente inteira, trás com vão atrás da estrela
        moveTo(21.5f, 8.9f); lineTo(20.8f, 11f); lineTo(19.5f, 12.2f)
        lineTo(17.7f, 13.4f); lineTo(15.5f, 14.5f); lineTo(13.1f, 15.4f)
        lineTo(10.6f, 16.1f); lineTo(8.2f, 16.5f); lineTo(6.1f, 16.6f)
        lineTo(4.3f, 16.4f); lineTo(2.5f, 15.1f)
        moveTo(2.5f, 15.1f); lineTo(3.1f, 13.1f); lineTo(4.2f, 12f)
        lineTo(5.8f, 10.9f); lineTo(7.7f, 9.8f)
        moveTo(14.2f, 7.7f); lineTo(16.4f, 7.4f); lineTo(18.3f, 7.4f)
        lineTo(19.9f, 7.7f); lineTo(21.5f, 8.9f)
        moveTo(21.5f, 8.9f); lineTo(21.51f, 8.9f)
    }

    /** Régulo: coroa do leão — três pontas com estrela no meio. */
    val Regulo: ImageVector = linha("regulo") {
        moveTo(4f, 19f); lineTo(3f, 8f); lineTo(8.5f, 12.5f)
        lineTo(12f, 5.5f); lineTo(15.5f, 12.5f); lineTo(21f, 8f)
        lineTo(20f, 19f); close()
        moveTo(4f, 15.5f); lineTo(20f, 15.5f)
        moveTo(3f, 5.8f); lineTo(3.01f, 5.8f)
        moveTo(12f, 3.2f); lineTo(12.01f, 3.2f)
        moveTo(21f, 5.8f); lineTo(21.01f, 5.8f)
    }

    /** Bellatrix: M aberto com a estrela sobre o vale (mesmo desenho
     *  do Night TV, convertido da grade 36 para a grade 24). */
    val Bellatrix: ImageVector = linha("bellatrix") {
        moveTo(6.7f, 18.7f); lineTo(6.7f, 8f); lineTo(12f, 13.3f)
        lineTo(17.3f, 8f); lineTo(17.3f, 18.7f)
        moveTo(12f, 5.3f); lineTo(12.01f, 5.3f)
    }

    /** Órion: cinturão diagonal de três estrelas, ombros e pés em pontos. */
    val Orion: ImageVector = linha("orion") {
        moveTo(5.5f, 5f); lineTo(5.51f, 5f)
        moveTo(18.5f, 5f); lineTo(18.51f, 5f)
        moveTo(5.5f, 19f); lineTo(5.51f, 19f)
        moveTo(18.5f, 19f); lineTo(18.51f, 19f)
        moveTo(8.5f, 8f); lineTo(9.3f, 10.2f); lineTo(11.5f, 11f)
        lineTo(9.3f, 11.8f); lineTo(8.5f, 14f); lineTo(7.7f, 11.8f)
        lineTo(5.5f, 11f); lineTo(7.7f, 10.2f); close()
        moveTo(12f, 10.5f); lineTo(12.7f, 12.3f); lineTo(14.5f, 13f)
        lineTo(12.7f, 13.7f); lineTo(12f, 15.5f); lineTo(11.3f, 13.7f)
        lineTo(9.5f, 13f); lineTo(11.3f, 12.3f); close()
        moveTo(15.5f, 13f); lineTo(16.3f, 15.2f); lineTo(18.5f, 16f)
        lineTo(16.3f, 16.8f); lineTo(15.5f, 19f); lineTo(14.7f, 16.8f)
        lineTo(12.5f, 16f); lineTo(14.7f, 15.2f); close()
    }

    /** Vega: estrela sobre o arco da lira. */
    val Vega: ImageVector = linha("vega") {
        moveTo(12f, 3.5f); lineTo(13.6f, 9.4f); lineTo(19.5f, 11f)
        lineTo(13.6f, 12.6f); lineTo(12f, 18.5f); lineTo(10.4f, 12.6f)
        lineTo(4.5f, 11f); lineTo(10.4f, 9.4f); close()
        moveTo(5f, 19.5f)
        curveTo(8.5f, 22.5f, 15.5f, 22.5f, 19f, 19.5f)
    }

    /** Sirius: a mais brilhante — estrela com raios em volta. */
    val Sirius: ImageVector = linha("sirius") {
        moveTo(12f, 6f); lineTo(13.4f, 10.6f); lineTo(18f, 12f)
        lineTo(13.4f, 13.4f); lineTo(12f, 18f); lineTo(10.6f, 13.4f)
        lineTo(6f, 12f); lineTo(10.6f, 10.6f); close()
        moveTo(12f, 2.5f); lineTo(12f, 4.5f)
        moveTo(12f, 19.5f); lineTo(12f, 21.5f)
        moveTo(2.5f, 12f); lineTo(4.5f, 12f)
        moveTo(19.5f, 12f); lineTo(21.5f, 12f)
        moveTo(5.2f, 5.2f); lineTo(6.6f, 6.6f)
        moveTo(18.8f, 5.2f); lineTo(17.4f, 6.6f)
        moveTo(5.2f, 18.8f); lineTo(6.6f, 17.4f)
        moveTo(18.8f, 18.8f); lineTo(17.4f, 17.4f)
    }

    /** Altair: asas de águia — dois arcos frente a frente. */
    val Altair: ImageVector = linha("altair") {
        moveTo(7f, 4.5f)
        curveTo(11.5f, 6f, 13f, 10f, 11.5f, 14f)
        curveTo(10.8f, 16f, 9.5f, 17.5f, 7.5f, 18.5f)
        moveTo(15f, 4.5f)
        curveTo(19f, 6.5f, 20f, 11f, 18.5f, 15f)
        curveTo(17.8f, 16.8f, 16.5f, 18.2f, 14.5f, 19f)
        moveTo(8.5f, 16.5f); lineTo(9.2f, 18.8f); lineTo(11.5f, 19.5f)
        lineTo(9.2f, 20.2f); lineTo(8.5f, 22.5f); lineTo(7.8f, 20.2f)
        lineTo(5.5f, 19.5f); lineTo(7.8f, 18.8f); close()
    }

    /** Lyra: lira de cordas — barra, armação em U e três cordas. */
    val Lyra: ImageVector = linha("lyra") {
        moveTo(5.5f, 4f); lineTo(18.5f, 4f)
        moveTo(5.5f, 4f); lineTo(5.5f, 13f)
        curveTo(5.5f, 17.5f, 8.5f, 20.5f, 12f, 20.5f)
        curveTo(15.5f, 20.5f, 18.5f, 17.5f, 18.5f, 13f)
        lineTo(18.5f, 4f)
        moveTo(8.8f, 4f); lineTo(8.8f, 17f)
        moveTo(12f, 4f); lineTo(12f, 18.5f)
        moveTo(15.2f, 4f); lineTo(15.2f, 17f)
    }

    /** Antares: cauda do escorpião subindo até a estrela. */
    val Antares: ImageVector = linha("antares") {
        moveTo(4.5f, 19.5f); lineTo(4.51f, 19.5f)
        moveTo(7.5f, 18.5f); lineTo(7.51f, 18.5f)
        moveTo(10.5f, 17f); lineTo(10.51f, 17f)
        moveTo(13f, 15f); lineTo(13.01f, 15f)
        moveTo(15f, 12.5f); lineTo(15.01f, 12.5f)
        moveTo(16.5f, 9.5f); lineTo(16.51f, 9.5f)
        moveTo(4.5f, 19.5f)
        curveTo(9f, 18.5f, 14f, 14.5f, 16.5f, 9.5f)
        moveTo(18f, 3f); lineTo(18.9f, 6.1f); lineTo(22f, 7f)
        lineTo(18.9f, 7.9f); lineTo(18f, 11f); lineTo(17.1f, 7.9f)
        lineTo(14f, 7f); lineTo(17.1f, 6.1f); close()
    }

    /** Polaris: estrela do norte sobre a ponta da bússola. */
    val Polaris: ImageVector = linha("polaris") {
        moveTo(12f, 3f); lineTo(13.8f, 9.2f); lineTo(20f, 11f)
        lineTo(13.8f, 12.8f); lineTo(12f, 19f); lineTo(10.2f, 12.8f)
        lineTo(4f, 11f); lineTo(10.2f, 9.2f); close()
        moveTo(9.5f, 19.5f); lineTo(14.5f, 19.5f); lineTo(12f, 23f); close()
    }

    /** Rigel: estrela sobre a base — o pé de Órion. */
    val Rigel: ImageVector = linha("rigel") {
        moveTo(12f, 3.5f); lineTo(13.8f, 9.7f); lineTo(20f, 11.5f)
        lineTo(13.8f, 13.3f); lineTo(12f, 19.5f); lineTo(10.2f, 13.3f)
        lineTo(4f, 11.5f); lineTo(10.2f, 9.7f); close()
        moveTo(4.5f, 23f); lineTo(4.5f, 20.5f); lineTo(19.5f, 20.5f)
        lineTo(19.5f, 23f)
    }

    /** Capela: chifres da cabrinha sobre a estrela. */
    val Capela: ImageVector = linha("capela") {
        moveTo(3.5f, 10f)
        curveTo(4f, 5.5f, 9.5f, 4.5f, 11f, 8f)
        moveTo(13f, 8f)
        curveTo(14.5f, 4.5f, 20f, 5.5f, 20.5f, 10f)
        moveTo(12f, 12.5f); lineTo(13.4f, 17.1f); lineTo(18f, 18.5f)
        lineTo(13.4f, 19.9f); lineTo(12f, 23f); lineTo(10.6f, 19.9f)
        lineTo(6f, 18.5f); lineTo(10.6f, 17.1f); close()
    }

    /** Deneb: cruz do norte, estrela na ponta de cima. */
    val Deneb: ImageVector = linha("deneb") {
        moveTo(12f, 6f); lineTo(12f, 21.5f)
        moveTo(5f, 11.5f); lineTo(19f, 11.5f)
        moveTo(12f, 2f); lineTo(12.8f, 4.7f); lineTo(15.5f, 5.5f)
        lineTo(12.8f, 6.3f); lineTo(12f, 9f); lineTo(11.2f, 6.3f)
        lineTo(8.5f, 5.5f); lineTo(11.2f, 4.7f); close()
    }

    /** Spica: espiga — talo central com grãos dos dois lados. */
    val Spica: ImageVector = linha("spica") {
        moveTo(12f, 3f); lineTo(12f, 21.5f)
        moveTo(9.5f, 5f)
        curveTo(7f, 5.5f, 7f, 8.5f, 9.5f, 9f)
        moveTo(9.5f, 10f)
        curveTo(7f, 10.5f, 7f, 13.5f, 9.5f, 14f)
        moveTo(9.5f, 15f)
        curveTo(7f, 15.5f, 7f, 18.5f, 9.5f, 19f)
        moveTo(14.5f, 5f)
        curveTo(17f, 5.5f, 17f, 8.5f, 14.5f, 9f)
        moveTo(14.5f, 10f)
        curveTo(17f, 10.5f, 17f, 13.5f, 14.5f, 14f)
        moveTo(14.5f, 15f)
        curveTo(17f, 15.5f, 17f, 18.5f, 14.5f, 19f)
    }

    /** Fênix: asas das chamas — arcos em cima, estrela, brasas embaixo. */
    val Fenix: ImageVector = linha("fenix") {
        moveTo(3.5f, 10f)
        curveTo(5f, 5f, 10f, 4.5f, 12f, 8f)
        curveTo(14f, 4.5f, 19f, 5f, 20.5f, 10f)
        moveTo(12f, 10.5f); lineTo(13f, 13.5f); lineTo(16f, 14.5f)
        lineTo(13f, 15.5f); lineTo(12f, 18.5f); lineTo(11f, 15.5f)
        lineTo(8f, 14.5f); lineTo(11f, 13.5f); close()
        moveTo(4f, 21.5f)
        curveTo(4.5f, 19f, 8f, 19f, 8.5f, 21.5f)
        moveTo(9.8f, 21.5f)
        curveTo(10.3f, 19f, 13.7f, 19f, 14.2f, 21.5f)
        moveTo(15.5f, 21.5f)
        curveTo(16f, 19f, 19.5f, 19f, 20f, 21.5f)
    }

    /** Canopus: estrela brilhante sobre a quilha do navio. */
    val Canopus: ImageVector = linha("canopus") {
        moveTo(12f, 2.5f); lineTo(13.2f, 6.8f); lineTo(17.5f, 8f)
        lineTo(13.2f, 9.2f); lineTo(12f, 13.5f); lineTo(10.8f, 9.2f)
        lineTo(6.5f, 8f); lineTo(10.8f, 6.8f); close()
        moveTo(12f, 13.5f); lineTo(12f, 17.5f)
        moveTo(3.5f, 15.5f)
        curveTo(5f, 19.5f, 8.5f, 21.5f, 12f, 21.5f)
        curveTo(15.5f, 21.5f, 19f, 19.5f, 20.5f, 15.5f)
        moveTo(3.5f, 15.5f); lineTo(20.5f, 15.5f)
    }

    /** Direto: play com traço — direto ao ponto. */
    val Direto: ImageVector = linha("direto") {
        moveTo(2.5f, 12f); lineTo(6.5f, 12f)
        moveTo(9f, 5f); lineTo(20.5f, 12f); lineTo(9f, 19f); close()
    }

    /** Toda origem tem ícone próprio: as 21 receitas + Direto.
     *  Fonte nova entra com ícone desenhado na mesma compilação. */
    fun doAstro(astro: String): ImageVector? = when (astro) {
        "Órion" -> Orion
        "Vega" -> Vega
        "Sirius" -> Sirius
        "Altair" -> Altair
        "Lyra" -> Lyra
        "Antares" -> Antares
        "Polaris" -> Polaris
        "Rigel" -> Rigel
        "Capela" -> Capela
        "Deneb" -> Deneb
        "Spica" -> Spica
        "Fênix" -> Fenix
        "Castor" -> Castor
        "Pólux" -> Polux
        "Acrux" -> Acrux
        "Aldebarã" -> Aldebara
        "Mimosa" -> Mimosa
        "Hadar" -> Hadar
        "Régulo" -> Regulo
        "Bellatrix" -> Bellatrix
        "Canopus" -> Canopus
        "Direto" -> Direto
        else -> null
    }

    /** Armazenamento: banco de dados (cilindro com duas divisões). */
    val Armazenamento: ImageVector = linha("armazenamento") {
        moveTo(5f, 5.5f)
        arcTo(7f, 2.8f, 0f, false, true, 19f, 5.5f)
        arcTo(7f, 2.8f, 0f, false, true, 5f, 5.5f)
        moveTo(5f, 5.5f); lineTo(5f, 18.5f)
        arcTo(7f, 2.8f, 0f, false, false, 19f, 18.5f)
        lineTo(19f, 5.5f)
        moveTo(5f, 12f)
        arcTo(7f, 2.8f, 0f, false, false, 19f, 12f)
    }

    /** Seta de voltar das subpáginas (← da imagem dos Ajustes). */
    val VoltarSeta: ImageVector = linha("voltar-seta") {
        moveTo(20f, 12f); lineTo(5f, 12f)
        moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
    }

    val Adicionar: ImageVector = linha("adicionar") {
        moveTo(12f, 5f); lineTo(12f, 19f)
        moveTo(5f, 12f); lineTo(19f, 12f)
    }

    val JanelaFlutuante: ImageVector = linha("janela-flutuante") {
        moveTo(3.5f, 5.5f); lineTo(20.5f, 5.5f); lineTo(20.5f, 18.5f); lineTo(3.5f, 18.5f); close()
        moveTo(11f, 12f); lineTo(18f, 12f); lineTo(18f, 16.5f); lineTo(11f, 16.5f); close()
    }

    /** Opções ⋮ do cartão de lista: três pontos verticais. */
    val Opcoes: ImageVector = cheio("opcoes") {
        moveTo(10.6f, 4.6f); lineTo(13.4f, 4.6f); lineTo(13.4f, 7.4f); lineTo(10.6f, 7.4f); close()
        moveTo(10.6f, 10.6f); lineTo(13.4f, 10.6f); lineTo(13.4f, 13.4f); lineTo(10.6f, 13.4f); close()
        moveTo(10.6f, 16.6f); lineTo(13.4f, 16.6f); lineTo(13.4f, 19.4f); lineTo(10.6f, 19.4f); close()
    }

    /** Colar da área de transferência: prancheta. */
    val Colar: ImageVector = linha("colar") {
        moveTo(7f, 5f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(17f, 5f)
        moveTo(9.5f, 3.5f); lineTo(14.5f, 3.5f); lineTo(14.5f, 7f); lineTo(9.5f, 7f); close()
    }

    /** Ver conteúdo: olho. */
    val Olho: ImageVector = linha("olho") {
        moveTo(3f, 12f)
        arcTo(9f, 6f, 0f, false, true, 21f, 12f)
        arcTo(9f, 6f, 0f, false, true, 3f, 12f)
        moveTo(12f, 9.2f)
        arcTo(2.8f, 2.8f, 0f, false, true, 12f, 14.8f)
        arcTo(2.8f, 2.8f, 0f, false, true, 12f, 9.2f)
    }
}
