package br.night.proto

import br.night.proto.data.Receita
import br.night.proto.data.manifestoEfetivo
import br.night.proto.data.opcoesDemuxerMpv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Manifesto efetivo e entrega aos motores (v0.2.12): HLS disfarçado
 * de .txt resolvia mas não tocava — Media3 tratava como progressivo
 * e o mpv recusava pela lista de extensões. Domínios de exemplo.
 */
class ManifestoTest {

    @Test
    fun `receita declara manifesto e manda sobre lista e extensao`() {
        assertEquals(
            "hls",
            manifestoEfetivo("hls", null, "https://exemplo.invalid/canal.txt", true),
        )
        // Receita manda mesmo contra a lista e contra a extensão.
        assertEquals(
            "hls",
            manifestoEfetivo("hls", "dash", "https://exemplo.invalid/filme.mp4", false),
        )
        assertEquals(
            "dash",
            manifestoEfetivo("dash", "hls", "https://exemplo.invalid/canal.m3u8", true),
        )
    }

    @Test
    fun `ao vivo com extensao desconhecida e hls disfarcado`() {
        assertEquals(
            "hls",
            manifestoEfetivo(null, null, "https://exemplo.invalid/canal.txt", true),
        )
        assertEquals(
            "hls",
            manifestoEfetivo(
                null, null, "https://exemplo.invalid/canal.txt?token=abc", true,
            ),
        )
        // Sem extensão nenhuma também é disfarce em receita ao vivo.
        assertEquals(
            "hls",
            manifestoEfetivo(null, null, "https://exemplo.invalid/playlist", true),
        )
        // Fora de receita ao vivo, .txt não vira HLS inventado.
        assertNull(
            manifestoEfetivo(null, null, "https://exemplo.invalid/canal.txt", false),
        )
    }

    @Test
    fun `mp4 e demais conhecidas nao viram hls`() {
        for (ext in listOf("mp4", "mkv", "webm", "avi", "mov")) {
            assertNull(
                ext,
                manifestoEfetivo(
                    null, null, "https://exemplo.invalid/video.$ext", true,
                ),
            )
        }
        // Extensão conhecida infere o tipo dela.
        assertEquals(
            "hls",
            manifestoEfetivo(null, null, "https://exemplo.invalid/c.m3u8?t=1", false),
        )
        assertEquals(
            "dash",
            manifestoEfetivo(null, null, "https://exemplo.invalid/c.mpd", false),
        )
        assertEquals(
            "ts",
            manifestoEfetivo(null, null, "https://exemplo.invalid/c.ts", false),
        )
    }

    @Test
    fun `lista declara dash e manda sobre a extensao`() {
        assertEquals(
            "dash",
            manifestoEfetivo(null, "dash", "https://exemplo.invalid/canal.txt", true),
        )
        assertEquals(
            "dash",
            manifestoEfetivo(null, "dash", "https://exemplo.invalid/video.mp4", false),
        )
        // Declaração inválida não inventa tipo: cai na inferência.
        assertEquals(
            "hls",
            manifestoEfetivo("foo", "bar", "https://exemplo.invalid/c.m3u8", false),
        )
    }

    @Test
    fun `opcoes mpv forcando hls disfarcado`() {
        val opcoes = opcoesDemuxerMpv("hls", "https://exemplo.invalid/canal.txt?t=1")
        assertEquals("hls", opcoes["demuxer-lavf-format"])
        assertEquals(
            "allowed_extensions=ALL,allowed_segment_extensions=ALL,extension_picky=0",
            opcoes["demuxer-lavf-o"],
        )
    }

    @Test
    fun `opcoes mpv limpas fora do hls disfarcado`() {
        // HLS com .m3u8 não precisa forçar; limpa para não vazar.
        val m3u8 = opcoesDemuxerMpv("hls", "https://exemplo.invalid/c.m3u8?t=1")
        assertEquals("", m3u8["demuxer-lavf-format"])
        assertEquals("", m3u8["demuxer-lavf-o"])
        for ((manifesto, endereco) in listOf(
            null to "https://exemplo.invalid/video.mp4",
            "dash" to "https://exemplo.invalid/c.mpd",
            "ts" to "https://exemplo.invalid/c.ts",
            null to "https://exemplo.invalid/canal.txt",
        )) {
            val opcoes = opcoesDemuxerMpv(manifesto, endereco)
            assertEquals(endereco, "", opcoes["demuxer-lavf-format"])
            assertEquals(endereco, "", opcoes["demuxer-lavf-o"])
            assertEquals(endereco, 2, opcoes.size)
        }
    }

    @Test
    fun `so a bellatrix declara manifesto nas 20 receitas`() {
        val pasta = listOf(
            File("src/main/assets/receitas"),
            File("app/src/main/assets/receitas"),
        ).firstOrNull { it.isDirectory }
            ?: fail("pasta de receitas não achada").let { File(".") }
        val receitas = pasta.listFiles { f -> f.extension == "json" }
            .orEmpty().map { Receita.parse(it.readText()) }
        assertEquals(20, receitas.size)
        val declaram = receitas.filter { it.manifesto != null }
        assertEquals(listOf("Bellatrix"), declaram.map { it.astro })
        assertEquals("hls", declaram.single().manifesto)
        assertTrue(declaram.single().aoVivo)
    }
}
