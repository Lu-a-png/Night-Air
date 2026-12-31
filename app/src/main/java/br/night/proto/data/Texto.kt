package br.night.proto.data

import java.text.Normalizer
import java.util.Locale

/** Minúsculas sem acento, para busca/ordenação/identidade. */
fun normalizarTexto(texto: String): String =
    Normalizer.normalize(texto.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .trim()

/**
 * Nome de lista: o que a pessoa digitou (aparado, no máximo 60 caracteres);
 * vazio cai na sugestão pelo tipo detectado. Nunca o link como nome.
 */
fun nomeDeLista(digitado: String?, tipo: String): String {
    val limpo = digitado?.trim()?.take(60)?.trim().orEmpty()
    if (limpo.isNotEmpty()) return limpo
    return when (tipo) {
        "canais" -> "Canais"
        "vod" -> "Filmes e séries"
        else -> "Minha lista"
    }
}

/** Identidade estável de item p/ favorito/recente: sobrevive a reimportação. */
fun chaveItem(tipo: String, titulo: String, ano: Int? = null, categoria: String? = null): String =
    listOf(tipo, normalizarTexto(titulo), ano?.toString().orEmpty(), normalizarTexto(categoria.orEmpty()))
        .joinToString("|")

/**
 * Rótulo do chip de categoria: nome + contagem ("Canais 24h · 71").
 * Nome em branco nunca vira chip só de número.
 */
fun rotuloCategoria(nome: String, contagem: Int?): String {
    val limpo = nome.trim().ifBlank { "Sem categoria" }
    return if (contagem != null) "$limpo · ${formatarNumero(contagem)}" else limpo
}

/**
 * Índices das abas da barra inferior/trilho (0 Início, 1 Guia,
 * 2 Favoritos, 3 Listas, 4 Ajustes). A Guia só aparece com o ajuste
 * ligado; o padrão do ajuste é DESLIGADO (pedido do usuário).
 */
fun indicesAbasVisiveis(mostrarGuia: Boolean): List<Int> =
    if (mostrarGuia) listOf(0, 1, 2, 3, 4) else listOf(0, 2, 3, 4)

/** Número com separador de milhar pt-BR: 1783 -> "1.783". */
fun formatarNumero(valor: Int): String =
    String.format(Locale("pt", "BR"), "%,d", valor)

/** Frase clara do progresso de importação (nada de "arquivo 17 de 27" solto). */
fun fraseProgressoImportacao(oQue: String, parte: Int, total: Int): String =
    "Importando $oQue: parte $parte de $total…"

/**
 * Índice da aba de áudio que abre primeiro, conforme o ajuste.
 * [abas] traz os códigos presentes ("dub"/"leg"/"outras"); se o áudio
 * preferido não existir neste título, abre na primeira aba que houver.
 */
fun indiceAbaAudioPadrao(abas: List<String>, audioPadrao: String): Int {
    val codigo = when (audioPadrao) {
        "Legendado" -> "leg"
        "Outras" -> "outras"
        else -> "dub"
    }
    val indice = abas.indexOf(codigo)
    return if (indice >= 0) indice else 0
}

/** Teto de altura do vídeo pelo ajuste de qualidade (Automática = 1080p). */
fun tetoAlturaVideo(qualidadeMaxima: String): Int = when (qualidadeMaxima) {
    "720p" -> 720
    "480p" -> 480
    else -> 1080
}

/**
 * Layout do player: deitado (paisagem, tela cheia ou janela
 * flutuante) o vídeo ocupa a tela toda e os controles ficam
 * sobrepostos; em pé o vídeo fica no topo em 16:9 e informações/
 * controles vão abaixo, sem espremer o vídeo.
 */
fun playerDeitado(
    larguraDp: Float,
    alturaDp: Float,
    telaCheia: Boolean,
    emPip: Boolean,
): Boolean = emPip || telaCheia || larguraDp > alturaDp

/**
 * Altura do vídeo em pé: 16:9 pela largura, com teto de 45% da
 * altura da tela para sobrar lugar para informações e controles
 * mesmo em tela baixa.
 */
fun alturaVideoEmPeDp(larguraDp: Float, alturaDp: Float): Float =
    minOf(larguraDp * 9f / 16f, alturaDp * 0.45f).coerceAtLeast(0f)

/**
 * Largura reservada à coluna de ferramentas do estilo Lateral
 * (v0.2.22): a coluna flutuava POR CIMA dos cartões de baixo,
 * cortando "Trocar fonte" e o cartão do canal seguinte (print).
 * Com a reserva, o conteúdo de baixo encolhe e nada passa por
 * baixo da coluna. Sem coluna visível, reserva zero.
 */
fun reservaLateralDp(
    estiloPlayer: String,
    controlesVisiveis: Boolean,
    emPip: Boolean,
): Float = if (estiloPlayer == "Lateral" && controlesVisiveis && !emPip) {
    // Coluna de 56 dp + respiro interno 8 + margem da borda 8
    // + folga 2 (v0.2.23: coluna mais estreita devolve largura
    // aos cartões — nome de canal truncava demais no celular).
    74f
} else {
    0f
}

/**
 * Teto de altura da folha de fontes/áudio/info (v0.2.23): folha
 * inferior que abraça o conteúdo, nunca a tela toda com um vão
 * morto embaixo (print: gaveta ocupava a altura inteira e o
 * conteúdo acabava no meio). Em pé sobra o vídeo aparecendo;
 * deitado (altura curta: celular ~393 dp, projetor ~360 dp) o
 * teto é maior e o conteúdo rola dentro da folha.
 */
fun alturaMaxFolhaDp(deitado: Boolean, alturaTelaDp: Float): Float =
    alturaTelaDp * if (deitado) 0.92f else 0.85f

/**
 * Largura útil do nome no cartão compacto de canal (v0.2.23),
 * nas medidas do celular dele (Redmi Note 11E Pro, 1080x2400,
 * ~393 dp de largura em pé): tela menos margens, reserva da
 * coluna Lateral, respiro do cartão, logo compacta e o rótulo
 * da fonte. Serve de conta de conferência: com nome em até
 * 2 linhas, "24H Dois Homens e Meio" cabe sem reticências.
 */
fun larguraNomeCanalCompactoDp(
    larguraTelaDp: Float,
    reservaLateral: Float,
): Float = larguraTelaDp - 32f - reservaLateral - 20f - 44f - 8f - 8f - 67f

/**
 * Linhas do segmentado de Ajustes (v0.2.22): até 3 opções cabem
 * numa linha; 4 ou mais viram grade 2x2 — os estilos do player
 * ("A · Imersivo"…) truncavam com reticências numa linha só.
 */
fun linhasSegmentado(totalOpcoes: Int): List<Int> = when {
    totalOpcoes <= 3 -> listOf(totalOpcoes)
    totalOpcoes == 4 -> listOf(2, 2)
    else -> listOf(3, totalOpcoes - 3)
}

/** Tamanho da área do vídeo (largura x altura, em dp) por modo. */
fun tamanhoVideoDp(
    larguraDp: Float,
    alturaDp: Float,
    telaCheia: Boolean,
    emPip: Boolean,
): Pair<Float, Float> =
    if (playerDeitado(larguraDp, alturaDp, telaCheia, emPip)) {
        larguraDp to alturaDp
    } else {
        larguraDp to alturaVideoEmPeDp(larguraDp, alturaDp)
    }

/**
 * Fração da barra de progresso (0 = início, 1 = fim). Arrastando
 * manda na barra; sem arrastar, vale posição/duração. Sempre
 * dentro de 0..1, mesmo com duração desconhecida ou posição
 * herdada de outro título.
 */
fun fracaoProgresso(posicaoMs: Long, duracaoMs: Long, arrastando: Float?): Float {
    if (arrastando != null) return arrastando.coerceIn(0f, 1f)
    if (duracaoMs <= 0) return 0f
    return (posicaoMs.toFloat() / duracaoMs.toFloat()).coerceIn(0f, 1f)
}

/** Alvo da busca ao soltar a barra: fração arrastada x duração. */
fun alvoBuscaMs(fracao: Float, duracaoMs: Long): Long =
    (fracao.coerceIn(0f, 1f) * duracaoMs.coerceAtLeast(0)).toLong()

/**
 * Barras do sistema (notificação + navegação) no player: deitado/
 * tela cheia é modo imersivo — barras escondidas, aparecem junto
 * com os controles ao tocar e somem com eles. Em pé, fora do
 * player e na janela flutuante, barras normais.
 */
fun barrasSistemaVisiveis(
    deitado: Boolean,
    controlesVisiveis: Boolean,
    emPip: Boolean,
): Boolean = emPip || !deitado || controlesVisiveis

/** Categorias dos canais com contagem, em ordem alfabética. */
fun categoriasDeCanais(canais: List<Canal>): List<Pair<String, Int>> =
    canais.groupingBy { it.categoria }.eachCount()
        .entries.sortedBy { normalizarTexto(it.key) }
        .map { it.key to it.value }

/**
 * Canais do atalho dentro do player: filtra pela categoria escolhida
 * (null = Todas) e pela busca (sem acento/caixa, nome ou categoria).
 * Buscar vale na lista inteira, não só na categoria aberta.
 */
fun filtrarCanaisPainel(
    canais: List<Canal>,
    categoria: String?,
    busca: String,
): List<Canal> {
    val termo = normalizarTexto(busca)
    return canais.filter { canal ->
        (termo.isNotEmpty() || categoria == null || canal.categoria == categoria) &&
            (termo.isEmpty() ||
                normalizarTexto(canal.nome).contains(termo) ||
                normalizarTexto(canal.categoria).contains(termo))
    }
}

/** O que o botão voltar faz numa tela com campo de texto/painel. */
enum class AcaoVoltar { FECHAR_TECLADO, FECHAR_PAINEL, VOLTAR_TELA }

/**
 * Voltar em camadas: teclado aberto fecha primeiro (escondendo o
 * teclado explicitamente — mover o foco sozinho NÃO esconde no
 * projetor, print de 24/12), depois o painel, só então a tela.
 */
fun acaoVoltar(tecladoAberto: Boolean, painelAberto: Boolean): AcaoVoltar = when {
    tecladoAberto -> AcaoVoltar.FECHAR_TECLADO
    painelAberto -> AcaoVoltar.FECHAR_PAINEL
    else -> AcaoVoltar.VOLTAR_TELA
}

/** O que o botão voltar faz dentro do player, nesta ordem. */
enum class AcaoVoltarPlayer {
    FECHAR_TECLADO, FECHAR_PAINEL, ESCONDER_CONTROLES, SAIR
}

/**
 * Voltar no player é previsível: primeiro fecha o teclado (busca
 * do atalho de canais), depois o painel aberto
 * (Fonte/Detalhes/Canais), depois esconde os controles e só então
 * sai do player. Nunca sai direto com teclado/painel/controles.
 */
fun acaoVoltarPlayer(
    painelAberto: Boolean,
    controlesVisiveis: Boolean,
    tecladoAberto: Boolean = false,
    deitado: Boolean = true,
): AcaoVoltarPlayer = when {
    tecladoAberto -> AcaoVoltarPlayer.FECHAR_TECLADO
    painelAberto -> AcaoVoltarPlayer.FECHAR_PAINEL
    // Em pé os controles de baixo são a tela: voltar sai do
    // player direto, sem esconder controle antes (v0.2.21).
    !deitado -> AcaoVoltarPlayer.SAIR
    controlesVisiveis -> AcaoVoltarPlayer.ESCONDER_CONTROLES
    else -> AcaoVoltarPlayer.SAIR
}

/**
 * Transporte sobre o vídeo (play/pause/-10/+10) some sozinho em
 * 4 s também em pé — a parte de baixo fica, o ícone não
 * (v0.2.21). Pausado ou com painel aberto, fica visível.
 */
fun transportePodeSumirSozinho(
    transporteVisivel: Boolean,
    pausado: Boolean,
    painelAberto: Boolean,
): Boolean = transporteVisivel && !pausado && !painelAberto

/**
 * Auto-hide dos controles (4 s): só deitado/tela cheia, tocando, sem
 * painel aberto e sem foco do controle remoto dentro dos
 * controles. Com foco neles, painel aberto ou pausado, fica.
 */
fun controlesPodemSumirSozinhos(
    controlesVisiveis: Boolean,
    pausado: Boolean,
    painelAberto: Boolean,
    focoNosControles: Boolean,
    deitado: Boolean,
): Boolean = deitado && controlesVisiveis && !pausado &&
    !painelAberto && !focoNosControles

/**
 * Vídeo vertical de verdade (9:16 e vizinhos): altura bem maior
 * que a largura. Quadrado/4:3 em pé não é vertical — limiar de
 * 1,2x separa sem pegar vídeo deitado com barra preta embutida.
 * Tamanho desconhecido (0) não é vertical.
 */
fun videoVertical(largura: Int, altura: Int): Boolean =
    largura > 0 && altura > largura * 6 / 5

/**
 * Altura da área do vídeo vertical em pé: a faixa 16:9 espremia
 * o 9:16 numa tirinha; vertical ganha 72% da altura da tela
 * (Redmi 393x873: ~629 dp, informações e ações rolam abaixo sem
 * sumir). Teto pela largura na proporção 9:16 cheia + folga,
 * para tela baixa não esticar a área além do vídeo.
 */
fun alturaVideoVerticalEmPeDp(larguraDp: Float, alturaDp: Float): Float =
    minOf(alturaDp * 0.72f, larguraDp * 16f / 9f * 1.15f).coerceAtLeast(0f)

/**
 * Proporção efetiva no player: vídeo vertical + preencher ligado
 * vira Preencher (Zoom) só para esse vídeo; desligado, vale a
 * proporção geral de sempre. Nunca preenche sozinho.
 */
fun proporcaoEfetiva(
    proporcaoGeral: String,
    ehVertical: Boolean,
    preencherVertical: Boolean,
): String = if (ehVertical && preencherVertical) "Preencher" else proporcaoGeral

/** Segundos que faltam para acabar (0 sem duração ou já no fim). */
fun restanteMs(posicaoMs: Long, duracaoMs: Long): Long =
    if (duracaoMs <= 0) 0 else (duracaoMs - posicaoMs).coerceAtLeast(0)

/**
 * Hora de pré-resolver o próximo episódio: faltando ~30 s (em
 * episódio curto de 1-3 min é o que dá tempo da fonte lenta;
 * em episódio longo, só nos últimos 30 s, sem gastar rede à
 * toa). Sem próximo, sem automático ou já pré-resolvido, nunca.
 */
fun devePreResolverProximo(
    posicaoMs: Long,
    duracaoMs: Long,
    temProximo: Boolean,
    automatico: Boolean,
    jaPreResolveu: Boolean,
): Boolean {
    if (!temProximo || !automatico || jaPreResolveu) return false
    if (duracaoMs <= 0 || posicaoMs <= 0) return false
    val restante = restanteMs(posicaoMs, duracaoMs)
    return restante in 1..30_000
}

/**
 * Cartão "Próximo episódio em Ns": aparece nos últimos 5 s
 * tocando, com automático ligado e sem cancelamento. Pausado
 * não conta (o fim não chega); seek para trás some com ele.
 */
fun mostrarCartaoProximo(
    posicaoMs: Long,
    duracaoMs: Long,
    temProximo: Boolean,
    automatico: Boolean,
    cancelado: Boolean,
    pausado: Boolean,
): Boolean {
    if (!temProximo || !automatico || cancelado || pausado) return false
    if (duracaoMs <= 0) return false
    val restante = restanteMs(posicaoMs, duracaoMs)
    return restante in 1..5_000
}
