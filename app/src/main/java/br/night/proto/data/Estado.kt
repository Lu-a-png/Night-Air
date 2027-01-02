package br.night.proto.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Lista cadastrada em Minhas Listas (nome personalizado editável). */
class ListaInfo(
    val id: String,
    nome: String,
    link: String,
    /** "canais" | "vod" | "desconhecida" (antes da 1ª importação) */
    tipo: String,
    contagem: String = "",
    versao: String? = null,
    importadoEm: Long? = null,
    /** Formato da lista (FormatoLista): night1 importa; os
     *  outros são reconhecidos e avisados nesta etapa. Lista
     *  antiga sem o campo nasce night1 — era o único formato. */
    formato: String = FormatoLista.NIGHT1,
    /** Tipos marcáveis em combinação (TiposLista). Lista
     *  antiga sem o campo nasce com os três ligados. */
    tipos: Set<String> = TiposLista.TODOS,
    /** EPG declarado pela própria lista (M3U/Xtream). */
    epgUrl: String? = null,
    /** Estado da conta do painel em português, sem senha. */
    contaInfo: String? = null,
) {
    // Campos observáveis: renomear/atualizar reflete na tela na hora,
    // sem depender de recomposição forçada.
    var nome by mutableStateOf(nome)
    var link by mutableStateOf(link)
    var tipo by mutableStateOf(tipo)
    var contagem by mutableStateOf(contagem)
    var versao by mutableStateOf(versao)
    var importadoEm by mutableStateOf(importadoEm)
    var formato by mutableStateOf(formato)
    var tipos by mutableStateOf(TiposLista.validar(tipos))
    var epgUrl by mutableStateOf(epgUrl)
    var contaInfo by mutableStateOf(contaInfo)
}

/** Favorito/recente: identidade estável, sem URL de fonte. */
data class ItemSalvo(
    val chave: String,
    val tipo: String, // canal | filme | serie | episodio
    val titulo: String,
    val categoria: String = "",
    val ano: Int? = null,
    val imagem: String? = null,
    val temporada: Int? = null,
    val episodio: Int? = null,
    var quando: Long = System.currentTimeMillis(),
    var posicaoMs: Long = 0,
    var duracaoMs: Long = 0,
)

/**
 * Endereço padrão dos resolvedores baixáveis (Pages separado das
 * listas, decisão de 2026-12-27). Na cópia local dele já vem o
 * endereço dele; na cópia pública vai vazio e quem instala digita
 * o seu em Ajustes > Resolvedores — nenhum endereço dele no repo
 * público, mesmo padrão das listas pré-configuradas.
 */
const val ENDERECO_RESOLVEDORES_PADRAO = ""

class Ajustes(
    trocaAutomatica: Boolean = true,
    retomarUltimo: Boolean = true,
    // Padrão DESLIGADO (o usuário): a aba Guia nasce escondida e só
    // aparece quando ele liga "Mostrar guia de programação".
    mostrarGuia: Boolean = false,
    /** Automática | Preencher | Esticar */
    proporcao: String = "Automática",
    /** Automático | Media3 | mpv — motor com que o player abre. */
    motorPreferido: String = "Automático",
    /** Automática | 1080p | 720p | 480p — teto de qualidade do vídeo. */
    qualidadeMaxima: String = "Automática",
    /** Dublado | Legendado | Outras — aba de áudio que abre primeiro. */
    audioPadrao: String = "Dublado",
    atualizarAoAbrir: Boolean = false,
    /** Intervalo mínimo (horas) entre atualizações automáticas. */
    intervaloAtualizacaoHoras: Int = 12,
    /** Teto do cache de capas/logos em disco, em MB. */
    cacheCapasMb: Int = 32,
    mostrarIndicadorFonte: Boolean = true,
    confirmarRemoverLista: Boolean = true,
    /** Nome | Categoria — ordenação de canais e do catálogo. */
    ordenacao: String = "Nome",
    /** Janela flutuante (PiP) ao sair do app; exige Android 8+. */
    janelaFlutuante: Boolean = false,
    /** Fontes de EPG (XMLTV), uma por linha; padrão nas listas dele. */
    fontesEpg: String = FONTES_EPG_PADRAO.joinToString("\n"),
    /** Imersivo | Lateral | Gestos | Dividido — estilo do player. */
    estiloPlayer: String = "Imersivo",
    /** Gestos do estilo C (brilho/volume/toque duplo). */
    gestosPlayer: Boolean = true,
    /** Endereço do índice de resolvedores (editável nos Ajustes;
     *  vazio = só as receitas do aplicativo, sem baixar nada). */
    enderecoResolvedores: String = ENDERECO_RESOLVEDORES_PADRAO,
    /** Próximo episódio sozinho no fim, com pré-resolução da
     *  fonte (v0.2.28). Nasce ligado: era o comportamento de
     *  sempre; desligar é escolha nova, não mudança escondida. */
    proximoAutomatico: Boolean = true,
    /** Preencher a tela em vídeo vertical 9:16 (v0.2.28). Nasce
     *  DESLIGADO: preencher corta bordas/legenda, só com escolha. */
    preencherVertical: Boolean = false,
    /** Manter tela acesa com o aplicativo aberto (v0.2.30). Nasce
     *  LIGADO: a proteção entrava na TV mesmo com o app na frente;
     *  desligar é escolha de quem quer economizar bateria. */
    manterTelaAcesa: Boolean = true,
) {
    // Observáveis: ligar/desligar reflete na barra e na tela na hora.
    var trocaAutomatica by mutableStateOf(trocaAutomatica)
    var retomarUltimo by mutableStateOf(retomarUltimo)
    var mostrarGuia by mutableStateOf(mostrarGuia)
    var proporcao by mutableStateOf(proporcao)
    var motorPreferido by mutableStateOf(motorPreferido)
    var qualidadeMaxima by mutableStateOf(qualidadeMaxima)
    var audioPadrao by mutableStateOf(audioPadrao)
    var atualizarAoAbrir by mutableStateOf(atualizarAoAbrir)
    var intervaloAtualizacaoHoras by mutableStateOf(intervaloAtualizacaoHoras)
    var cacheCapasMb by mutableStateOf(cacheCapasMb)
    var mostrarIndicadorFonte by mutableStateOf(mostrarIndicadorFonte)
    var confirmarRemoverLista by mutableStateOf(confirmarRemoverLista)
    var ordenacao by mutableStateOf(ordenacao)
    var janelaFlutuante by mutableStateOf(janelaFlutuante)
    var fontesEpg by mutableStateOf(fontesEpg)
    var estiloPlayer by mutableStateOf(estiloPlayer)
    var gestosPlayer by mutableStateOf(gestosPlayer)
    var enderecoResolvedores by mutableStateOf(enderecoResolvedores)
    var proximoAutomatico by mutableStateOf(proximoAutomatico)
    var preencherVertical by mutableStateOf(preencherVertical)
    var manterTelaAcesa by mutableStateOf(manterTelaAcesa)
}

/**
 * Estado local persistido (arquivo JSON no filesDir): listas, favoritos,
 * recentes, ajustes, buscas recentes e memória da fonte que tocou.
 * Favorito/recente guardam identidade (tipo+título+ano/categoria),
 * nunca endereço — sobrevivem a reimportação da lista.
 */
class Estado(
    contexto: Context,
    /** Modo seguro: não lê nem grava o estado antigo (preserva os dados). */
    private val somenteLeitura: Boolean = false,
) {

    private val arquivo = File(contexto.filesDir, "estado.json")

    val listas: MutableList<ListaInfo> = mutableStateListOf()
    val favoritos: MutableList<ItemSalvo> = mutableStateListOf()
    val recentes: MutableList<ItemSalvo> = mutableStateListOf()
    val buscasRecentes: MutableList<String> = mutableStateListOf()
    /** chave do item -> astro da fonte que tocou da última vez */
    val fonteQueTocou: MutableMap<String, String> = mutableMapOf()
    var ajustes = Ajustes()
    var ultimoCanalChave: String? = null

    init {
        if (!somenteLeitura) carregar()
        // Sem listas pré-configuradas: quem instala cadastra as suas em Minhas Listas.
    }

    fun ehFavorito(chave: String): Boolean = favoritos.any { it.chave == chave }

    fun alternarFavorito(item: ItemSalvo): Boolean {
        val existente = favoritos.firstOrNull { it.chave == item.chave }
        return if (existente != null) {
            favoritos.remove(existente)
            salvar()
            false
        } else {
            favoritos.add(0, item.copy(quando = System.currentTimeMillis()))
            salvar()
            true
        }
    }

    fun registrarRecente(item: ItemSalvo) {
        val existente = recentes.firstOrNull { it.chave == item.chave }
        val posicao = existente?.posicaoMs ?: item.posicaoMs
        val duracao = existente?.duracaoMs ?: item.duracaoMs
        recentes.removeAll { it.chave == item.chave }
        recentes.add(
            0,
            item.copy(
                quando = System.currentTimeMillis(),
                posicaoMs = posicao,
                duracaoMs = duracao,
            ),
        )
        while (recentes.size > 100) recentes.removeAt(recentes.lastIndex)
        salvar()
    }

    fun atualizarProgresso(chave: String, posicaoMs: Long, duracaoMs: Long) {
        val item = recentes.firstOrNull { it.chave == chave } ?: return
        val mudou = kotlin.math.abs(item.posicaoMs - posicaoMs) >= 5000 ||
            (duracaoMs > 0 && item.duracaoMs != duracaoMs)
        if (posicaoMs > 0) item.posicaoMs = posicaoMs
        if (duracaoMs > 0) item.duracaoMs = duracaoMs
        if (mudou) salvar()
    }

    /** Tira da fileira Continuar assistindo limpando o progresso;
     *  o item continua nos recentes (sem duplicar confusão). */
    fun removerContinuar(chave: String) {
        val item = recentes.firstOrNull { it.chave == chave } ?: return
        item.posicaoMs = 0
        salvar()
    }

    /** Marca como assistido: posição no fim sai da fileira (>95%),
     *  e abrir de novo começa do início. */
    fun marcarAssistido(chave: String) {
        val item = recentes.firstOrNull { it.chave == chave } ?: return
        if (item.duracaoMs > 0) item.posicaoMs = item.duracaoMs
        salvar()
    }

    fun registrarBusca(termo: String) {
        val limpo = termo.trim()
        if (limpo.isEmpty()) return
        buscasRecentes.removeAll { it.equals(limpo, true) }
        buscasRecentes.add(0, limpo)
        while (buscasRecentes.size > 10) buscasRecentes.removeAt(buscasRecentes.lastIndex)
        salvar()
    }

    fun salvar() {
        if (somenteLeitura) return
        runCatching {
            val raiz = JSONObject()
            raiz.put("listas", JSONArray().apply {
                listas.forEach { l ->
                    put(JSONObject().apply {
                        put("id", l.id); put("nome", l.nome); put("link", l.link)
                        put("tipo", l.tipo); put("contagem", l.contagem)
                        put("versao", l.versao ?: JSONObject.NULL)
                        put("importadoEm", l.importadoEm ?: JSONObject.NULL)
                        put("formato", l.formato)
                        put("tipos", JSONArray(
                            TiposLista.ORDEM.filter { it in l.tipos },
                        ))
                        put("epgUrl", l.epgUrl ?: JSONObject.NULL)
                        put("contaInfo", l.contaInfo ?: JSONObject.NULL)
                    })
                }
            })
            raiz.put("favoritos", itensJson(favoritos))
            raiz.put("recentes", itensJson(recentes))
            raiz.put("buscas", JSONArray(buscasRecentes))
            raiz.put("fonteQueTocou", JSONObject(fonteQueTocou as Map<*, *>))
            raiz.put("ajustes", JSONObject().apply {
                put("trocaAutomatica", ajustes.trocaAutomatica)
                put("retomarUltimo", ajustes.retomarUltimo)
                put("mostrarGuia", ajustes.mostrarGuia)
                put("proporcao", ajustes.proporcao)
                put("motorPreferido", ajustes.motorPreferido)
                put("estiloPlayer", ajustes.estiloPlayer)
                put("gestosPlayer", ajustes.gestosPlayer)
                put("qualidadeMaxima", ajustes.qualidadeMaxima)
                put("audioPadrao", ajustes.audioPadrao)
                put("atualizarAoAbrir", ajustes.atualizarAoAbrir)
                put("intervaloAtualizacaoHoras", ajustes.intervaloAtualizacaoHoras)
                put("cacheCapasMb", ajustes.cacheCapasMb)
                put("mostrarIndicadorFonte", ajustes.mostrarIndicadorFonte)
                put("confirmarRemoverLista", ajustes.confirmarRemoverLista)
                put("ordenacao", ajustes.ordenacao)
                put("janelaFlutuante", ajustes.janelaFlutuante)
                put("fontesEpg", ajustes.fontesEpg)
                put("enderecoResolvedores", ajustes.enderecoResolvedores)
                put("proximoAutomatico", ajustes.proximoAutomatico)
                put("preencherVertical", ajustes.preencherVertical)
                put("manterTelaAcesa", ajustes.manterTelaAcesa)
            })
            raiz.put("ultimoCanal", ultimoCanalChave ?: JSONObject.NULL)
            val tmp = File(arquivo.path + ".tmp")
            tmp.writeText(raiz.toString())
            tmp.renameTo(arquivo)
        }
    }

    private fun itensJson(itens: List<ItemSalvo>): JSONArray = JSONArray().apply {
        itens.forEach { i ->
            put(JSONObject().apply {
                put("chave", i.chave); put("tipo", i.tipo); put("titulo", i.titulo)
                put("categoria", i.categoria)
                put("ano", i.ano ?: JSONObject.NULL)
                put("imagem", i.imagem ?: JSONObject.NULL)
                put("temporada", i.temporada ?: JSONObject.NULL)
                put("episodio", i.episodio ?: JSONObject.NULL)
                put("quando", i.quando)
                put("posicaoMs", i.posicaoMs)
                put("duracaoMs", i.duracaoMs)
            })
        }
    }

    private fun carregar() {
        if (!arquivo.isFile) return
        runCatching {
            val raiz = JSONObject(arquivo.readText())
            raiz.optJSONArray("listas")?.let { arr ->
                for (i in 0 until arr.length()) {
                    // Item quebrado não derruba nem apaga o resto do estado.
                    val o = arr.optJSONObject(i) ?: continue
                    listas += ListaInfo(
                        id = o.optString("id"),
                        nome = o.optString("nome"),
                        link = o.optString("link"),
                        tipo = o.optString("tipo", "desconhecida"),
                        contagem = o.optString("contagem"),
                        versao = o.optString("versao").takeIf { it.isNotEmpty() && it != "null" },
                        importadoEm = o.optLong("importadoEm").takeIf { it > 0 },
                        // Migração: estado antigo sem "formato"
                        // é Night1; valor estranho também não
                        // quebra a leitura (validar cai em night1
                        // só quando ausente/inválido — lista nova
                        // grava o formato detectado de verdade).
                        formato = if (o.has("formato")) {
                            FormatoLista.validar(o.optString("formato"))
                        } else {
                            FormatoLista.NIGHT1
                        },
                        // Migração: sem "tipos" nasce com os três.
                        tipos = lerTiposJson(o.optJSONArray("tipos")),
                        epgUrl = o.optString("epgUrl")
                            .takeIf { it.isNotEmpty() && it != "null" },
                        contaInfo = o.optString("contaInfo")
                            .takeIf { it.isNotEmpty() && it != "null" },
                    )
                }
            }
            favoritos += lerItens(raiz.optJSONArray("favoritos"))
            recentes += lerItens(raiz.optJSONArray("recentes"))
            raiz.optJSONArray("buscas")?.let { arr ->
                for (i in 0 until arr.length()) buscasRecentes += arr.optString(i)
            }
            raiz.optJSONObject("fonteQueTocou")?.let { obj ->
                val chaves = obj.keys()
                while (chaves.hasNext()) {
                    val k = chaves.next()
                    fonteQueTocou[k] = obj.optString(k)
                }
            }
            raiz.optJSONObject("ajustes")?.let { o ->
                ajustes = lerAjustesJson(o)
            }
            ultimoCanalChave =
                raiz.optString("ultimoCanal").takeIf { it.isNotEmpty() && it != "null" }
        }
    }

    private fun lerItens(arr: JSONArray?) = lerItensJson(arr)

}

/**
 * Ajustes gravados por versão anterior (campos novos ausentes) leem
 * com o padrão de cada campo — migração sem apagar o que ele tinha.
 */
fun lerAjustesJson(o: JSONObject): Ajustes = Ajustes(
    trocaAutomatica = o.optBoolean("trocaAutomatica", true),
    retomarUltimo = o.optBoolean("retomarUltimo", true),
    mostrarGuia = o.optBoolean("mostrarGuia", false),
    proporcao = o.optString("proporcao", "Automática").ifEmpty { "Automática" },
    motorPreferido = o.optString("motorPreferido", "Automático").ifEmpty { "Automático" },
    estiloPlayer = o.optString("estiloPlayer", "Imersivo").ifEmpty { "Imersivo" },
    gestosPlayer = o.optBoolean("gestosPlayer", true),
    qualidadeMaxima = o.optString("qualidadeMaxima", "Automática").ifEmpty { "Automática" },
    audioPadrao = o.optString("audioPadrao", "Dublado").ifEmpty { "Dublado" },
    atualizarAoAbrir = o.optBoolean("atualizarAoAbrir", false),
    intervaloAtualizacaoHoras =
        o.optInt("intervaloAtualizacaoHoras", 12).takeIf { it > 0 } ?: 12,
    cacheCapasMb = o.optInt("cacheCapasMb", 32).takeIf { it in 1..512 } ?: 32,
    mostrarIndicadorFonte = o.optBoolean("mostrarIndicadorFonte", true),
    confirmarRemoverLista = o.optBoolean("confirmarRemoverLista", true),
    ordenacao = o.optString("ordenacao", "Nome").ifEmpty { "Nome" },
    janelaFlutuante = o.optBoolean("janelaFlutuante", false),
    // Padrão antigo de EPG (fontes velhas) migra para o novo;
    // lista editada à mão pelo usuário fica como está.
    fontesEpg = o.optString("fontesEpg").takeIf { it.isNotBlank() }
        ?.takeIf {
            fontesEpgDoAjuste(it) != FONTES_EPG_PADRAO_ANTIGO
        } ?: FONTES_EPG_PADRAO.joinToString("\n"),
    // Campo novo: estado antigo sem a chave cai no padrão da
    // cópia; quem apagou o campo de propósito (vazio gravado)
    // continua sem endereço — não ressuscita o padrão.
    enderecoResolvedores = if (o.has("enderecoResolvedores")) {
        o.optString("enderecoResolvedores")
    } else {
        ENDERECO_RESOLVEDORES_PADRAO
    },
    // Campos novos (v0.2.28): estado antigo lê com o padrão.
    proximoAutomatico = o.optBoolean("proximoAutomatico", true),
    preencherVertical = o.optBoolean("preencherVertical", false),
    manterTelaAcesa = o.optBoolean("manterTelaAcesa", true),
)

/** Favoritos/recentes antigos: item quebrado é pulado, o resto fica. */
fun lerItensJson(arr: JSONArray?): List<ItemSalvo> {
    if (arr == null) return emptyList()
    val saida = mutableListOf<ItemSalvo>()
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val chave = o.optString("chave")
        if (chave.isEmpty()) continue
        saida += ItemSalvo(
            chave = chave,
            tipo = o.optString("tipo"),
            titulo = o.optString("titulo"),
            categoria = o.optString("categoria"),
            ano = o.optInt("ano").takeIf { o.has("ano") && !o.isNull("ano") && it > 0 },
            imagem = o.optString("imagem").takeIf { it.isNotEmpty() && it != "null" },
            temporada = o.optInt("temporada")
                .takeIf { o.has("temporada") && !o.isNull("temporada") },
            episodio = o.optInt("episodio")
                .takeIf { o.has("episodio") && !o.isNull("episodio") },
            quando = o.optLong("quando"),
            posicaoMs = o.optLong("posicaoMs").coerceAtLeast(0),
            duracaoMs = o.optLong("duracaoMs").coerceAtLeast(0),
        )
    }
    return saida
}

/** Tipos gravados: ausente/vazio/estranho volta pros três. */
fun lerTiposJson(arr: JSONArray?): Set<String> {
    if (arr == null) return TiposLista.TODOS
    return TiposLista.validar(
        (0 until arr.length()).map { arr.optString(it) },
    )
}
