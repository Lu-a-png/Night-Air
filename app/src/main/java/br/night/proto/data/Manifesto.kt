package br.night.proto.data

/**
 * Tipo de manifesto efetivo da fonte resolvida (hls/dash/ts ou null =
 * progressivo/desconhecido), para entregar aos dois motores.
 *
 * Precedência: o que a receita declara ("manifesto":"hls") > o que a
 * lista declara na fonte > inferência pela extensão conhecida do
 * endereço final. Receita ao vivo com endereço final de extensão
 * desconhecida (ex.: manifesto HLS disfarçado de .txt) é tratada como
 * HLS disfarçado: canal ao vivo não entrega filme progressivo com
 * extensão estranha, e sem o tipo declarado os motores tratam o
 * manifesto como arquivo comum e recusam (Media3 progressivo, mpv
 * pela lista de extensões permitidas do FFmpeg).
 */
fun manifestoEfetivo(
    manifestoReceita: String?,
    manifestoLista: String?,
    enderecoFinal: String,
    receitaAoVivo: Boolean,
): String? {
    manifestoValido(manifestoReceita)?.let { return it }
    manifestoValido(manifestoLista)?.let { return it }
    val extensao = extensaoDoEndereco(enderecoFinal)
    when (extensao) {
        "m3u8" -> return "hls"
        "mpd" -> return "dash"
        "ts" -> return "ts"
    }
    if (receitaAoVivo && extensao !in EXTENSOES_CONHECIDAS) return "hls"
    return null
}

private fun manifestoValido(valor: String?): String? =
    valor?.trim()?.lowercase()?.takeIf { it in setOf("hls", "dash", "ts") }

/** Extensões que já dizem o que o endereço é (não é disfarce). */
private val EXTENSOES_CONHECIDAS = setOf(
    "m3u8", "mpd", "ts", "mp4", "mkv", "webm", "avi", "mov",
)

/**
 * Extensão do caminho do endereço (sem query/fragmento), por
 * varredura manual — sem regex. Null quando o último trecho do
 * caminho não tem extensão (ex.: termina em /playlist).
 */
private fun extensaoDoEndereco(endereco: String): String? {
    val caminho = endereco.substringBefore('?').substringBefore('#')
    val ultimoTrecho = caminho.substringAfterLast('/')
    val ponto = ultimoTrecho.lastIndexOf('.')
    if (ponto <= 0 || ponto == ultimoTrecho.lastIndex) return null
    return ultimoTrecho.substring(ponto + 1).lowercase()
}

/**
 * Opções do demuxer do mpv para esta carga, sempre as duas chaves:
 * HLS sem .m3u8 no caminho força o formato e libera as extensões
 * (senão o FFmpeg recusa o manifesto disfarçado); qualquer outra
 * fonte limpa as duas, para a opção de uma fonte nunca vazar para
 * a próxima carga do mesmo motor.
 */
fun opcoesDemuxerMpv(manifesto: String?, endereco: String): Map<String, String> {
    val caminho = endereco.substringBefore('?').substringBefore('#').lowercase()
    val hlsDisfarcado = manifesto?.trim()?.lowercase() == "hls" &&
        !caminho.endsWith(".m3u8")
    return if (hlsDisfarcado) {
        mapOf(
            "demuxer-lavf-format" to "hls",
            "demuxer-lavf-o" to
                "allowed_extensions=ALL,allowed_segment_extensions=ALL,extension_picky=0",
        )
    } else {
        mapOf(
            "demuxer-lavf-format" to "",
            "demuxer-lavf-o" to "",
        )
    }
}
