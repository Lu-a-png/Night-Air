package br.night.proto.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Logo de canal pensado para o projetor de 1 GB de RAM / 8 GB de disco:
 * decodifica já reduzido ao tamanho da tela, cache de RAM pequeno
 * (12 MB) e cache em disco com teto (32 MB, apaga o mais velho).
 * Sem biblioteca de imagem: é GET + BitmapFactory com amostragem.
 */
object LogoLoader {
    private const val CACHE_RAM_BYTES = 12 * 1024 * 1024
    /** Teto do cache em disco; o ajuste "Cache de capas" muda aqui. */
    @Volatile var tetoDiscoBytes: Long = 32L * 1024 * 1024
    private const val LADO_MAX_PX = 160

    private val memoria = object : LruCache<String, Bitmap>(CACHE_RAM_BYTES) {
        override fun sizeOf(chave: String, valor: Bitmap): Int = valor.byteCount
    }
    private val executor = Executors.newFixedThreadPool(3)
    @Volatile private var pastaCache: File? = null

    fun iniciar(contexto: Context) {
        if (pastaCache == null) {
            pastaCache = File(contexto.cacheDir, "logos").apply { mkdirs() }
        }
    }

    /** Bytes ocupados hoje pelo cache de capas/logos em disco. */
    fun tamanhoCacheDisco(): Long =
        pastaCache?.listFiles()?.sumOf { it.length() } ?: 0L

    /** Aplica o teto atual agora (ao baixar o limite nos Ajustes). */
    fun podarCache() = podarDisco()

    fun limparCache() {
        memoria.evictAll()
        pastaCache?.listFiles()?.forEach { it.delete() }
    }

    suspend fun carregar(endereco: String, ladoMaxPx: Int = LADO_MAX_PX): Bitmap? {
        val chaveMemoria = "$endereco@$ladoMaxPx"
        memoria.get(chaveMemoria)?.let { return it }
        return withContext(Dispatchers.IO) {
            val bitmap = try {
                val arquivo = arquivoCache(endereco)
                if (arquivo != null && arquivo.isFile && arquivo.length() > 0) {
                    decodificarReduzido(arquivo.readBytes(), ladoMaxPx)
                } else {
                    val conn = Http.abrirStream(endereco, timeoutMs = 10_000)
                    val bytes = try {
                        conn.inputStream.readBytes()
                    } finally {
                        conn.disconnect()
                    }
                    if (arquivo != null && bytes.size in 1..2_000_000) {
                        runCatching {
                            arquivo.writeBytes(bytes)
                            podarDisco()
                        }
                    }
                    decodificarReduzido(bytes, ladoMaxPx)
                }
            } catch (e: Exception) {
                null
            }
            if (bitmap != null) memoria.put(chaveMemoria, bitmap)
            bitmap
        }
    }

    private fun arquivoCache(endereco: String): File? {
        val pasta = pastaCache ?: return null
        val nome = MessageDigest.getInstance("SHA-256")
            .digest(endereco.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(pasta, nome)
    }

    private fun podarDisco() {
        val pasta = pastaCache ?: return
        val arquivos = pasta.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = arquivos.sumOf { it.length() }
        for (arquivo in arquivos) {
            if (total <= tetoDiscoBytes) break
            total -= arquivo.length()
            arquivo.delete()
        }
    }

    private fun decodificarReduzido(bytes: ByteArray, ladoMaxPx: Int = LADO_MAX_PX): Bitmap? {
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, limites)
        if (limites.outWidth <= 0 || limites.outHeight <= 0) return null
        var amostra = 1
        while (limites.outWidth / (amostra * 2) >= ladoMaxPx &&
            limites.outHeight / (amostra * 2) >= ladoMaxPx
        ) {
            amostra *= 2
        }
        val opcoes = BitmapFactory.Options().apply {
            inSampleSize = amostra
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opcoes)
    }
}

@Composable
fun lembrarLogo(endereco: String?, ladoMaxPx: Int = 160): ImageBitmap? {
    var imagem by remember(endereco, ladoMaxPx) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(endereco, ladoMaxPx) {
        imagem = endereco?.let { LogoLoader.carregar(it, ladoMaxPx)?.asImageBitmap() }
    }
    return imagem
}
