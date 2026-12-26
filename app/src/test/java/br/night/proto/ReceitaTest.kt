package br.night.proto

import br.night.proto.data.MotorReceita
import br.night.proto.data.Receita
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceitaTest {

    private val jsonReceita = """
        {
          "astro": "Rigel",
          "esquema": "teste",
          "versao": 1,
          "idRegex": "^[0-9]+$",
          "dominios": ["exemplo.invalid"],
          "pedido": {
            "metodo": "GET",
            "modelo": "https://exemplo.invalid/stream/tv/fixo-{id}.json",
            "cabecalhos": {"User-Agent": "Teste"},
            "timeoutMs": 10000
          },
          "extracao": {"tipo": "primeiro-http", "caminho": "$.streams[*].url"},
          "cabecalhosPlay": {},
          "cacheSegundos": 0
        }
    """.trimIndent()

    @Test
    fun `parseia e monta endereco validando id e dominio`() {
        val receita = Receita.parse(jsonReceita)
        assertEquals("Rigel", receita.astro)
        assertEquals(
            "https://exemplo.invalid/stream/tv/fixo-42.json",
            receita.montarEndereco("42"),
        )
        var falhou = false
        try {
            receita.montarEndereco("../42")
        } catch (e: IllegalArgumentException) {
            falhou = true
        }
        assertTrue(falhou)
    }

    @Test
    fun `modelo fora dos dominios declarados e recusado`() {
        val adulterada = jsonReceita.replace("exemplo.invalid/stream", "outro.invalid/stream")
        var falhou = false
        try {
            Receita.parse(adulterada)
        } catch (e: IllegalArgumentException) {
            falhou = true
        }
        assertTrue(falhou)
    }

    @Test
    fun `motor extrai primeira url http ignorando item externo`() {
        val receita = Receita.parse(jsonReceita)
        val motor = MotorReceita(buscar = { endereco, cabecalhos, _ ->
            assertEquals("https://exemplo.invalid/stream/tv/fixo-7.json", endereco)
            assertEquals("Teste", cabecalhos["User-Agent"])
            """{"streams":[{"externalUrl":"https://exemplo.invalid/pagina"},
                          {"url":"https://cdn.exemplo.invalid/a.m3u8"}]}"""
        })
        val resolucao = motor.resolver(receita, "7")
        assertEquals("https://cdn.exemplo.invalid/a.m3u8", resolucao.endereco)
    }

    @Test
    fun `extracao regex e hash`() {
        val receita = Receita.parse(
            jsonReceita
                .replace(
                    "\"extracao\": {\"tipo\": \"primeiro-http\", \"caminho\": \"$.streams[*].url\"}",
                    "\"extracao\": {\"tipo\": \"regex\", \"padrao\": \"\\\"url\\\":\\\"(https:[^\\\"]+)\\\"\"}",
                ),
        )
        val motor = MotorReceita(buscar = { _, _, _ ->
            """{"url":"https://cdn.exemplo.invalid/b.m3u8"}"""
        })
        assertEquals(
            "https://cdn.exemplo.invalid/b.m3u8",
            motor.resolver(receita, "9").endereco,
        )
        val hash = Receita.sha256(jsonReceita)
        assertTrue(Receita.conferirHash(jsonReceita, hash))
        assertFalse(Receita.conferirHash(jsonReceita + " ", hash))
    }
}
