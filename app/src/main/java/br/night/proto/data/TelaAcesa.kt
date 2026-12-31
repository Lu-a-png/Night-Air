package br.night.proto.data

/**
 * Tela acesa (v0.2.29): na TV/projetor a proteção de tela entrava
 * com o aplicativo aberto, no vídeo e principalmente atualizando
 * as listas — não havia FLAG_KEEP_SCREEN_ON em lugar nenhum.
 *
 * Regra (reforçada na v0.2.30): a TV Aiwa de 32" do Williams
 * entrou em proteção mesmo com a detecção de TV da v0.2.29 — não
 * depender de detecção: com o ajuste "Manter tela acesa" ligado
 * (nasce ligado), o aplicativo em primeiro plano segura a tela em
 * qualquer aparelho. Player aberto e trabalho longo seguram
 * sempre. Ao sair/minimizar a janela solta a tela, e ao voltar
 * reaplica se o motivo ainda existir.
 */
fun motivosTelaAcesa(
    aplicativoAberto: Boolean,
    playerAberto: Boolean,
    sincronizandoLista: Boolean,
    baixandoProgramacao: Boolean,
    atualizandoFontes: Boolean,
    baixandoAtualizacao: Boolean,
): Set<String> = buildSet {
    if (aplicativoAberto) add("aplicativo")
    if (playerAberto) add("player")
    if (sincronizandoLista) add("lista")
    if (baixandoProgramacao) add("programacao")
    if (atualizandoFontes) add("fontes")
    if (baixandoAtualizacao) add("atualizacao")
}

fun deveSegurarTelaAcesa(
    emPrimeiroPlano: Boolean,
    motivos: Set<String>,
): Boolean = emPrimeiroPlano && motivos.isNotEmpty()
