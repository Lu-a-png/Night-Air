package br.night.proto.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Baixar e atualizar pelo próprio app (Sobre, v0.2.18): baixa o
 * APK da release pública para o cache, mostra progresso e entrega
 * ao instalador do Android, que pede a confirmação dele. Nada
 * instala escondido; sem permissão de instalar, explica e leva
 * ao ajuste certo sem travar a tela.
 */
object AtualizacaoApp {

    /** Arquiteturas deste aparelho, na ordem de preferência dele. */
    fun abisAparelho(): List<String> =
        Build.SUPPORTED_ABIS?.toList().orEmpty()

    /**
     * Android 8+: instalar por este app é permissão por aplicativo.
     * Android 7: não existe essa permissão; o instalador cuida.
     */
    fun podeInstalar(contexto: Context): Boolean =
        Build.VERSION.SDK_INT < 26 ||
            contexto.packageManager.canRequestPackageInstalls()

    /** Abre o ajuste "instalar apps desconhecidos" deste app. */
    fun abrirPermissaoInstalar(contexto: Context): Boolean =
        runCatching {
            val intencao = if (Build.VERSION.SDK_INT >= 26) {
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${contexto.packageName}"),
                )
            } else {
                Intent(Settings.ACTION_SECURITY_SETTINGS)
            }
            contexto.startActivity(intencao)
            true
        }.getOrDefault(false)

    /**
     * Baixa o APK em fluxo (sem carregar 34 MB na memória — o
     * projetor tem 1 GB), chamando [aoProgresso] com 0..100, ou
     * -1 quando o servidor não declara o tamanho. Falha apaga o
     * arquivo pela metade e sobe IOException com motivo legível.
     */
    fun baixar(
        contexto: Context,
        asset: AssetAtualizacao,
        aoProgresso: (Int) -> Unit,
    ): File {
        val pasta = File(contexto.cacheDir, "atualizacoes")
        if (!pasta.exists()) pasta.mkdirs()
        // Só o download atual fica: APK velho não ocupa o aparelho.
        pasta.listFiles()?.forEach { it.delete() }
        val destino = File(pasta, asset.nome)
        val parcial = File(pasta, asset.nome + ".parcial")
        var conexao: HttpURLConnection? = null
        try {
            conexao = (URL(asset.endereco).openConnection()
                as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "Night-Air")
                instanceFollowRedirects = true
            }
            val status = conexao.responseCode
            if (status !in 200..299) {
                throw IOException(
                    "o servidor respondeu $status ao baixar",
                )
            }
            val total = conexao.contentLengthLong
                .takeIf { it > 0 } ?: asset.tamanhoBytes
            var baixado = 0L
            var ultimoPercentual = -2
            conexao.inputStream.use { entrada ->
                parcial.outputStream().use { saida ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val lidos = entrada.read(buffer)
                        if (lidos < 0) break
                        saida.write(buffer, 0, lidos)
                        baixado += lidos
                        val percentual = if (total > 0) {
                            ((baixado * 100) / total).toInt()
                                .coerceIn(0, 100)
                        } else {
                            -1
                        }
                        if (percentual != ultimoPercentual) {
                            ultimoPercentual = percentual
                            aoProgresso(percentual)
                        }
                    }
                }
            }
            if (baixado == 0L) {
                throw IOException("o download veio vazio")
            }
            if (total > 0 && baixado < total) {
                throw IOException(
                    "o download parou no meio " +
                        "(${baixado / 1_048_576} de " +
                        "${total / 1_048_576} MB)",
                )
            }
            if (!parcial.renameTo(destino)) {
                parcial.copyTo(destino, overwrite = true)
                parcial.delete()
            }
            aoProgresso(100)
            return destino
        } catch (e: IOException) {
            parcial.delete()
            throw e
        } catch (e: Exception) {
            parcial.delete()
            throw IOException(e.message ?: "falha no download")
        } finally {
            conexao?.disconnect()
        }
    }

    /** Entrega o APK baixado ao instalador do Android. */
    fun abrirInstalador(contexto: Context, apk: File): Boolean =
        runCatching {
            val uri = FileProvider.getUriForFile(
                contexto,
                "br.night.proto.fileprovider",
                apk,
            )
            val intencao = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    uri,
                    "application/vnd.android.package-archive",
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            contexto.startActivity(intencao)
            true
        }.getOrDefault(false)
}
