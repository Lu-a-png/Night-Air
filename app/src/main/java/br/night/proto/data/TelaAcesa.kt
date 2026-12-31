package br.night.proto.data

/**
 * Tela acesa (v0.2.29): na TV/projetor a proteção de tela entrava
 * com o aplicativo aberto, no vídeo e principalmente atualizando
 * as listas — não havia FLAG_KEEP_SCREEN_ON em lugar nenhum.
 *
 * Regra: segura enquanto o aplicativo está em primeiro plano e
 * houver um motivo vivo — aparelho de TV/projetor com o aplicativo
 * aberto, player aberto, ou trabalho longo rodando (sincronizar
 * lista, baixar programação, atualizar fontes, baixar atualização).
 * No celular parado nos menus não segura; ao sair/minimizar o
 * motivo continua registrado mas a janela solta a tela, e ao
 * voltar reaplica se o motivo ainda existir.
 */
fun motivosTelaAcesa(
    aparelhoTv: Boolean,
    playerAberto: Boolean,
    sincronizandoLista: Boolean,
    baixandoProgramacao: Boolean,
    atualizandoFontes: Boolean,
    baixandoAtualizacao: Boolean,
): Set<String> = buildSet {
    if (aparelhoTv) add("tv")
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
