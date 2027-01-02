package br.night.proto.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

/**
 * Importação de lista externa (M3U e Xtream, 2027-01-02).
 * Parser em fluxo, classificação sem inventar categoria,
 * duplicado com URL diferente vira reserva, URL igual
 * descarta, ambíguo fica separado. Credencial de link/painel
 * nunca entra em mensagem, log ou tela — só no próprio link
 * guardado no aparelho.
 */
data class ItemExterno(
    /** canais | filmes | series */
    val tipo: String,
    val nome: String,
    val categoria: String,
    val logo: String? = null,
    val epgId: String? = null,
    val ano: Int? = null,
    val sinopse: String? = null,
    val temporada: Int? = null,
    val episodio: Int? = null,
    val fonte: Fonte,
)

data class CabecalhoM3u(val epgUrl: String? = null)

object M3uParser {

    private val EPISODIO = Regex(
        "(?i)\\bS(\\d{1,2})\\s*E(\\d{1,3})\\b|\\b(\\d{1,2})x(\\d{1,3})\\b",
    )
    private val ANO = Regex("\\((19\\d{2}|20\\d{2})\\)\\s*$")

    /**
     * Lê em fluxo emitindo item a item. [tipos] desligado não
     * emite. Devolve o cabeçalho (EPG declarado).
     */
    fun parse(
        entrada: InputStream,
        tipos: Set<String>,
        conferir: () -> Unit = {},
        emitir: (ItemExterno) -> Unit,
    ): CabecalhoM3u {
        val bruto = entrada.buffered()
        bruto.mark(2)
        val b1 = bruto.read(); val b2 = bruto.read()
        bruto.reset()
        val fluxo: InputStream =
            if (b1 == 0x1f && b2 == 0x8b) GZIPInputStream(bruto) else bruto
        var epgUrl: String? = null
        var pendente: Pendente? = null
        var referer: String? = null
        var agente: String? = null
        var lidas = 0
        lerLinhas(fluxo) { linhaBruta ->
            if (++lidas % 2000 == 0) conferir()
            val linha = linhaBruta.trim().trimStart('\uFEFF')
            when {
                linha.isEmpty() -> Unit
                linha.startsWith("#EXTM3U", true) -> {
                    val attrs = atributos(linha)
                    epgUrl = attrs["url-tvg"] ?: attrs["x-tvg-url"]
                        ?: attrs["tvg-url"] ?: epgUrl
                }
                linha.startsWith("#EXTINF", true) -> {
                    pendente = Pendente(linha)
                    referer = null; agente = null
                }
                linha.startsWith("#EXTVLCOPT", true) ||
                    linha.startsWith("#KODIPROP", true) -> {
                    val resto = linha.substringAfter(':', "")
                    val chave = resto.substringBefore('=').trim().lowercase()
                    val valor = resto.substringAfter('=', "").trim()
                    when {
                        chave.contains("referer") || chave.contains("referrer") ->
                            referer = valor.takeIf { it.isNotEmpty() }
                        chave.contains("user-agent") || chave == "http-user-agent" ->
                            agente = valor.takeIf { it.isNotEmpty() }
                    }
                }
                linha.startsWith("#") -> Unit
                else -> {
                    val item = montar(pendente, linha, referer, agente)
                    pendente = null; referer = null; agente = null
                    if (item != null && item.tipo in tipos) emitir(item)
                }
            }
        }
        return CabecalhoM3u(epgUrl)
    }

    /** UTF-8 com reserva: byte inválido não derruba a lista. */
    private fun lerLinhas(entrada: InputStream, emitir: (String) -> Unit) {
        val leitor = BufferedReader(
            InputStreamReader(entrada, Charsets.UTF_8), 64 * 1024,
        )
        while (true) {
            val linha = leitor.readLine() ?: break
            emitir(linha)
        }
    }

    private class Pendente(linha: String) {
        val atributos: Map<String, String> = atributos(linha)
        val nome: String = linha.substringAfterLast(',')
            .trim().ifBlank { atributos["tvg-name"].orEmpty() }
    }

    fun atributos(linha: String): Map<String, String> {
        val saida = mutableMapOf<String, String>()
        var i = 0
        while (i < linha.length) {
            val igual = linha.indexOf('=', i)
            if (igual < 0) break
            val chave = linha.substring(i, igual).trim()
                .substringAfterLast(' ').substringAfterLast(':')
                .lowercase()
            var j = igual + 1
            val valor: String
            if (j < linha.length && linha[j] == '"') {
                val fim = linha.indexOf('"', j + 1)
                if (fim < 0) break
                valor = linha.substring(j + 1, fim)
                j = fim + 1
            } else {
                var fim = j
                while (fim < linha.length && !linha[fim].isWhitespace() &&
                    linha[fim] != ','
                ) fim++
                valor = linha.substring(j, fim)
                j = fim
            }
            if (chave.isNotEmpty() && valor.isNotEmpty()) {
                saida[chave] = valor.trim()
            }
            i = j
        }
        return saida
    }

    private fun montar(
        pendente: Pendente?,
        endereco: String,
        referer: String?,
        agente: String?,
    ): ItemExterno? {
        val url = endereco.trim()
        if (!url.contains("://")) return null
        val attrs = pendente?.atributos.orEmpty()
        var nome = pendente?.nome?.takeIf { it.isNotBlank() }
            ?: attrs["tvg-name"]?.takeIf { it.isNotBlank() }
            ?: nomeDoEndereco(url)
        var categoria = attrs["group-title"]?.trim().orEmpty()
        val adulto = categoriaAdulto(categoria) || categoriaAdulto(nome)
        if (adulto) categoria = "Adulto +18"

        val ep = EPISODIO.find(nome)
        val grupoNorm = normalizarTexto(categoria)
        val tipo = when {
            ep != null -> TiposLista.SERIES
            grupoNorm.contains("serie") || grupoNorm.contains("temporada") ->
                TiposLista.SERIES
            grupoNorm.contains("filme") || grupoNorm.contains("movie") ||
                grupoNorm.contains("vod") || grupoNorm.contains("cinema") ->
                TiposLista.FILMES
            ehArquivoVideo(url) && attrs["tvg-id"].isNullOrBlank() &&
                !grupoNorm.contains("canal") && !grupoNorm.contains("tv") ->
                TiposLista.FILMES
            else -> TiposLista.CANAIS
        }
        var temporada: Int? = null
        var episodio: Int? = null
        if (tipo == TiposLista.SERIES && ep != null) {
            temporada = (ep.groupValues[1].ifEmpty { ep.groupValues[3] })
                .toIntOrNull()
            episodio = (ep.groupValues[2].ifEmpty { ep.groupValues[4] })
                .toIntOrNull()
            nome = nome.removeRange(ep.range)
                .trim().trim('-', '–', ':', ' ').ifBlank { nome }
        }
        var ano: Int? = null
        ANO.find(nome)?.let { m ->
            ano = m.groupValues[1].toIntOrNull()
            nome = nome.removeRange(m.range).trim().ifBlank { nome }
        }
        return ItemExterno(
            tipo = tipo,
            nome = nome,
            categoria = categoria,
            logo = attrs["tvg-logo"]?.takeIf { it.startsWith("http") },
            epgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() },
            ano = ano,
            temporada = temporada,
            episodio = episodio,
            fonte = Fonte(
                endereco = url,
                rotulo = if (attrs["radio"] == "true") "Rádio" else null,
                referer = referer ?: attrs["http-referrer"],
                agente = agente ?: attrs["http-user-agent"],
            ),
        )
    }

    fun categoriaAdulto(texto: String): Boolean {
        val n = normalizarTexto(texto)
        return n.contains("adulto") || n.contains("+18") ||
            n.contains("xxx") || n.contains("porn")
    }

    private fun ehArquivoVideo(url: String): Boolean {
        val caminho = url.substringBefore('?').lowercase()
        return caminho.endsWith(".mp4") || caminho.endsWith(".mkv") ||
            caminho.endsWith(".avi") || caminho.endsWith(".mov")
    }

    private fun nomeDoEndereco(url: String): String {
        val trecho = url.substringBefore('?').trimEnd('/')
            .substringAfterLast('/')
            .substringBeforeLast('.')
        return runCatching {
            URLDecoder.decode(trecho, "UTF-8")
        }.getOrDefault(trecho).replace('-', ' ').replace('_', ' ')
            .trim().ifBlank { "Sem nome" }
    }
}

/**
 * Agrupa duplicados: mesmo tipo+nome normalizado+categoria
 * (+ano/temporada/episódio) com URL diferente vira reserva;
 * URL igual descarta. Nome igual em categoria diferente é
 * ambíguo e fica separado.
 */
class AgrupadorExterno {
    data class Grupo(
        val primeiro: ItemExterno,
        val fontes: MutableList<Fonte> = mutableListOf(),
    )

    private val grupos = LinkedHashMap<String, Grupo>()
    private val urlsVistas = mutableSetOf<String>()

    fun adicionar(item: ItemExterno) {
        if (!urlsVistas.add(item.fonte.endereco)) return
        val chave = listOf(
            item.tipo,
            normalizarTexto(item.nome),
            normalizarTexto(item.categoria),
            item.ano?.toString().orEmpty(),
            item.temporada?.toString().orEmpty(),
            item.episodio?.toString().orEmpty(),
        ).joinToString("|")
        val grupo = grupos.getOrPut(chave) { Grupo(item) }
        grupo.fontes += item.fonte
    }

    fun grupos(): List<Grupo> = grupos.values.toList()
    fun total(tipo: String): Int =
        grupos.values.count { it.primeiro.tipo == tipo }
}

// ---------- Xtream ----------

data class ContaXtream(
    val ativa: Boolean,
    val vencimentoEpochSeg: Long?,
    val conexoesAtivas: Int?,
    val conexoesMaximas: Int?,
) {
    fun frase(): String {
        val partes = mutableListOf<String>()
        vencimentoEpochSeg?.takeIf { it > 0 }?.let { seg ->
            val data = java.text.SimpleDateFormat(
                "dd/MM/yyyy", java.util.Locale("pt", "BR"),
            ).format(java.util.Date(seg * 1000))
            partes += "vence em $data"
        }
        if (conexoesAtivas != null && conexoesMaximas != null) {
            partes += "$conexoesAtivas de $conexoesMaximas conexões em uso"
        }
        return partes.joinToString(" · ")
    }
}

data class CredencialXtream(
    val servidor: String,
    val usuario: String,
    val senha: String,
) {
    fun api(acao: String? = null, extras: Map<String, String> = emptyMap()): String {
        val base = servidor.trimEnd('/') +
            "/player_api.php?username=" + codificar(usuario) +
            "&password=" + codificar(senha)
        val resto = (listOfNotNull(acao?.let { "action=$it" }) +
            extras.map { "${it.key}=${codificar(it.value)}" })
            .joinToString("&")
        return if (resto.isEmpty()) base else "$base&$resto"
    }

    fun reproducao(tipo: String, id: String, extensao: String): String =
        servidor.trimEnd('/') + "/$tipo/" + codificar(usuario) + "/" +
            codificar(senha) + "/$id.$extensao"

    fun epgXmltv(): String = servidor.trimEnd('/') +
        "/xmltv.php?username=" + codificar(usuario) +
        "&password=" + codificar(senha)

    private fun codificar(v: String): String =
        URLEncoder.encode(v, "UTF-8").replace("+", "%20")
}

fun montarLinkXtream(
    servidor: String,
    usuario: String,
    senha: String,
): String {
    val base = normalizarLinkLista(servidor).trimEnd('/')
    return base + "/get.php?username=" +
        URLEncoder.encode(usuario.trim(), "UTF-8").replace("+", "%20") +
        "&password=" +
        URLEncoder.encode(senha.trim(), "UTF-8").replace("+", "%20") +
        "&type=m3u_plus&output=ts"
}

/** Extrai servidor/usuário/senha do link, sem mostrar nada. */
fun credencialXtreamDoLink(link: String): CredencialXtream? {
    val url = runCatching { URL(normalizarLinkLista(link)) }.getOrNull()
        ?: return null
    val params = url.query.orEmpty().split('&').mapNotNull { par ->
        val eq = par.indexOf('=')
        if (eq < 0) null else {
            par.substring(0, eq).lowercase() to runCatching {
                URLDecoder.decode(par.substring(eq + 1), "UTF-8")
            }.getOrDefault(par.substring(eq + 1))
        }
    }.toMap()
    val usuario = params["username"]?.takeIf { it.isNotEmpty() } ?: return null
    val senha = params["password"]?.takeIf { it.isNotEmpty() } ?: return null
    val caminho = url.path.orEmpty()
    val pasta = caminho.substringBeforeLast('/', "")
    val servidor = url.protocol + "://" + url.authority + pasta
    return CredencialXtream(servidor, usuario, senha)
}

object XtreamParser {

    fun conta(json: String): ContaXtream {
        val raiz = JSONObject(json)
        val info = raiz.optJSONObject("user_info")
            ?: throw FalhaDetectorException(
                "O painel não reconheceu o login. Confira usuário " +
                    "e senha; nada foi apagado.",
            )
        val auth = info.optInt("auth", 0)
        val status = info.optString("status").lowercase()
        if (auth == 0) {
            throw FalhaDetectorException(
                "Login recusado pelo painel. Confira usuário e " +
                    "senha; nada foi apagado.",
            )
        }
        val vencimento = info.optString("exp_date").toLongOrNull()
        val vencida = status.contains("expired") ||
            (vencimento != null && vencimento > 0 &&
                vencimento * 1000 < System.currentTimeMillis())
        if (vencida) {
            throw FalhaDetectorException(
                "A conta do painel está vencida. Renove com o " +
                    "provedor e tente de novo; nada foi apagado.",
            )
        }
        return ContaXtream(
            ativa = true,
            vencimentoEpochSeg = vencimento,
            conexoesAtivas = info.optString("active_cons").toIntOrNull(),
            conexoesMaximas = info.optString("max_connections").toIntOrNull(),
        )
    }

    fun categorias(json: String): Map<String, String> {
        val arr = JSONArray(json)
        val saida = mutableMapOf<String, String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("category_id")
            val nome = o.optString("category_name").trim()
            if (id.isNotEmpty() && nome.isNotEmpty()) saida[id] = nome
        }
        return saida
    }

    fun aoVivo(
        json: String,
        categorias: Map<String, String>,
        cred: CredencialXtream,
        emitir: (ItemExterno) -> Unit,
    ) {
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("stream_id")
            val nome = o.optString("name").trim()
            if (id.isEmpty() || nome.isEmpty()) continue
            var categoria = categorias[o.optString("category_id")].orEmpty()
            if (M3uParser.categoriaAdulto(categoria) ||
                o.optInt("is_adult", 0) == 1
            ) categoria = "Adulto +18"
            emitir(
                ItemExterno(
                    tipo = TiposLista.CANAIS,
                    nome = nome,
                    categoria = categoria,
                    logo = o.optString("stream_icon")
                        .takeIf { it.startsWith("http") },
                    epgId = o.optString("epg_channel_id")
                        .takeIf { it.isNotBlank() },
                    fonte = Fonte(
                        endereco = cred.reproducao("live", id, "m3u8"),
                    ),
                ),
            )
        }
    }

    fun filmes(
        json: String,
        categorias: Map<String, String>,
        cred: CredencialXtream,
        emitir: (ItemExterno) -> Unit,
    ) {
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("stream_id")
            val nome = o.optString("name").trim()
            if (id.isEmpty() || nome.isEmpty()) continue
            var categoria = categorias[o.optString("category_id")].orEmpty()
            if (M3uParser.categoriaAdulto(categoria) ||
                o.optInt("is_adult", 0) == 1
            ) categoria = "Adulto +18"
            val ext = o.optString("container_extension")
                .takeIf { it.isNotBlank() } ?: "mp4"
            emitir(
                ItemExterno(
                    tipo = TiposLista.FILMES,
                    nome = nome,
                    categoria = categoria,
                    logo = o.optString("stream_icon")
                        .takeIf { it.startsWith("http") },
                    sinopse = o.optString("plot").trim()
                        .takeIf { it.isNotEmpty() },
                    fonte = Fonte(
                        endereco = cred.reproducao("movie", id, ext),
                    ),
                ),
            )
        }
    }

    /** Séries sem episódios: episódio busca sob demanda. */
    fun series(
        json: String,
        categorias: Map<String, String>,
        emitir: (ItemExterno) -> Unit,
    ) {
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("series_id")
            val nome = o.optString("name").trim()
            if (id.isEmpty() || nome.isEmpty()) continue
            var categoria = categorias[o.optString("category_id")].orEmpty()
            if (M3uParser.categoriaAdulto(categoria)) {
                categoria = "Adulto +18"
            }
            emitir(
                ItemExterno(
                    tipo = TiposLista.SERIES,
                    nome = nome,
                    categoria = categoria,
                    logo = o.optString("cover")
                        .takeIf { it.startsWith("http") },
                    sinopse = o.optString("plot").trim()
                        .takeIf { it.isNotEmpty() },
                    fonte = Fonte(endereco = "xtreamserie://$id"),
                ),
            )
        }
    }

    /** Episódios de uma série (get_series_info), sob demanda. */
    fun episodiosSerie(
        json: String,
        cred: CredencialXtream,
    ): List<EpisodioFonte> {
        val raiz = JSONObject(json)
        val temporadas = raiz.optJSONObject("episodes") ?: return emptyList()
        val saida = mutableListOf<EpisodioFonte>()
        val chaves = temporadas.keys()
        while (chaves.hasNext()) {
            val chave = chaves.next()
            val arr = temporadas.optJSONArray(chave) ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                val temporada = o.optInt("season", chave.toIntOrNull() ?: 1)
                val episodio = o.optInt("episode_num", i + 1)
                val ext = o.optString("container_extension")
                    .takeIf { it.isNotBlank() } ?: "mp4"
                saida += EpisodioFonte(
                    temporada, episodio,
                    Fonte(endereco = cred.reproducao("series", id, ext)),
                )
            }
        }
        return saida.sortedWith(
            compareBy({ it.temporada }, { it.episodio }),
        )
    }
}

/** Frase de erro externa sem host/credencial. */
fun fraseErroExterna(etapa: String, erro: Throwable): String {
    if (erro is FalhaDetectorException) return erro.frase
    val msg = erro.message.orEmpty()
    val causa = when {
        msg.startsWith("HTTP 401") || msg.startsWith("HTTP 403") ->
            "login recusado pelo servidor"
        msg.startsWith("HTTP ") ->
            "o servidor respondeu ${msg.removePrefix("HTTP ")}"
        msg.contains("timeout", true) -> "a rede demorou demais"
        erro is java.net.UnknownHostException -> "sem conexão com a internet"
        erro is javax.net.ssl.SSLException -> "conexão segura recusada"
        else -> "a conexão caiu no meio"
    }
    return "Não consegui importar em $etapa: $causa. " +
        "Confira a lista e tente de novo; nada foi apagado."
}
