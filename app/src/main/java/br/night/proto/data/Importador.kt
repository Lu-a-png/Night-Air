package br.night.proto.data

import java.io.InputStreamReader

data class ResultadoImportacao(
    val canais: List<Canal>,
    val versao: String?,
) {
    val categorias: List<String>
        get() = canais.map { it.categoria }.filter { it.isNotBlank() }.distinct()
    val totalFontes: Int
        get() = canais.sumOf { it.fontes.size }
    val comReserva: Int
        get() = canais.count { it.fontes.size > 1 }
}

/**
 * Importa a pasta Night1 de canais pelo link: baixa indice.txt (confere o
 * formato) e canais.txt em fluxo, parseando bloco a bloco. O endereço pode
 * vir com ou sem o indice.txt no fim.
 */
object Importador {

    fun normalizarBase(link: String): String {
        var base = link.trim()
        base = base.substringBefore('#').substringBefore('?')
        if (base.endsWith("/indice.txt", ignoreCase = true)) {
            base = base.dropLast("indice.txt".length)
        }
        if (!base.endsWith("/")) base += "/"
        return base
    }

    fun importar(link: String): ResultadoImportacao {
        val base = normalizarBase(link)
        val connIndice = Http.abrirStream(base + "indice.txt")
        val indice = try {
            Night1Parser.parseIndice(
                InputStreamReader(connIndice.inputStream, Charsets.UTF_8),
            )
        } finally {
            connIndice.disconnect()
        }
        val canais = mutableListOf<Canal>()
        val connCanais = Http.abrirStream(base + "canais.txt")
        try {
            Night1Parser.parseCanais(
                InputStreamReader(connCanais.inputStream, Charsets.UTF_8),
            ) { canais += it }
        } finally {
            connCanais.disconnect()
        }
        check(canais.isNotEmpty()) { "nenhum canal no canais.txt" }
        return ResultadoImportacao(canais, indice.versao)
    }
}
