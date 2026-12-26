package br.night.proto

import br.night.proto.data.Importador
import br.night.proto.data.Night1Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class Night1ParserTest {

    @Test
    fun `parseia blocos com reserva logo e extras`() {
        val texto = """
            @canal
            nome: Canal Um
            categoria: Notícias
            logo: https://exemplo.invalid/logo.png
            epg: canal-um
            fonte: https://exemplo.invalid/um.m3u8
            fonte: https://exemplo.invalid/dois.m3u8 | HD | referer=https://exemplo.invalid/ | agente=AgenteTeste
            @fim

            @canal
            nome: Canal Dois
            categoria: Esportes
            fonte: rigelteste://123
            @fim
        """.trimIndent()
        val canais = mutableListOf<br.night.proto.data.Canal>()
        val total = Night1Parser.parseCanais(StringReader(texto)) { canais += it }
        assertEquals(2, total)
        assertEquals("Canal Um", canais[0].nome)
        assertEquals("Notícias", canais[0].categoria)
        assertEquals(2, canais[0].fontes.size)
        assertEquals("Direto", canais[0].fontes[0].astro)
        assertEquals("HD", canais[0].fontes[1].rotulo)
        assertEquals("https://exemplo.invalid/", canais[0].fontes[1].referer)
        assertEquals("AgenteTeste", canais[0].fontes[1].agente)
        assertNull(canais[1].logo)
        // Esquema desconhecido nunca vaza o nome na tela.
        assertEquals("Fonte", canais[1].fontes[0].astro)
    }

    @Test
    fun `bloco sem fim e sem nome sao tratados`() {
        val texto = """
            @canal
            categoria: Sem nome
            fonte: https://exemplo.invalid/x.m3u8
            @fim
            @canal
            nome: Sem Fecho
            fonte: https://exemplo.invalid/y.m3u8
        """.trimIndent()
        val canais = mutableListOf<br.night.proto.data.Canal>()
        Night1Parser.parseCanais(StringReader(texto)) { canais += it }
        assertEquals(1, canais.size)
        assertEquals("Sem Fecho", canais[0].nome)
    }

    @Test
    fun `indice exige formato night1`() {
        val indice = Night1Parser.parseIndice(
            StringReader("formato: night1\nversao: 2026-12-20\ncanais: 2268\n"),
        )
        assertEquals("2026-12-20", indice.versao)
        assertEquals(2268, indice.canaisDeclarados)
        var falhou = false
        try {
            Night1Parser.parseIndice(StringReader("formato: outro\n"))
        } catch (e: IllegalArgumentException) {
            falhou = true
        }
        assertTrue(falhou)
    }

    @Test
    fun `normaliza base do link`() {
        assertEquals(
            "https://exemplo.invalid/lista/",
            Importador.normalizarBase("https://exemplo.invalid/lista"),
        )
        assertEquals(
            "https://exemplo.invalid/lista/",
            Importador.normalizarBase("https://exemplo.invalid/lista/indice.txt?x=1"),
        )
    }

    @Test
    fun `chave clearkey so aceita hex valido`() {
        val boa = Night1Parser.parseFonte(
            "https://exemplo.invalid/a.mpd | chave=" +
                "0123456789abcdef0123456789abcdef:fedcba9876543210fedcba9876543210",
        )
        assertTrue(boa?.chave != null)
        val ruim = Night1Parser.parseFonte("https://exemplo.invalid/a.mpd | chave=xyz")
        assertNull(ruim?.chave)
    }
}
