package br.night.proto

import br.night.proto.data.Http
import br.night.proto.data.alturaVideoVerticalEmPeDp
import br.night.proto.data.devePreResolverProximo
import br.night.proto.data.mostrarCartaoProximo
import br.night.proto.data.proporcaoEfetiva
import br.night.proto.data.videoVertical
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * v0.2.28: redirect seguido na mão (classe do gateway 302 e do
 * POST 301), vídeo vertical e próximo episódio automático.
 */
class RedirectVerticalProximoTest {

    // ---------- decisão do salto (pura) ----------

    @Test
    fun getTrocaDeEsquemaAtravessa() {
        // https -> http -> https: o salto em que o Android para.
        val salto1 = Http.decidirRedirect(
            302, "GET", "http://exemplo.invalid/gateway?id=1",
            "https://exemplo.invalid/gateway?id=1",
        )
        assertEquals("http://exemplo.invalid/gateway?id=1", salto1?.endereco)
        assertEquals("GET", salto1?.metodo)
        val salto2 = Http.decidirRedirect(
            301, "GET", "https://exemplo.invalid/final",
            salto1!!.endereco,
        )
        assertEquals("https://exemplo.invalid/final", salto2?.endereco)
    }

    @Test
    fun post301MantemMetodoECorpo() {
        val salto = Http.decidirRedirect(
            301, "POST", "/casa-nova/ajax",
            "https://exemplo.invalid/ajax",
        )
        assertEquals("https://exemplo.invalid/casa-nova/ajax", salto?.endereco)
        assertEquals("POST", salto?.metodo)
        assertTrue(salto!!.manterCorpo)
    }

    @Test
    fun post303ViraGetSemCorpoE307Repete() {
        val s303 = Http.decidirRedirect(
            303, "POST", "/final", "https://exemplo.invalid/ajax",
        )
        assertEquals("GET", s303?.metodo)
        assertFalse(s303!!.manterCorpo)
        val s307 = Http.decidirRedirect(
            307, "POST", "/final", "https://exemplo.invalid/ajax",
        )
        assertEquals("POST", s307?.metodo)
        assertTrue(s307!!.manterCorpo)
        val s308 = Http.decidirRedirect(
            308, "POST", "/final", "https://exemplo.invalid/ajax",
        )
        assertEquals("POST", s308?.metodo)
    }

    @Test
    fun naoRedirectNaoSegue() {
        assertNull(Http.decidirRedirect(200, "GET", "/x", "https://exemplo.invalid/"))
        assertNull(Http.decidirRedirect(302, "GET", null, "https://exemplo.invalid/"))
        assertNull(Http.decidirRedirect(302, "GET", "  ", "https://exemplo.invalid/"))
        assertNull(
            Http.decidirRedirect(
                302, "GET", "ftp://exemplo.invalid/x", "https://exemplo.invalid/",
            ),
        )
        // Público apontando para a rede interna: recusado.
        assertNull(
            Http.decidirRedirect(
                302, "GET", "http://192.168.0.10/admin",
                "https://exemplo.invalid/",
            ),
        )
    }

    // ---------- cadeia com conexão simulada (sem rede) ----------

    /** Conexão falsa: responde pelo roteiro caminho -> (status,
     *  Location, corpo) e registra método/corpo de cada pedido.
     *  O Java desta máquina não tem TCP; a lógica do salto é a
     *  mesma que roda no aparelho. */
    private class RedeFalsa(
        private val roteiro: (caminho: String) -> Triple<Int, String?, String>,
    ) : AutoCloseable {
        val pedidos = mutableListOf<Triple<String, String, String>>()

        init {
            Http.fabricaConexao = { endereco -> ConexaoFalsa(endereco) }
        }

        override fun close() {
            Http.fabricaConexao = null
        }

        private inner class ConexaoFalsa(endereco: String) :
            HttpURLConnection(URL(endereco)) {
            private val caminho = URL(endereco).path
            private val respostaFalsa = roteiro(caminho)
            private val statusFalso get() = respostaFalsa.first
            private val location get() = respostaFalsa.second
            private val corpoFalso get() = respostaFalsa.third
            private val saida = ByteArrayOutputStream()
            private var registrado = false

            private fun registrar() {
                if (registrado) return
                registrado = true
                pedidos += Triple(
                    requestMethod, caminho,
                    String(saida.toByteArray(), Charsets.UTF_8),
                )
            }

            override fun getResponseCode(): Int {
                registrar()
                return statusFalso
            }

            override fun getHeaderField(nome: String?): String? =
                if (nome.equals("Location", ignoreCase = true)) {
                    location
                } else {
                    null
                }

            override fun getHeaderFields(): Map<String, List<String>> =
                if (location != null) {
                    mapOf("Location" to listOf(location!!))
                } else {
                    emptyMap()
                }

            override fun getInputStream(): InputStream =
                ByteArrayInputStream(corpoFalso.toByteArray(Charsets.UTF_8))

            override fun getOutputStream(): OutputStream = saida
            override fun connect() {}
            override fun disconnect() {}
            override fun usingProxy(): Boolean = false
        }
    }

    @Test
    fun post301AtravessaComCorpo() {
        RedeFalsa { caminho ->
            when (caminho) {
                "/ajax" -> Triple(301, "/casa-nova/ajax", "")
                "/casa-nova/ajax" -> Triple(200, null, "{\"ok\":true}")
                else -> Triple(404, null, "")
            }
        }.use { rede ->
            val r = Http.pedido(
                endereco = "https://exemplo.invalid/ajax",
                metodo = "POST",
                corpoFormulario = mapOf("id" to "42"),
                timeoutMs = 5_000,
            )
            assertEquals(200, r.status)
            assertEquals("{\"ok\":true}", r.corpo)
            assertTrue(r.enderecoFinal.endsWith("/casa-nova/ajax"))
            // Os dois pedidos são POST com o mesmo corpo.
            assertEquals(2, rede.pedidos.size)
            assertTrue(rede.pedidos.all { it.first == "POST" })
            assertTrue(rede.pedidos.all { it.third == "id=42" })
        }
    }

    @Test
    fun getComSaltosAtravessa() {
        RedeFalsa { caminho ->
            when (caminho) {
                "/gateway" -> Triple(302, "/gateway2", "")
                "/gateway2" -> Triple(301, "/final", "")
                "/final" -> Triple(200, null, "video")
                else -> Triple(404, null, "")
            }
        }.use {
            val texto = Http.getText(
                "https://exemplo.invalid/gateway",
                timeoutMs = 5_000,
            )
            assertEquals("video", texto)
        }
    }

    @Test
    fun loopDeRedirectCortaNoTeto() {
        RedeFalsa { Triple(302, "/loop", "") }.use { rede ->
            try {
                Http.pedido(
                    endereco = "https://exemplo.invalid/loop",
                    timeoutMs = 10_000,
                )
                fail("loop de redirect tinha que cortar no teto")
            } catch (e: IOException) {
                assertTrue(e.message.orEmpty().contains("redirect demais"))
            }
            // 1 pedido inicial + teto de saltos, nunca infinito.
            assertEquals(Http.MAX_SALTOS_REDIRECT + 1, rede.pedidos.size)
        }
    }

    @Test
    fun seguirRedirectFalsoDevolve3xxComoVeio() {
        RedeFalsa { Triple(302, "/final", "corpo") }.use { rede ->
            val r = Http.pedido(
                endereco = "https://exemplo.invalid/gateway",
                timeoutMs = 5_000,
                seguirRedirect = false,
            )
            assertEquals(302, r.status)
            assertEquals(1, rede.pedidos.size)
        }
    }

    // ---------- vertical ----------

    @Test
    fun videoVerticalSo9por16EVizinhos() {
        assertTrue(videoVertical(720, 1280))
        assertTrue(videoVertical(1080, 1920))
        assertFalse(videoVertical(1920, 1080))
        assertFalse(videoVertical(640, 480))
        assertFalse(videoVertical(0, 0))
        assertFalse(videoVertical(720, 720))
    }

    @Test
    fun alturaVerticalEmPeNosAparelhosDele() {
        // Redmi em pé 393x873: ~629 dp de vídeo, sobra tela abaixo.
        val redmi = alturaVideoVerticalEmPeDp(393f, 873f)
        assertTrue(redmi in 600f..660f)
        assertTrue(redmi < 873f * 0.8f)
    }

    @Test
    fun preencherSoComEscolha() {
        assertEquals(
            "Automática",
            proporcaoEfetiva("Automática", ehVertical = true, preencherVertical = false),
        )
        assertEquals(
            "Preencher",
            proporcaoEfetiva("Automática", ehVertical = true, preencherVertical = true),
        )
        // Vídeo deitado não é afetado pelo interruptor do vertical.
        assertEquals(
            "Automática",
            proporcaoEfetiva("Automática", ehVertical = false, preencherVertical = true),
        )
        assertEquals(
            "Esticar",
            proporcaoEfetiva("Esticar", ehVertical = false, preencherVertical = true),
        )
    }

    // ---------- próximo episódio ----------

    @Test
    fun preResolveFaltando30s() {
        // Episódio curto de 2 min: faltando 30 s pré-resolve.
        assertTrue(
            devePreResolverProximo(
                90_000, 120_000, temProximo = true,
                automatico = true, jaPreResolveu = false,
            ),
        )
        // Cedo demais: não gasta rede.
        assertFalse(
            devePreResolverProximo(
                10_000, 120_000, temProximo = true,
                automatico = true, jaPreResolveu = false,
            ),
        )
        // Sem próximo / desligado / já feito: nunca.
        assertFalse(
            devePreResolverProximo(
                90_000, 120_000, temProximo = false,
                automatico = true, jaPreResolveu = false,
            ),
        )
        assertFalse(
            devePreResolverProximo(
                90_000, 120_000, temProximo = true,
                automatico = false, jaPreResolveu = false,
            ),
        )
        assertFalse(
            devePreResolverProximo(
                90_000, 120_000, temProximo = true,
                automatico = true, jaPreResolveu = true,
            ),
        )
    }

    @Test
    fun cartaoSoNosUltimos5sTocando() {
        assertTrue(
            mostrarCartaoProximo(
                116_000, 120_000, temProximo = true,
                automatico = true, cancelado = false, pausado = false,
            ),
        )
        assertFalse(
            mostrarCartaoProximo(
                100_000, 120_000, temProximo = true,
                automatico = true, cancelado = false, pausado = false,
            ),
        )
        assertFalse(
            mostrarCartaoProximo(
                116_000, 120_000, temProximo = true,
                automatico = true, cancelado = true, pausado = false,
            ),
        )
        assertFalse(
            mostrarCartaoProximo(
                116_000, 120_000, temProximo = true,
                automatico = true, cancelado = false, pausado = true,
            ),
        )
    }
}
