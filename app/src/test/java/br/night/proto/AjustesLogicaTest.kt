package br.night.proto

import br.night.proto.data.OPCOES_AUDIO
import br.night.proto.data.OPCOES_MOTOR
import br.night.proto.data.OPCOES_ORDENACAO
import br.night.proto.data.OPCOES_PROPORCAO
import br.night.proto.data.OPCOES_QUALIDADE
import br.night.proto.data.AssetAtualizacao
import br.night.proto.data.ResultadoAtualizacao
import br.night.proto.data.avaliarAtualizacao
import br.night.proto.data.compararVersoes
import br.night.proto.data.escolherAssetAtualizacao
import br.night.proto.data.filtrarAjustes
import br.night.proto.data.formatarMb
import br.night.proto.data.fracaoCache
import br.night.proto.data.indiceOpcao
import br.night.proto.data.nomeAmigavelFonteEpg
import br.night.proto.data.opcoesComAtual
import br.night.proto.data.resumoArmazenamento
import br.night.proto.data.resumoGuia
import br.night.proto.data.resumoListas
import br.night.proto.data.resumoReproducao
import br.night.proto.data.tempoRelativo
import br.night.proto.data.textoAtualizacao
import br.night.proto.data.urlFonteEpgValida
import br.night.proto.data.versaoCurta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Busca/resumos/mapeamentos dos Ajustes v0.2.16 (lógica pura). */
class AjustesLogicaTest {

    @Test
    fun `busca encontra ajuste sem acento e leva ao grupo certo`() {
        val motor = filtrarAjustes("motor")
        assertTrue(motor.any { it.nome == "Motor" && it.grupo == "Reprodução" })
        val proporcao = filtrarAjustes("proporcao")
        assertTrue(proporcao.any { it.grupo == "Reprodução" })
        val guia = filtrarAjustes("GUIA")
        assertTrue(guia.isNotEmpty())
        assertTrue(guia.all { it.grupo == "Guia (EPG)" })
        val cache = filtrarAjustes("limpar cache")
        assertTrue(cache.any { it.grupo == "Armazenamento" })
    }

    @Test
    fun `busca vazia nao e busca e termo sem resultado volta vazio`() {
        assertTrue(filtrarAjustes("").isEmpty())
        assertTrue(filtrarAjustes("   ").isEmpty())
        assertTrue(filtrarAjustes("xyzzy-inexistente").isEmpty())
    }

    @Test
    fun `todo grupo tem ajuste encontrável pelo nome do grupo`() {
        for (grupo in listOf(
            "reproducao", "listas", "guia", "armazenamento", "sobre",
        )) {
            assertTrue(grupo, filtrarAjustes(grupo).isNotEmpty())
        }
    }

    @Test
    fun `tempo relativo honesto`() {
        val agora = 1_000_000_000_000L
        assertNull(tempoRelativo(null, agora))
        assertNull(tempoRelativo(0, agora))
        assertEquals("agora há pouco", tempoRelativo(agora - 30_000, agora))
        assertEquals("agora há pouco", tempoRelativo(agora + 60_000, agora))
        assertEquals("há 12 min", tempoRelativo(agora - 12 * 60_000, agora))
        assertEquals("há 3 h", tempoRelativo(agora - 3 * 3_600_000, agora))
        assertEquals("há 1 dia", tempoRelativo(agora - 26 * 3_600_000, agora))
        assertEquals("há 5 dias", tempoRelativo(agora - 5 * 24 * 3_600_000L, agora))
    }

    @Test
    fun `resumos dos grupos vem do estado real`() {
        assertEquals(
            "Automático · 1080p",
            resumoReproducao("Automático", "1080p"),
        )
        assertEquals("mpv · Auto", resumoReproducao("mpv", "Automática"))
        assertEquals(
            "Atualiza a cada 12 h",
            resumoListas(true, 12, 2),
        )
        assertEquals(
            "Atualização manual · 2 listas",
            resumoListas(false, 12, 2),
        )
        assertEquals(
            "Atualização manual · 1 lista",
            resumoListas(false, 6, 1),
        )
        assertEquals("Desligado · 4 fontes", resumoGuia(false, 4))
        assertEquals("Ligado · 1 fonte", resumoGuia(true, 1))
        assertEquals(
            "16 MB de cache",
            resumoArmazenamento(16L * 1024 * 1024),
        )
        assertEquals("0 MB de cache", resumoArmazenamento(0))
    }

    @Test
    fun `formatar MB e fracao da barra do cache`() {
        assertEquals("0 MB", formatarMb(0))
        assertEquals("0,5 MB", formatarMb(512L * 1024))
        assertEquals("64 MB", formatarMb(64L * 1024 * 1024))
        assertEquals(0.25f, fracaoCache(16L * 1024 * 1024, 64), 0.001f)
        assertEquals(1f, fracaoCache(200L * 1024 * 1024, 64), 0.001f)
        assertEquals(0f, fracaoCache(0, 64), 0.001f)
    }

    @Test
    fun `mapeamentos nao perdem nenhum valor existente`() {
        assertEquals(
            listOf("Automático", "Media3", "mpv"),
            OPCOES_MOTOR.map { it.first },
        )
        assertEquals(
            listOf("Automática", "480p", "720p", "1080p"),
            OPCOES_QUALIDADE.map { it.first },
        )
        assertEquals(
            listOf("Dublado", "Legendado", "Outras"),
            OPCOES_AUDIO.map { it.first },
        )
        // Preencher vira Zoom e Esticar continua alcançável.
        assertEquals(
            listOf("Automática", "Preencher", "Esticar"),
            OPCOES_PROPORCAO.map { it.first },
        )
        assertEquals("Zoom", OPCOES_PROPORCAO[1].second)
        assertEquals(
            listOf("Nome", "Categoria"),
            OPCOES_ORDENACAO.map { it.first },
        )
        assertEquals(2, indiceOpcao("Esticar", OPCOES_PROPORCAO))
        assertEquals(0, indiceOpcao("valor-desconhecido", OPCOES_MOTOR))
    }

    @Test
    fun `cache 32 e intervalo fora do padrao continuam alcancaveis`() {
        assertEquals(
            listOf(16, 32, 64, 128),
            opcoesComAtual(listOf(16, 32, 64, 128), 32),
        )
        assertEquals(
            listOf(16, 32, 48, 64, 128),
            opcoesComAtual(listOf(16, 32, 64, 128), 48),
        )
        assertEquals(
            listOf(6, 12, 24),
            opcoesComAtual(listOf(6, 12, 24), 12),
        )
        assertEquals(
            listOf(6, 12, 18, 24),
            opcoesComAtual(listOf(6, 12, 24), 18),
        )
    }

    @Test
    fun `nome amigavel da fonte de EPG sem expor o endereco`() {
        assertEquals(
            "epgshare01 · BR1",
            nomeAmigavelFonteEpg(
                "https://epgshare01.online/epgshare01/epg_ripper_BR1.xml.gz",
            ),
        )
        assertEquals(
            "epgshare01 · PT1",
            nomeAmigavelFonteEpg(
                "https://epgshare01.online/epgshare01/epg_ripper_PT1.xml.gz",
            ),
        )
        assertEquals(
            "Pluto TV · br.xml",
            nomeAmigavelFonteEpg(
                "https://raw.githubusercontent.com/matthuisman/" +
                    "i.mjh.nz/refs/heads/master/PlutoTV/br.xml",
            ),
        )
        val generico = nomeAmigavelFonteEpg(
            "https://exemplo.com/pasta/guia.xml?token=segredo",
        )
        assertEquals("exemplo.com · guia.xml", generico)
        assertFalse(generico.contains("segredo"))
        assertFalse(generico.contains("https"))
    }

    @Test
    fun `validacao de URL de fonte`() {
        assertTrue(urlFonteEpgValida("https://exemplo.com/guia.xml"))
        assertTrue(urlFonteEpgValida("http://exemplo.com.br:8080/epg.xml.gz"))
        assertFalse(urlFonteEpgValida(""))
        assertFalse(urlFonteEpgValida("exemplo.com/guia.xml"))
        assertFalse(urlFonteEpgValida("ftp://exemplo.com/guia.xml"))
        assertFalse(urlFonteEpgValida("https://sem-ponto/guia.xml"))
        assertFalse(urlFonteEpgValida("https://exemplo.com/guia .xml"))
        assertFalse(urlFonteEpgValida("https:///guia.xml"))
    }

    @Test
    fun `comparacao de versao ignora v e sufixo`() {
        assertTrue(compararVersoes("v0.2.17", "0.2.16-prototipo") > 0)
        assertTrue(compararVersoes("0.2.16", "v0.2.16") == 0)
        assertTrue(compararVersoes("0.2.9", "0.2.16") < 0)
        assertTrue(compararVersoes("0.3", "0.2.99") > 0)
        assertEquals("v0.2.16", versaoCurta("0.2.16-prototipo"))
        assertEquals("versão desconhecida", versaoCurta(null))
    }

    @Test
    fun `verificacao de atualizacao honesta em cada caso`() {
        assertTrue(
            avaliarAtualizacao("0.2.16-prototipo", 404, null)
                is ResultadoAtualizacao.SemRelease,
        )
        assertTrue(
            avaliarAtualizacao("0.2.16-prototipo", 200, null)
                is ResultadoAtualizacao.SemRelease,
        )
        assertTrue(
            avaliarAtualizacao("0.2.16-prototipo", 200, "v0.2.17")
                is ResultadoAtualizacao.NovaVersao,
        )
        assertTrue(
            avaliarAtualizacao("0.2.16-prototipo", 200, "v0.2.16")
                is ResultadoAtualizacao.Atualizado,
        )
        assertTrue(
            avaliarAtualizacao("0.2.16-prototipo", 500, null)
                is ResultadoAtualizacao.Falha,
        )
        assertTrue(
            textoAtualizacao(
                ResultadoAtualizacao.SemRelease, "0.2.16-prototipo",
            ).contains("Ainda não há versão publicada"),
        )
    }

    @Test
    fun `asset da atualizacao segue a arquitetura do aparelho`() {
        val assets = listOf(
            AssetAtualizacao(
                "night-air-0.2.18-armeabi-v7a.apk", "https://x/v7a.apk", 10,
            ),
            AssetAtualizacao(
                "night-air-0.2.18-arm64.apk", "https://x/arm64.apk", 11,
            ),
            AssetAtualizacao("codigo-fonte.zip", "https://x/fonte.zip", 12),
        )
        assertEquals(
            "night-air-0.2.18-arm64.apk",
            escolherAssetAtualizacao(
                assets, listOf("arm64-v8a", "armeabi-v7a"),
            )?.nome,
        )
        assertEquals(
            "night-air-0.2.18-armeabi-v7a.apk",
            escolherAssetAtualizacao(assets, listOf("armeabi-v7a"))?.nome,
        )
        // Sem APK da arquitetura: nada, nunca o errado.
        assertEquals(
            null,
            escolherAssetAtualizacao(
                assets.filter { it.nome.contains("arm64") },
                listOf("armeabi-v7a"),
            ),
        )
        val resultado = avaliarAtualizacao(
            "0.2.17-prototipo", 200, "v0.2.18", assets[1],
        )
        assertTrue(resultado is ResultadoAtualizacao.NovaVersao)
        assertEquals(
            assets[1],
            (resultado as ResultadoAtualizacao.NovaVersao).asset,
        )
    }
}
