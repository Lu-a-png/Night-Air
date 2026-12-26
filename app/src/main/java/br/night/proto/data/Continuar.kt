package br.night.proto.data

/**
 * Continuar assistindo: lógica pura sobre os recentes guardados.
 * Filme/episódio com progresso de verdade entra na fileira; perto do
 * fim (>95%) sai (terminou), e retomar perto do fim ou no comecinho
 * começa do início. Recentes e continuar são a mesma lista guardada
 * — a fileira é só um recorte, sem duplicar item.
 */

/** Fração assistida 0..1; 0 sem duração conhecida. */
fun fracaoAssistida(posicaoMs: Long, duracaoMs: Long): Float =
    if (duracaoMs <= 0) 0f
    else (posicaoMs.toFloat() / duracaoMs).coerceIn(0f, 1f)

/** Entra na fileira: VOD com pelo menos 30 s assistidos e longe do fim. */
fun entraContinuar(item: ItemSalvo): Boolean {
    if (item.tipo != "filme" && item.tipo != "episodio" && item.tipo != "serie") {
        return false
    }
    if (item.posicaoMs < 30_000 || item.duracaoMs <= 0) return false
    return fracaoAssistida(item.posicaoMs, item.duracaoMs) <= 0.95f
}

/** Fileira da tela inicial: mais recentes primeiro, com teto. */
fun itensContinuar(recentes: List<ItemSalvo>, teto: Int = 20): List<ItemSalvo> =
    recentes.filter { entraContinuar(it) }
        .sortedByDescending { it.quando }
        .take(teto)

/**
 * Posição para retomar: a guardada, menos 5 s de recuo para lembrar
 * onde estava; >95% ou menos de 10 s recomeça do início.
 */
fun posicaoRetomarMs(posicaoMs: Long, duracaoMs: Long): Long {
    if (posicaoMs < 10_000) return 0
    if (duracaoMs > 0 && fracaoAssistida(posicaoMs, duracaoMs) > 0.95f) return 0
    return (posicaoMs - 5_000).coerceAtLeast(0)
}

/** Texto curto do que falta: "faltam 42 min" / "faltam 3 min". */
fun textoFaltam(posicaoMs: Long, duracaoMs: Long): String? {
    if (duracaoMs <= posicaoMs || posicaoMs <= 0) return null
    val minutos = (duracaoMs - posicaoMs) / 60_000
    return if (minutos >= 1) "faltam $minutos min" else "quase no fim"
}
