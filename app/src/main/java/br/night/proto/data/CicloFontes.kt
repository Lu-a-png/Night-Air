package br.night.proto.data

/**
 * Ciclo de fontes do player (o usuário, 2026-12-24): a fonte clicada
 * que não toca não para o play — o player tenta as outras em ciclo,
 * da clicada para as seguintes, volta para a primeira e continua,
 * até uma tocar ou todas terem sido tentadas uma vez nesta
 * abertura. O ciclo fica dentro do mesmo áudio da fonte clicada
 * (Dublado/Legendado/Outras; sem áudio declarado = Outras): esgotou
 * o áudio, para e diz — nunca pula para outro áudio sem avisar.
 *
 * Teto sensato por abertura: bloco com muitas fontes no mesmo áudio
 * tenta no máximo [TETO_CICLO_FONTES]; se cortar, a mensagem final
 * diz quantas foram tentadas (nunca "nenhuma fonte" sem ter tentado
 * todas, nunca parar antes de tentar as outras sem dizer).
 */
const val TETO_CICLO_FONTES = 8

/**
 * Ordem de tentativa do ciclo: índices das fontes do mesmo áudio da
 * fonte inicial, começando nela, seguindo para as seguintes e dando
 * a volta para a primeira, no máximo [teto] fontes.
 */
fun ordemCicloFontes(
    fontes: List<Fonte>,
    indiceInicial: Int,
    teto: Int = TETO_CICLO_FONTES,
): List<Int> {
    if (fontes.isEmpty()) return emptyList()
    val inicio = indiceInicial.coerceIn(0, fontes.lastIndex)
    val audio = fontes[inicio].audio
    val ordem = mutableListOf<Int>()
    for (passo in fontes.indices) {
        val indice = (inicio + passo) % fontes.size
        if (fontes[indice].audio == audio) ordem += indice
        if (ordem.size >= teto.coerceAtLeast(1)) break
    }
    return ordem
}

/** Próxima fonte do ciclo ainda não tentada; null = ciclo esgotado. */
fun proximoIndiceCiclo(ordem: List<Int>, tentadas: Set<Int>): Int? =
    ordem.firstOrNull { it !in tentadas }

/** Quantas fontes do bloco têm o mesmo áudio da fonte [indice]. */
fun totalFontesMesmoAudio(fontes: List<Fonte>, indice: Int): Int {
    if (fontes.isEmpty()) return 0
    val audio = fontes[indice.coerceIn(0, fontes.lastIndex)].audio
    return fontes.count { it.audio == audio }
}

/**
 * Mensagem final curta da faixa, honesta sobre o que foi tentado:
 * - todas as fontes do áudio tentadas e falharam: diz que nenhuma
 *   daquele áudio tocou (Outras: "não tocou em nenhuma fonte");
 * - teto do ciclo cortou com fonte do áudio sobrando: diz quantas
 *   foram tentadas;
 * - falha isolada com outras fontes existindo (ex.: troca
 *   automática desligada): diz só que aquela fonte não tocou.
 * O detalhe do último erro fica legível em Detalhes, sem parêntese
 * cortado na faixa.
 */
fun mensagemNaoTocouCiclo(
    indiceFonte: Int,
    astro: String,
    audio: String?,
    tentadas: Int,
    totalMesmoAudio: Int,
): String = when {
    totalMesmoAudio > 0 && tentadas >= totalMesmoAudio -> when (audio) {
        "dub" -> "nenhuma fonte dublada tocou"
        "leg" -> "nenhuma fonte legendada tocou"
        else -> "não tocou em nenhuma fonte"
    }
    tentadas >= TETO_CICLO_FONTES && totalMesmoAudio > tentadas ->
        "nenhuma das $tentadas fontes tentadas tocou"
    else -> "Fonte ${indiceFonte + 1} · $astro não tocou"
}
