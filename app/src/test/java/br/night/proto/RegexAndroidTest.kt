package br.night.proto

import br.night.proto.data.MotorReceita
import br.night.proto.data.Receita
import br.night.proto.data.RespostaReceita
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regressão provada no aparelho (v0.2.5, print do o usuário): a regex
 * de placeholder {nome} tinha a chave de fechamento solta. O motor
 * JVM destes testes aceita; o ICU do Android rejeita com
 * PatternSyntaxException — derrubava play e Testar fontes em todos
 * os títulos. Teste JVM NÃO prova sintaxe Android: por isso a
 * substituição de variáveis e os tokens de caminho JSON viraram
 * varredura manual sem regex, e os padrões que restam foram
 * conferidos fora da JVM, no ICU (ver RELATORIO.md da v0.2.6).
 */
class RegexAndroidTest {

    @Test
    fun `placeholder valido e reconhecido por varredura manual`() {
        assertEquals("id", MotorReceita.nomePlaceholderEm("{id}", 0))
        assertEquals("audioFinal", MotorReceita.nomePlaceholderEm("x{audioFinal}y", 1))
        assertEquals("a1_b", MotorReceita.nomePlaceholderEm("{a1_b}", 0))
        // Chave que não forma placeholder válido é texto comum.
        assertNull(MotorReceita.nomePlaceholderEm("{1id}", 0))
        assertNull(MotorReceita.nomePlaceholderEm("{id", 0))
        assertNull(MotorReceita.nomePlaceholderEm("{}", 0))
        assertNull(MotorReceita.nomePlaceholderEm("{ id}", 0))
        assertNull(MotorReceita.nomePlaceholderEm("id}", 0))
    }

    @Test
    fun `placeholder unico so quando e o modelo inteiro`() {
        assertTrue(MotorReceita.ehPlaceholderUnico("{resultado}"))
        assertFalse(MotorReceita.ehPlaceholderUnico("https://exemplo.invalid/{id}"))
        assertFalse(MotorReceita.ehPlaceholderUnico("{id}.json"))
        assertFalse(MotorReceita.ehPlaceholderUnico(""))
    }

    @Test
    fun `tokens de caminho json sem regex`() {
        assertEquals(
            listOf("streams" to "", "" to "*", "url" to ""),
            MotorReceita.tokensCaminhoJson("$.streams[*].url"),
        )
        assertEquals(
            listOf("data" to "", "" to "0", "proxyHeaders" to ""),
            MotorReceita.tokensCaminhoJson("$.data[0].proxyHeaders"),
        )
        assertEquals(emptyList<Pair<String, String>>(), MotorReceita.tokensCaminhoJson("$"))
    }

    @Test
    fun `rota substitui variaveis no modelo e no cabecalho`() {
        val receita = Receita.parse(
            """
            {
              "astro": "Teste", "esquema": "teste", "versao": 1,
              "idRegex": "^(\\d+)$",
              "idVariaveis": ["codigo"],
              "dominios": ["exemplo.invalid"],
              "variaveis": {
                "audioFinal": {"primeiraDe": ["audio"], "padrao": "dub"}
              },
              "cabecalhosPlay": {"Referer": "{origem}/"},
              "cacheSegundos": 0,
              "rotas": [{"passos": [{
                "nome": "buscar",
                "modelo": "https://exemplo.invalid/{codigo}/{audioFinal}",
                "guardarOrigemEm": "origem",
                "extrair": {"resultado": {"tipo": "regex",
                  "padrao": "(https://cdn\\.exemplo\\.invalid/[^\" ]+)"}}
              }]}]
            }
            """.trimIndent(),
        )
        val pedidos = mutableListOf<String>()
        val motor = MotorReceita(transportar = { pedido ->
            pedidos += pedido.endereco
            RespostaReceita(200, "\"https://cdn.exemplo.invalid/v.m3u8\"")
        })
        val resolucao = motor.resolver(receita, "42", mapOf("audio" to "leg"))
        assertEquals(listOf("https://exemplo.invalid/42/leg"), pedidos)
        assertEquals("https://cdn.exemplo.invalid/v.m3u8", resolucao.endereco)
        assertEquals("https://exemplo.invalid/", resolucao.cabecalhosPlay["Referer"])
    }

    @Test
    fun `padroes das receitas compilam e nao tem chave solta`() {
        // Compilar na JVM não prova o ICU do Android; este teste trava
        // a família do defeito: chave de fechamento solta fora de
        // quantificador {n} / {n,} / {n,m} e colchete solto.
        val pasta = listOf(
            File("src/main/assets/receitas"),
            File("app/src/main/assets/receitas"),
        ).first { it.isDirectory }
        val padroes = mutableSetOf<String>()
        fun coletar(valor: Any?) {
            when (valor) {
                is org.json.JSONObject -> {
                    val chaves = valor.keys()
                    while (chaves.hasNext()) {
                        val chave = chaves.next()
                        val item = valor.opt(chave)
                        if (chave in setOf("idRegex", "padrao", "secaoPadrao") &&
                            item is String && item.isNotEmpty()
                        ) {
                            padroes += item
                        }
                        coletar(item)
                    }
                }
                is org.json.JSONArray -> for (i in 0 until valor.length()) {
                    coletar(valor.opt(i))
                }
            }
        }
        pasta.listFiles { f -> f.extension == "json" }.orEmpty()
            .forEach { coletar(org.json.JSONObject(it.readText())) }
        assertTrue("nenhum padrão coletado", padroes.isNotEmpty())
        for (padrao in padroes) {
            Regex(padrao) // compila na JVM; ICU conferido fora (relatório)
            assertFalse("chave solta em padrão de receita", temChaveOuColcheteSolto(padrao))
        }
        // E o padrão culpado original é detectado pela trava.
        assertTrue(temChaveOuColcheteSolto("\\{([a-zA-Z][a-zA-Z0-9_]*)}"))
        assertFalse(temChaveOuColcheteSolto("idS=\"([0-9A-Fa-f]{32,})\""))
    }

    private fun temChaveOuColcheteSolto(padrao: String): Boolean {
        var i = 0
        var emClasse = false
        while (i < padrao.length) {
            val c = padrao[i]
            when {
                c == '\\' -> i += 2
                emClasse -> {
                    if (c == ']') emClasse = false
                    i++
                }
                c == '[' -> {
                    emClasse = true
                    i++
                }
                c == '{' -> {
                    // Quantificador {n}, {n,} ou {n,m} é válido; o
                    // resto é chave solta.
                    val fecha = padrao.indexOf('}', i)
                    val dentro = if (fecha > i) padrao.substring(i + 1, fecha) else ""
                    if (dentro.matches(Regex("\\d+(,\\d*)?"))) {
                        i = fecha + 1
                    } else {
                        return true
                    }
                }
                c == '}' || c == ']' -> return true
                else -> i++
            }
        }
        return false
    }
}
