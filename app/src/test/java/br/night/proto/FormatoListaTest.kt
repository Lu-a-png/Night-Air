package br.night.proto

import br.night.proto.data.DetectorFormato
import br.night.proto.data.FalhaDetectorException
import br.night.proto.data.FormatoLista
import br.night.proto.data.Http
import br.night.proto.data.ListaInfo
import br.night.proto.data.detectarPorConteudo
import br.night.proto.data.ehEnderecoXtream
import br.night.proto.data.fraseFalhaDetector
import br.night.proto.data.normalizarLinkLista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Modelo + detector de formato (compatibilidade passo 1):
 * lista antiga migra pra Night1, conteúdo manda no detector,
 * credencial nunca aparece em mensagem.
 */
class FormatoListaTest {

    @Test
    fun listaAntigaSemFormatoNasceNight1() {
        val lista = ListaInfo(
            id = "x", nome = "Canais", link = "https://exemplo.com",
            tipo = "canais",
        )
        assertEquals(FormatoLista.NIGHT1, lista.formato)
        assertEquals(FormatoLista.NIGHT1, FormatoLista.validar(null))
        assertEquals(FormatoLista.NIGHT1, FormatoLista.validar("estranho"))
        assertEquals(FormatoLista.M3U, FormatoLista.validar("m3u"))
        assertEquals(
            FormatoLista.DESCONHECIDO,
            FormatoLista.validar("desconhecido"),
        )
    }

    @Test
    fun normalizarCompletaEsquemaSemCortarQuery() {
        assertEquals(
            "https://exemplo.com/lista.m3u?token=abc&x=1",
            normalizarLinkLista(" exemplo.com/lista.m3u?token=abc&x=1 "),
        )
        assertEquals(
            "http://exemplo.com/pasta",
            normalizarLinkLista("http://exemplo.com/pasta"),
        )
        assertEquals(
            "content://documento/1",
            normalizarLinkLista("content://documento/1"),
        )
    }

    @Test
    fun detectaPorConteudoCadaFormato() {
        assertEquals(
            FormatoLista.NIGHT1,
            detectarPorConteudo(
                "https://exemplo.com/pasta",
                "formato: night1\nversao: 2027-01-02\ncanais: 10\n"
                    .toByteArray(),
            ),
        )
        assertEquals(
            FormatoLista.M3U,
            detectarPorConteudo(
                "https://exemplo.com/sem-extensao",
                "#EXTM3U\n#EXTINF:-1,Canal\nhttps://x/y\n".toByteArray(),
            ),
        )
        assertEquals(
            FormatoLista.XMLTV,
            detectarPorConteudo(
                "https://exemplo.com/guia.xml",
                ("<?xml version=\"1.0\"?><tv><channel id=\"a\">" +
                    "</channel></tv>").toByteArray(),
            ),
        )
        assertEquals(
            FormatoLista.DESCONHECIDO,
            detectarPorConteudo(
                "https://exemplo.com/pagina",
                "<html><body>oi</body></html>".toByteArray(),
            ),
        )
    }

    @Test
    fun xtreamPeloEnderecoSemExporCredencial() {
        val link = "https://painel.exemplo.com:8080/get.php" +
            "?username=segredo1&password=segredo2&type=m3u_plus"
        assertTrue(ehEnderecoXtream(link))
        assertEquals(
            FormatoLista.XTREAM,
            detectarPorConteudo(link, ByteArray(0)),
        )
        // Xtream importa desde a 0.2.35: sem aviso, sem vazar.
        assertNull(FormatoLista.avisoNaoSuportado(FormatoLista.XTREAM))
        val frase = fraseFalhaDetector(IOException("HTTP 403"))
        assertFalse(frase.contains("segredo"))
        assertTrue(frase.contains("403"))
    }

    @Test
    fun avisoSoPraNaoSuportado() {
        assertNull(FormatoLista.avisoNaoSuportado(FormatoLista.NIGHT1))
        assertNull(FormatoLista.avisoNaoSuportado(FormatoLista.M3U))
        assertNull(FormatoLista.avisoNaoSuportado(FormatoLista.XTREAM))
        assertTrue(
            FormatoLista.avisoNaoSuportado(FormatoLista.XMLTV)!!
                .contains("próxima etapa"),
        )
        assertTrue(FormatoLista.suportado(FormatoLista.NIGHT1))
        assertTrue(FormatoLista.suportado(FormatoLista.M3U))
        assertTrue(FormatoLista.suportado(FormatoLista.XTREAM))
        assertFalse(FormatoLista.suportado(FormatoLista.XMLTV))
    }

    /** Rede falsa pelo caminho: status, Location e corpo. */
    private class RedeFalsa(
        private val roteiro: (String) -> Triple<Int, String?, String>,
    ) : AutoCloseable {
        val pedidos = mutableListOf<String>()

        init {
            Http.fabricaConexao = { endereco -> ConexaoFalsa(endereco) }
        }

        override fun close() {
            Http.fabricaConexao = null
        }

        private inner class ConexaoFalsa(endereco: String) :
            HttpURLConnection(URL(endereco)) {
            private val caminho = URL(endereco).path
            private val resposta = roteiro(caminho)
            private val saida = ByteArrayOutputStream()

            override fun getResponseCode(): Int {
                pedidos += caminho
                return resposta.first
            }

            override fun getHeaderField(nome: String?): String? =
                if (nome.equals("Location", true)) resposta.second
                else null

            override fun getInputStream(): InputStream =
                ByteArrayInputStream(resposta.third.toByteArray())

            override fun getOutputStream(): OutputStream = saida
            override fun connect() {}
            override fun disconnect() {}
            override fun usingProxy(): Boolean = false
        }
    }

    @Test
    fun detectorNight1PeloIndiceComRedirect() {
        RedeFalsa { caminho ->
            when (caminho) {
                "/pasta/indice.txt" -> Triple(302, "/nova/indice.txt", "")
                "/nova/indice.txt" -> Triple(
                    200, null, "formato: night1\ncanais: 5\n",
                )
                else -> Triple(404, null, "")
            }
        }.use {
            assertEquals(
                FormatoLista.NIGHT1,
                DetectorFormato.detectar("exemplo.com/pasta"),
            )
        }
    }

    @Test
    fun detectorM3uSemExtensaoCaiProLink() {
        RedeFalsa { caminho ->
            when (caminho) {
                "/lista" -> Triple(200, null, "#EXTM3U\n#EXTINF:-1,A\n")
                else -> Triple(404, null, "")
            }
        }.use {
            assertEquals(
                FormatoLista.M3U,
                DetectorFormato.detectar("https://exemplo.com/lista"),
            )
        }
    }

    @Test
    fun detectorArquivoLocalNaoVaiPraRede() {
        assertEquals(
            FormatoLista.ARQUIVO,
            DetectorFormato.detectar("content://documento/42"),
        )
    }

    @Test
    fun detectorErroSemHostNaFrase() {
        RedeFalsa { Triple(404, null, "") }.use {
            try {
                DetectorFormato.detectar(
                    "https://segredo.exemplo.com/lista.m3u",
                )
                fail("devia falhar")
            } catch (e: FalhaDetectorException) {
                assertTrue(e.frase.contains("404"))
                assertFalse(e.frase.contains("segredo"))
                assertFalse(e.frase.contains("exemplo.com"))
            }
        }
    }
}
