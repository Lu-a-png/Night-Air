package br.night.proto

import br.night.proto.data.ArmazemResolvedores
import br.night.proto.data.Fonte
import br.night.proto.data.Night1Parser
import br.night.proto.data.Receita
import br.night.proto.data.normalizarEnderecoIndiceResolvedores
import br.night.proto.data.parseIndiceResolvedores
import br.night.proto.data.resolverEnderecoResolvedores
import br.night.proto.data.sha256Hex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.StringReader
import java.nio.file.Files

/**
 * Resolvedores baixáveis (Fase 1): parser do índice, só baixa o
 * mudado, troca atômica, piso embutido, motorMinimo, restaurar,
 * endereço padrão vazio, linha da lista sobrescrevendo o padrão e
 * atualização sem sync de lista. Rede é falsa e contada: nenhum
 * teste toca endereço de verdade.
 */
class ResolvedoresTest {

    private fun receitaJson(
        astro: String = "Capela",
        esquema: String = "teste",
        versao: Int = 2,
        motorMinimo: Int? = null,
    ): String {
        val motor = motorMinimo?.let { ", \"motorMinimo\": $it" } ?: ""
        return """
        {
          "astro": "$astro",
          "esquema": "$esquema",
          "versao": $versao$motor,
          "idRegex": "^[0-9]+$",
          "dominios": ["exemplo.invalid"],
          "pedido": {"modelo": "https://exemplo.invalid/{id}.json"},
          "extracao": {"tipo": "regex", "padrao": "(https://[^\\\"]+)"},
          "cacheSegundos": 0
        }
        """.trimIndent()
    }

    private fun indice(
        vararg fontes: Triple<String, String, String>,
        versao: String = "2026-12-27",
    ): String = buildString {
        appendLine("formato: resolvedores1")
        appendLine("versao: $versao")
        appendLine("chave-futura: ignorada")
        for ((astro, esquemaVersao, json) in fontes) {
            val (esquema, versaoFonte) = esquemaVersao.split(":")
            appendLine(
                "fonte: $astro | esquema=$esquema | versao=$versaoFonte | " +
                    "arquivo=$esquema.json | " +
                    "sha256=${sha256Hex(json.toByteArray(Charsets.UTF_8))}",
            )
        }
    }

    /** Rede falsa: mapa endereço -> bytes, contando cada download. */
    private class RedeFalsa {
        val arquivos = mutableMapOf<String, ByteArray>()
        val pedidos = mutableListOf<String>()
        fun baixar(endereco: String): ByteArray {
            pedidos += endereco
            return arquivos[endereco]
                ?: throw java.io.IOException("HTTP 404")
        }
        fun publicar(base: String, indiceTexto: String, vararg receitas: Pair<String, String>) {
            arquivos[base + "indice.txt"] = indiceTexto.toByteArray(Charsets.UTF_8)
            for ((nome, json) in receitas) {
                arquivos[base + nome] = json.toByteArray(Charsets.UTF_8)
            }
        }
    }

    private fun pastaTemp(): File =
        Files.createTempDirectory("resolvedores-teste").toFile()

    private fun embutida(versao: Int = 1): Map<String, Receita> =
        mapOf("teste" to Receita.parse(receitaJson(versao = versao)))

    @Test
    fun `parser do indice le fontes e ignora chave desconhecida`() {
        val json = receitaJson()
        val indice = parseIndiceResolvedores(
            indice(Triple("Capela", "teste:2", json)),
        )
        assertEquals("2026-12-27", indice.versao)
        assertEquals(1, indice.fontes.size)
        assertEquals("Capela", indice.fontes[0].astro)
        assertEquals("teste", indice.fontes[0].esquema)
        assertEquals(2, indice.fontes[0].versao)
        assertEquals("teste.json", indice.fontes[0].arquivo)
        assertEquals(sha256Hex(json.toByteArray(Charsets.UTF_8)), indice.fontes[0].sha256)
    }

    @Test
    fun `indice sem formato resolvedores1 e recusado`() {
        var falhou = false
        try {
            parseIndiceResolvedores("formato: night1\nversao: 1\n")
        } catch (e: IllegalArgumentException) {
            falhou = true
        }
        assertTrue(falhou)
    }

    @Test
    fun `linha resolvedores no indice da lista e chave desconhecida ignorada`() {
        val comLinha = Night1Parser.parseIndice(
            StringReader(
                "formato: night1\nversao: 1\ncanais: 10\n" +
                    "resolvedores: resolvedores/indice.txt\nfutura: x\n",
            ),
        )
        assertEquals("resolvedores/indice.txt", comLinha.resolvedores)
        val semLinha = Night1Parser.parseIndice(
            StringReader("formato: night1\nversao: 1\ncanais: 10\n"),
        )
        assertNull(semLinha.resolvedores)
    }

    @Test
    fun `endereco normaliza base pasta e indice direto`() {
        assertEquals(
            "https://exemplo.invalid/indice.txt",
            normalizarEnderecoIndiceResolvedores("https://exemplo.invalid"),
        )
        assertEquals(
            "https://exemplo.invalid/resolv/indice.txt",
            normalizarEnderecoIndiceResolvedores("https://exemplo.invalid/resolv/"),
        )
        assertEquals(
            "https://exemplo.invalid/resolv/indice.txt",
            normalizarEnderecoIndiceResolvedores("https://exemplo.invalid/resolv/indice.txt"),
        )
        assertEquals("", normalizarEnderecoIndiceResolvedores("  "))
    }

    @Test
    fun `linha da lista sobrescreve padrao e relativo resolve na base`() {
        // Relativo resolve contra a base da lista.
        assertEquals(
            "https://lista.exemplo.invalid/resolvedores/indice.txt",
            resolverEnderecoResolvedores(
                declaradoNaLista = "resolvedores/indice.txt",
                baseLista = "https://lista.exemplo.invalid/",
                padraoConfigurado = "https://padrao.exemplo.invalid",
            ),
        )
        // Absoluto vale como está (Pages separado apontado pela lista).
        assertEquals(
            "https://outro.exemplo.invalid/indice.txt",
            resolverEnderecoResolvedores(
                declaradoNaLista = "https://outro.exemplo.invalid",
                baseLista = "https://lista.exemplo.invalid/",
                padraoConfigurado = "https://padrao.exemplo.invalid",
            ),
        )
        // Sem linha, vale o padrão configurado.
        assertEquals(
            "https://padrao.exemplo.invalid/indice.txt",
            resolverEnderecoResolvedores(
                declaradoNaLista = null,
                baseLista = "https://lista.exemplo.invalid/",
                padraoConfigurado = "https://padrao.exemplo.invalid",
            ),
        )
        // Sem linha e sem padrão: nada a conferir.
        assertNull(
            resolverEnderecoResolvedores(null, "https://lista.exemplo.invalid/", ""),
        )
    }

    @Test
    fun `endereco padrao vazio nao quebra nem toca na rede`() {
        val rede = RedeFalsa()
        val armazem = ArmazemResolvedores(pastaTemp(), rede::baixar)
        val resultado = armazem.atualizar("padrao", "")
        assertTrue(resultado.semEndereco)
        assertTrue(rede.pedidos.isEmpty())
        assertEquals(1, armazem.mesclar(embutida())["teste"]?.versao)
    }

    @Test
    fun `atualiza sem sync de lista e so baixa o mudado`() {
        val rede = RedeFalsa()
        val base = "https://resolv.exemplo.invalid/"
        val v2 = receitaJson(versao = 2)
        rede.publicar(base, indice(Triple("Capela", "teste:2", v2)), "teste.json" to v2)
        val armazem = ArmazemResolvedores(pastaTemp(), rede::baixar)

        val primeira = armazem.atualizar("padrao", base + "indice.txt")
        assertEquals(listOf("Capela"), primeira.atualizadas)
        assertEquals(2, armazem.mesclar(embutida())["teste"]?.versao)
        assertEquals(2, rede.pedidos.size) // índice + receita

        // Segunda conferência, mesmo índice: só o índice baixa.
        val segunda = armazem.atualizar("padrao", base + "indice.txt")
        assertTrue(segunda.atualizadas.isEmpty())
        assertEquals(1, segunda.jaAtualizadas)
        assertEquals(3, rede.pedidos.size)

        // Versão nova publicada: baixa a receita mudada.
        val v3 = receitaJson(versao = 3)
        rede.publicar(base, indice(Triple("Capela", "teste:3", v3)), "teste.json" to v3)
        val terceira = armazem.atualizar("padrao", base + "indice.txt")
        assertEquals(listOf("Capela"), terceira.atualizadas)
        assertEquals(3, armazem.mesclar(embutida())["teste"]?.versao)
    }

    @Test
    fun `hash errado nao entra e mantem a atual`() {
        val rede = RedeFalsa()
        val base = "https://resolv.exemplo.invalid/"
        val v2 = receitaJson(versao = 2)
        // Índice promete o hash da v2, mas o arquivo servido é outro.
        rede.publicar(
            base, indice(Triple("Capela", "teste:2", v2)),
            "teste.json" to receitaJson(versao = 2, astro = "Outra"),
        )
        val armazem = ArmazemResolvedores(pastaTemp(), rede::baixar)
        val resultado = armazem.atualizar("padrao", base + "indice.txt")
        assertTrue(resultado.atualizadas.isEmpty())
        assertEquals(1, resultado.avisos.size)
        assertTrue(resultado.avisos[0].contains("Mantida a versão atual"))
        // Piso embutido continua em vigor e o aviso fica na tela.
        assertEquals(1, armazem.mesclar(embutida())["teste"]?.versao)
        val estado = armazem.estadoFontes(embutida()).single()
        assertFalse(estado.baixada)
        assertTrue(estado.aviso!!.contains("não confere"))
    }

    @Test
    fun `receita quebrada nao entra e mantem a atual`() {
        val rede = RedeFalsa()
        val base = "https://resolv.exemplo.invalid/"
        val quebrada = "{ isto nao e json"
        rede.publicar(
            base, indice(Triple("Capela", "teste:2", quebrada)),
            "teste.json" to quebrada,
        )
        val armazem = ArmazemResolvedores(pastaTemp(), rede::baixar)
        val resultado = armazem.atualizar("padrao", base + "indice.txt")
        assertTrue(resultado.atualizadas.isEmpty())
        assertTrue(resultado.avisos.single().contains("veio com erro"))
        assertEquals(1, armazem.mesclar(embutida())["teste"]?.versao)
    }

    @Test
    fun `baixada so substitui embutida com versao maior`() {
        val rede = RedeFalsa()
        val base = "https://resolv.exemplo.invalid/"
        val v2 = receitaJson(versao = 2)
        rede.publicar(base, indice(Triple("Capela", "teste:2", v2)), "teste.json" to v2)
        val armazem = ArmazemResolvedores(pastaTemp(), rede::baixar)
        armazem.atualizar("padrao", base + "indice.txt")
        // Embutida v1: baixada v2 vence.
        assertEquals(2, armazem.mesclar(embutida(versao = 1))["teste"]?.versao)
        // APK novo com embutida v2 (igual) ou v3 (maior): piso vence.
        assertEquals(2, armazem.mesclar(embutida(versao = 2))["teste"]?.versao)
        val estadoIgual = armazem.estadoFontes(embutida(versao = 2)).single()
        assertFalse(estadoIgual.baixada)
        assertEquals(3, armazem.mesclar(embutida(versao = 3))["teste"]?.versao)
    }

    @Test
    fun `motor minimo maior mantem anterior e avisa atualizar aplicativo`() {
        val rede = RedeFalsa()
        val base = "https://resolv.exemplo.invalid/"
        val v2 = receitaJson(versao = 2, motorMinimo = Receita.VERSAO_MOTOR + 1)
        rede.publicar(base, indice(Triple("Capela", "teste:2", v2)), "teste.json" to v2)
        val armazem = ArmazemResolvedores(pastaTemp(), rede::baixar)
        val resultado = armazem.atualizar("padrao", base + "indice.txt")
        assertTrue(resultado.atualizadas.isEmpty())
        assertTrue(resultado.avisos.single().contains("atualize o aplicativo"))
        assertEquals(1, armazem.mesclar(embutida())["teste"]?.versao)
        assertTrue(
            armazem.estadoFontes(embutida()).single().aviso!!
                .contains("atualize o aplicativo"),
        )
    }

    @Test
    fun `restaurar volta ao embutido e mantem endereco conhecido`() {
        val rede = RedeFalsa()
        val base = "https://resolv.exemplo.invalid/"
        val v2 = receitaJson(versao = 2)
        rede.publicar(base, indice(Triple("Capela", "teste:2", v2)), "teste.json" to v2)
        val armazem = ArmazemResolvedores(pastaTemp(), rede::baixar)
        armazem.atualizar("padrao", base + "indice.txt")
        assertEquals(2, armazem.mesclar(embutida())["teste"]?.versao)

        val restaurado = armazem.restaurar(embutida())
        assertEquals(1, restaurado["teste"]?.versao)
        assertFalse(armazem.estadoFontes(embutida()).single().baixada)
        // Endereço continua conhecido: atualizar baixa de novo.
        assertEquals(base + "indice.txt", armazem.enderecosConhecidos()["padrao"])
        armazem.atualizar("padrao", base + "indice.txt")
        assertEquals(2, armazem.mesclar(embutida())["teste"]?.versao)
    }

    @Test
    fun `esquema igual de origens diferentes maior versao vence empate ultima`() {
        val rede = RedeFalsa()
        var agora = 1_000L
        val armazem = ArmazemResolvedores(
            pastaTemp(), rede::baixar, relogioMs = { agora },
        )
        val baseA = "https://a.exemplo.invalid/"
        val baseB = "https://b.exemplo.invalid/"
        val v2a = receitaJson(versao = 2, astro = "Capela")
        val v3b = receitaJson(versao = 3, astro = "Capela")
        rede.publicar(baseA, indice(Triple("Capela", "teste:2", v2a)), "teste.json" to v2a)
        rede.publicar(baseB, indice(Triple("Capela", "teste:3", v3b)), "teste.json" to v3b)
        armazem.atualizar("lista-a", baseA + "indice.txt")
        agora = 2_000L
        armazem.atualizar("lista-b", baseB + "indice.txt")
        assertEquals(3, armazem.mesclar(embutida())["teste"]?.versao)

        // Empate de versão: sincronizada por último vence (astro prova).
        val v3a = receitaJson(versao = 3, astro = "Capela Nova")
        rede.publicar(baseA, indice(Triple("Capela Nova", "teste:3", v3a)), "teste.json" to v3a)
        agora = 3_000L
        armazem.atualizar("lista-a", baseA + "indice.txt")
        assertEquals("Capela Nova", armazem.mesclar(embutida())["teste"]?.astro)
    }

    @Test
    fun `sob demanda baixa esquema novo e nomeia o astro`() {
        val rede = RedeFalsa()
        val base = "https://resolv.exemplo.invalid/"
        val nova = receitaJson(astro = "Canopus", esquema = "novo", versao = 1)
        rede.publicar(base, indice(Triple("Canopus", "novo:1", nova)), "novo.json" to nova)
        val armazem = ArmazemResolvedores(pastaTemp(), rede::baixar)
        armazem.registrarEndereco("padrao", base + "indice.txt")

        // Sem receita em vigor: busca, baixa, instala.
        val mapa = armazem.garantirReceita("novo", embutida())
        assertEquals("Canopus", mapa["novo"]?.astro)
        // Seletor/player nomeiam pelo astro da receita baixada.
        assertEquals("Canopus", Fonte("novo://123").astro)

        // Esquema que não existe no índice: mapa como estava.
        val sem = armazem.garantirReceita("inexistente", embutida())
        assertNull(sem["inexistente"])
        assertEquals(1, sem["teste"]?.versao)
    }

    @Test
    fun `anterior fica guardada em reserva ao trocar`() {
        val rede = RedeFalsa()
        val base = "https://resolv.exemplo.invalid/"
        val pasta = pastaTemp()
        val v2 = receitaJson(versao = 2)
        rede.publicar(base, indice(Triple("Capela", "teste:2", v2)), "teste.json" to v2)
        val armazem = ArmazemResolvedores(pasta, rede::baixar)
        armazem.atualizar("padrao", base + "indice.txt")
        val v3 = receitaJson(versao = 3)
        rede.publicar(base, indice(Triple("Capela", "teste:3", v3)), "teste.json" to v3)
        armazem.atualizar("padrao", base + "indice.txt")
        val anterior = File(pasta, "padrao/teste.anterior.json")
        assertTrue(anterior.isFile)
        assertEquals(2, Receita.parse(anterior.readText()).versao)
        assertEquals(3, armazem.mesclar(embutida())["teste"]?.versao)
    }

    @Test
    fun `falha de indice nao muda nada`() {
        val rede = RedeFalsa()
        val armazem = ArmazemResolvedores(pastaTemp(), rede::baixar)
        val resultado = armazem.atualizar(
            "padrao", "https://resolv.exemplo.invalid/indice.txt",
        )
        assertTrue(resultado.erro!!.contains("continuam valendo"))
        assertEquals(1, armazem.mesclar(embutida())["teste"]?.versao)
        assertTrue(armazem.ultimoResultado()!!.contains("continuam valendo"))
    }

    @Test
    fun `selo novo aparece ate a tela ser aberta`() {
        val rede = RedeFalsa()
        val base = "https://resolv.exemplo.invalid/"
        val v2 = receitaJson(versao = 2)
        rede.publicar(base, indice(Triple("Capela", "teste:2", v2)), "teste.json" to v2)
        var agora = 1_000L
        val armazem = ArmazemResolvedores(
            pastaTemp(), rede::baixar, relogioMs = { agora },
        )
        armazem.atualizar("padrao", base + "indice.txt")
        val antes = armazem.estadoFontes(embutida()).single()
        assertTrue(antes.baixada)
        assertTrue(antes.novo)
        agora = 2_000L
        armazem.marcarVistos()
        assertFalse(armazem.estadoFontes(embutida()).single().novo)
    }
}
