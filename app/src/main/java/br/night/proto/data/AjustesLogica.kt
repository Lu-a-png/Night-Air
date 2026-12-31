package br.night.proto.data

import java.util.Locale

/**
 * Lógica pura da tela de Ajustes (v0.2.16): busca de ajuste,
 * resumos reais dos grupos, tempo relativo, mapeamentos dos
 * segmentados e comparação de versão. Sem Android aqui dentro —
 * tudo testável na JVM e sem regex nova (varredura manual, regra
 * do ICU: padrão que a JVM aceita pode cair no aparelho).
 */

/** Grupos da tela inicial de Ajustes, na ordem da imagem dele. */
val GRUPOS_AJUSTES: List<String> = listOf(
    "Reprodução", "Listas", "Guia (EPG)", "Armazenamento",
    "Resolvedores", "Sobre",
)

/** Um ajuste encontrável pela busca, com o grupo onde ele mora. */
data class ItemBuscaAjuste(
    val nome: String,
    val grupo: String,
    /** Palavras extras de busca (sinônimos que ele pode digitar). */
    val termos: String = "",
)

/**
 * Catálogo da busca: todo ajuste real da tela entra aqui, com o
 * grupo certo — tocar no resultado abre a subpágina do grupo.
 * Ajuste novo na tela sem entrar aqui some da busca: manter junto.
 */
val CATALOGO_BUSCA_AJUSTES: List<ItemBuscaAjuste> = listOf(
    ItemBuscaAjuste("Motor", "Reprodução", "media3 mpv automatico reproducao"),
    ItemBuscaAjuste("Qualidade máxima", "Reprodução", "resolucao 1080p 720p 480p teto"),
    ItemBuscaAjuste("Áudio padrão", "Reprodução", "dublado legendado outras aba"),
    ItemBuscaAjuste("Proporção", "Reprodução", "zoom esticar preencher tela video"),
    ItemBuscaAjuste("Próximo episódio automático", "Reprodução", "proximo episodio automatico serie microdrama"),
    ItemBuscaAjuste("Preencher tela no vertical", "Reprodução", "vertical 9:16 preencher tela microdrama"),
    ItemBuscaAjuste("Reserva automática", "Reprodução", "trocar fonte falhar ciclo"),
    ItemBuscaAjuste("Mostrar fonte no player", "Reprodução", "indicador astro faixa"),
    ItemBuscaAjuste("Janela flutuante", "Reprodução", "pip janelinha sair"),
    ItemBuscaAjuste("Atualizar ao abrir", "Listas", "automatico importar"),
    ItemBuscaAjuste("Intervalo mínimo", "Listas", "horas atualizacao automatica"),
    ItemBuscaAjuste("Ordenação", "Listas", "nome categoria ordem catalogo"),
    ItemBuscaAjuste("Confirmar ao remover lista", "Listas", "apagar excluir"),
    ItemBuscaAjuste("Retomar último canal", "Listas", "abrir continuar canal"),
    ItemBuscaAjuste("Mostrar aba Guia", "Guia (EPG)", "programacao mostrar esconder"),
    ItemBuscaAjuste("Fontes de EPG", "Guia (EPG)", "xmltv programacao fonte"),
    ItemBuscaAjuste("Adicionar fonte de EPG", "Guia (EPG)", "nova fonte xmltv"),
    ItemBuscaAjuste("Cache de capas e logos", "Armazenamento", "espaco capas logos"),
    ItemBuscaAjuste("Limite do cache", "Armazenamento", "mb tamanho teto"),
    ItemBuscaAjuste("Limpar capas", "Armazenamento", "apagar cache logos"),
    ItemBuscaAjuste("Limpar histórico", "Armazenamento", "recentes buscas apagar"),
    ItemBuscaAjuste("Resolvedores", "Resolvedores", "receitas fontes versao baixar"),
    ItemBuscaAjuste("Atualizar resolvedores agora", "Resolvedores", "baixar conferir receita"),
    ItemBuscaAjuste("Restaurar os do aplicativo", "Resolvedores", "voltar padrao receita embutida"),
    ItemBuscaAjuste("Endereço dos resolvedores", "Resolvedores", "link indice paginas"),
    ItemBuscaAjuste("Versão do aplicativo", "Sobre", "versao night air"),
    ItemBuscaAjuste("Verificar atualização", "Sobre", "nova versao release"),
    ItemBuscaAjuste("Licenças", "Sobre", "agpl biblioteca codigo aberto"),
    ItemBuscaAjuste("Último erro registrado", "Sobre", "erro falha registro"),
)

/**
 * Busca de ajuste sem acento/caixa: cada palavra digitada precisa
 * aparecer no nome, no grupo ou nos termos. Termo vazio não é
 * busca (a tela mostra os grupos) e volta lista vazia.
 */
fun filtrarAjustes(termo: String): List<ItemBuscaAjuste> {
    val palavras = normalizarTexto(termo).split(' ').filter { it.isNotEmpty() }
    if (palavras.isEmpty()) return emptyList()
    return CATALOGO_BUSCA_AJUSTES.filter { item ->
        val alvo = normalizarTexto("${item.nome} ${item.grupo} ${item.termos}")
        palavras.all { it in alvo }
    }
}

/**
 * "há 3 h", "há 12 min", "agora há pouco", "há 2 dias".
 * Null (nunca aconteceu) volta null — quem chama diz o honesto
 * ("ainda não atualizada"). Futuro (relógio do aparelho) não vira
 * "há -5 min": cai em "agora há pouco".
 */
fun tempoRelativo(quandoMs: Long?, agoraMs: Long): String? {
    if (quandoMs == null || quandoMs <= 0) return null
    val diferenca = agoraMs - quandoMs
    if (diferenca < 60_000) return "agora há pouco"
    val minutos = diferenca / 60_000
    if (minutos < 60) return "há $minutos min"
    val horas = minutos / 60
    if (horas < 24) return "há $horas h"
    val dias = horas / 24
    return if (dias == 1L) "há 1 dia" else "há $dias dias"
}

/** Resumo do grupo Reprodução: motor e teto reais ("Automático · 1080p"). */
fun resumoReproducao(motorPreferido: String, qualidadeMaxima: String): String {
    val qualidade = if (qualidadeMaxima == "Automática") "Auto" else qualidadeMaxima
    return "$motorPreferido · $qualidade"
}

/** Resumo do grupo Listas pelo estado real da atualização automática. */
fun resumoListas(
    atualizarAoAbrir: Boolean,
    intervaloHoras: Int,
    quantidadeListas: Int,
): String = if (atualizarAoAbrir) {
    "Atualiza a cada $intervaloHoras h"
} else {
    val rotulo = if (quantidadeListas == 1) "1 lista" else "$quantidadeListas listas"
    "Atualização manual · $rotulo"
}

/** Resumo do grupo Guia: ligada/desligada e quantas fontes de verdade. */
fun resumoGuia(mostrarGuia: Boolean, quantidadeFontes: Int): String {
    val estado = if (mostrarGuia) "Ligado" else "Desligado"
    val fontes = if (quantidadeFontes == 1) "1 fonte" else "$quantidadeFontes fontes"
    return "$estado · $fontes"
}

/** MB legível pt-BR: 0 -> "0 MB", 0,4 MB, 16 MB (sem decimal à toa). */
fun formatarMb(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb < 10.0) {
        String.format(Locale.forLanguageTag("pt-BR"), "%.1f MB", mb)
    } else {
        String.format(Locale.forLanguageTag("pt-BR"), "%.0f MB", mb)
    }
}

/**
 * Resumo do grupo Resolvedores pelo estado real: quantas fontes
 * têm receita e quantas estão com a baixada em vigor.
 */
fun resumoResolvedores(totalFontes: Int, baixadas: Int): String = when {
    totalFontes <= 0 -> "Receitas das fontes"
    baixadas <= 0 -> "$totalFontes fontes do aplicativo"
    baixadas == 1 -> "$totalFontes fontes · 1 atualizada"
    else -> "$totalFontes fontes · $baixadas atualizadas"
}

/** Resumo do grupo Armazenamento: cache real ocupado. */
fun resumoArmazenamento(bytesCache: Long): String =
    "${formatarMb(bytesCache)} de cache"

/** Fração da barra do cache, sempre 0..1 (uso acima do limite = cheia). */
fun fracaoCache(bytesUsados: Long, limiteMb: Int): Float {
    val limiteBytes = limiteMb.toLong() * 1024 * 1024
    if (limiteBytes <= 0) return 0f
    return (bytesUsados.toFloat() / limiteBytes.toFloat()).coerceIn(0f, 1f)
}

/**
 * Opções de um segmentado: valor gravado -> rótulo curto da imagem.
 * Nenhum valor existente some: qualidade mantém 480p, proporção
 * mantém Preencher (Zoom) e Esticar, áudio mantém Outras.
 * "16:9" da imagem não entra como rótulo: o valor Automática é
 * manter a proporção original (FIT), não forçar 16:9 — rótulo
 * falso seria ajuste decorativo.
 */
val OPCOES_MOTOR: List<Pair<String, String>> = listOf(
    "Automático" to "Auto", "Media3" to "Media3", "mpv" to "mpv",
)
val OPCOES_QUALIDADE: List<Pair<String, String>> = listOf(
    "Automática" to "Auto", "480p" to "480p", "720p" to "720p", "1080p" to "1080p",
)
val OPCOES_AUDIO: List<Pair<String, String>> = listOf(
    "Dublado" to "Dublado", "Legendado" to "Legendado", "Outras" to "Outras",
)
val OPCOES_PROPORCAO: List<Pair<String, String>> = listOf(
    "Automática" to "Auto", "Preencher" to "Zoom", "Esticar" to "Esticar",
)
/**
 * Ordenação fica Nome/Categoria: o catálogo não guarda data de
 * entrada (Recentes seria inventado) e canal não tem ano (Ano só
 * valeria para filme/série). Nada decorativo — decisão nomeada
 * no relatório da v0.2.16.
 */
/** Estilos do player (imagem aprovada, v0.2.21): A-D. */
val OPCOES_ESTILO_PLAYER: List<Pair<String, String>> = listOf(
    "Imersivo" to "A · Imersivo", "Lateral" to "B · Lateral",
    "Gestos" to "C · Gestos", "Dividido" to "D · Dividido",
)
val OPCOES_ORDENACAO: List<Pair<String, String>> = listOf(
    "Nome" to "Nome", "Categoria" to "Categoria",
)

/** Índice do valor gravado nas opções; desconhecido cai no primeiro. */
fun indiceOpcao(valor: String, opcoes: List<Pair<String, String>>): Int =
    opcoes.indexOfFirst { it.first == valor }.takeIf { it >= 0 } ?: 0

/**
 * Opções numéricas do segmentado incluindo o valor atual quando
 * ele está fora do conjunto padrão (ex.: cache 32 MB continua
 * alcançável e selecionado; intervalo gravado fora de 6/12/24
 * também não some).
 */
fun opcoesComAtual(padrao: List<Int>, atual: Int): List<Int> =
    if (atual in padrao) padrao else (padrao + atual).sorted()

/**
 * Nome amigável de uma fonte de EPG derivado da URL, sem expor o
 * endereço inteiro: "epgshare01 · BR1", "Pluto TV · br.xml",
 * senão "host · arquivo". Query e caminho completo ficam fora.
 */
fun nomeAmigavelFonteEpg(fonte: String): String {
    val semEsquema = fonte.substringAfter("://", fonte)
    val host = semEsquema.substringBefore('/').substringBefore(':')
        .removePrefix("www.").trim()
    val caminho = semEsquema.substringAfter('/', "")
        .substringBefore('?').substringBefore('#')
    val arquivo = caminho.substringAfterLast('/').trim()
    if (host.contains("epgshare01")) {
        // epg_ripper_BR1.xml.gz -> BR1; sem código reconhecível,
        // fica só o nome do serviço.
        val codigo = arquivo
            .removeSuffix(".gz").removeSuffix(".xml")
            .substringAfterLast('_')
            .takeIf { it.isNotEmpty() && it.length <= 6 }
        return if (codigo != null) "epgshare01 · $codigo" else "epgshare01"
    }
    if (caminho.contains("PlutoTV", ignoreCase = true) ||
        host.contains("pluto", ignoreCase = true)
    ) {
        return if (arquivo.isNotEmpty()) "Pluto TV · $arquivo" else "Pluto TV"
    }
    val rotuloArquivo = arquivo.removeSuffix(".gz")
    return when {
        host.isEmpty() -> rotuloArquivo.ifEmpty { "Fonte de EPG" }
        rotuloArquivo.isEmpty() -> host
        else -> "$host · $rotuloArquivo"
    }
}

/**
 * URL de fonte de EPG aceitável: http(s), sem espaço, com host
 * (ponto no host ou localhost). Varredura manual, sem regex.
 */
fun urlFonteEpgValida(texto: String): Boolean {
    val limpo = texto.trim()
    if (limpo.isEmpty() || limpo.any { it.isWhitespace() }) return false
    val resto = when {
        limpo.startsWith("https://") -> limpo.removePrefix("https://")
        limpo.startsWith("http://") -> limpo.removePrefix("http://")
        else -> return false
    }
    val host = resto.substringBefore('/').substringBefore(':')
    if (host.isEmpty()) return false
    return host == "localhost" || ('.' in host && !host.startsWith(".") &&
        !host.endsWith("."))
}

/** Versão curta para o cartão Sobre: "0.2.16-prototipo" -> "v0.2.16". */
fun versaoCurta(versionName: String?): String {
    val limpa = versionName?.trim().orEmpty()
    if (limpa.isEmpty()) return "versão desconhecida"
    return "v" + limpa.substringBefore('-')
}

/**
 * Compara versões numéricas ("v0.2.16", "0.2.16-prototipo",
 * "0.3"): negativo se [a] é mais velha, 0 se iguais, positivo se
 * [a] é mais nova. Sufixo depois do hífen não entra na conta.
 */
fun compararVersoes(a: String, b: String): Int {
    fun partes(versao: String): List<Int> =
        versao.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .split('.')
            .map { trecho ->
                trecho.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
            }
    val pa = partes(a)
    val pb = partes(b)
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val diferenca = (pa.getOrNull(i) ?: 0) - (pb.getOrNull(i) ?: 0)
        if (diferenca != 0) return diferenca
    }
    return 0
}

/** Resultado honesto da verificação de atualização. */
sealed class ResultadoAtualizacao {
    /** Rede falhou ou resposta inesperada: aviso, nunca fechar. */
    data class Falha(val mensagem: String) : ResultadoAtualizacao()

    /** Repo sem nenhuma release publicada ainda (404 da API). */
    data object SemRelease : ResultadoAtualizacao()

    /** Já está na versão mais recente publicada. */
    data class Atualizado(val versaoPublicada: String) : ResultadoAtualizacao()

    /** Há versão mais nova publicada, com o APK desta arquitetura. */
    data class NovaVersao(
        val versaoPublicada: String,
        val asset: AssetAtualizacao? = null,
    ) : ResultadoAtualizacao()
}

/**
 * Decide o texto da verificação a partir do status HTTP da API
 * do GitHub e da tag da release mais recente (null se não veio).
 * Pura e testável; quem busca na rede é a tela.
 */
/** Arquivo APK de uma release publicada. */
data class AssetAtualizacao(
    val nome: String,
    val endereco: String,
    val tamanhoBytes: Long = 0L,
)

/**
 * APK certo para a arquitetura do aparelho, pelo nome do asset da
 * release (arm64 = 64-bit, armeabi-v7a = 32-bit). Aparelho 64-bit
 * prefere arm64; sem asset da arquitetura, null — nunca baixar o
 * APK errado fingindo que serve.
 */
fun escolherAssetAtualizacao(
    assets: List<AssetAtualizacao>,
    abisAparelho: List<String>,
): AssetAtualizacao? {
    val apks = assets.filter {
        it.nome.lowercase().endsWith(".apk") && it.endereco.isNotBlank()
    }
    val quer64 = abisAparelho.any { it.contains("arm64") || it.contains("x86_64") }
    val preferido = if (quer64) "arm64" else "armeabi-v7a"
    return apks.firstOrNull { it.nome.lowercase().contains(preferido) }
}

fun avaliarAtualizacao(
    versaoAtual: String,
    statusHttp: Int,
    tagPublicada: String?,
    asset: AssetAtualizacao? = null,
): ResultadoAtualizacao = when {
    statusHttp == 404 -> ResultadoAtualizacao.SemRelease
    statusHttp !in 200..299 -> ResultadoAtualizacao.Falha(
        "Não consegui verificar agora (resposta $statusHttp). " +
            "Confira a internet e tente de novo.",
    )
    tagPublicada.isNullOrBlank() -> ResultadoAtualizacao.SemRelease
    compararVersoes(tagPublicada, versaoAtual) > 0 ->
        ResultadoAtualizacao.NovaVersao(
            tagPublicada.trim().removePrefix("v"), asset,
        )
    else -> ResultadoAtualizacao.Atualizado(
        tagPublicada.trim().removePrefix("v"),
    )
}

/** Texto final da verificação, pronto para a tela. */
fun textoAtualizacao(resultado: ResultadoAtualizacao, versaoAtual: String): String =
    when (resultado) {
        is ResultadoAtualizacao.Falha -> resultado.mensagem
        ResultadoAtualizacao.SemRelease ->
            "Ainda não há versão publicada para baixar. " +
                "Você está na ${versaoCurta(versaoAtual)}."
        is ResultadoAtualizacao.Atualizado ->
            "Você já está na versão mais recente publicada " +
                "(${versaoCurta(resultado.versaoPublicada)})."
        is ResultadoAtualizacao.NovaVersao ->
            "Há uma versão nova publicada: " +
                "${versaoCurta(resultado.versaoPublicada)} " +
                "(você está na ${versaoCurta(versaoAtual)})."
    }
