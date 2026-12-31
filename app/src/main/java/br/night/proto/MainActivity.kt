package br.night.proto

import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import br.night.proto.data.MarcadorSessao
import br.night.proto.data.RegistroErro
import br.night.proto.data.SessaoAnterior
import br.night.proto.ui.NightProtoApp
import br.night.proto.ui.PonteTelaAcesa

/** Ponte simples: o player liga quando o ajuste de janela flutuante está on. */
object PonteJanelaFlutuante {
    /** Ajuste ligado e player aberto. */
    @Volatile var ativo: Boolean = false
    /** Vídeo tocando de verdade (pausado não entra em PiP sozinho). */
    @Volatile var tocando: Boolean = false
    /** Estado observável: entrar/sair da janelinha redesenha o player. */
    var emPip by mutableStateOf(false)
    /** Pausar/tocar vindo do botão da própria janelinha. */
    @Volatile var aoAlternarPausa: (() -> Unit)? = null

    const val ACAO = "br.night.proto.PIP_PAUSAR_TOCAR"

    /** Aparelho tem PiP de verdade (Android 7 de celular não tem). */
    fun suportado(contexto: Context): Boolean =
        Build.VERSION.SDK_INT >= 26 &&
            contexto.packageManager.hasSystemFeature(
                PackageManager.FEATURE_PICTURE_IN_PICTURE,
            )

    /**
     * Parâmetros da janelinha: proporção 16:9, botão pausar/tocar
     * dentro dela e, no Android 12+, entrada automática ao sair
     * quando o ajuste está ligado e o vídeo está tocando.
     */
    fun parametros(
        contexto: Context,
        pausado: Boolean,
        entradaAutomatica: Boolean,
    ): PictureInPictureParams {
        val construtor = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
        if (Build.VERSION.SDK_INT >= 26) {
            val intencao = android.app.PendingIntent.getBroadcast(
                contexto, 0, Intent(ACAO).setPackage(contexto.packageName),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                    android.app.PendingIntent.FLAG_IMMUTABLE,
            )
            construtor.setActions(
                listOf(
                    RemoteAction(
                        Icon.createWithResource(
                            contexto,
                            if (pausado) android.R.drawable.ic_media_play
                            else android.R.drawable.ic_media_pause,
                        ),
                        if (pausado) "Tocar" else "Pausar",
                        if (pausado) "Tocar" else "Pausar",
                        intencao,
                    ),
                ),
            )
        }
        if (Build.VERSION.SDK_INT >= 31) {
            construtor.setAutoEnterEnabled(entradaAutomatica)
        }
        return construtor.build()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Sessão anterior é lida ANTES de qualquer tela: se ela morreu
        // (crash no play, crash nativo, aberturas emendadas), a abertura
        // mostra recuperação e não retoma player sozinha — quebra o
        // ciclo "crashou e agora nem abre" da v0.2.4.
        val sessaoAnterior: SessaoAnterior =
            runCatching { MarcadorSessao.registrarAbertura(applicationContext) }
                .getOrElse { SessaoAnterior() }
        // Ultimo erro fica registrado p/ tela de recuperacao/Ajustes,
        // sem endereco de stream nem nome real de fonte.
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { fio, erro ->
            runCatching {
                MarcadorSessao.marcarCrash(applicationContext)
                RegistroErro.registrar(applicationContext, "abertura (geral)", erro)
            }
            anterior?.uncaughtException(fio, erro)
        }
        // Botão pausar/tocar de dentro da janelinha PiP.
        val receptorPip = object : BroadcastReceiver() {
            override fun onReceive(contexto: Context, intencao: Intent) {
                runCatching { PonteJanelaFlutuante.aoAlternarPausa?.invoke() }
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(
                    receptorPip,
                    IntentFilter(PonteJanelaFlutuante.ACAO),
                    Context.RECEIVER_NOT_EXPORTED,
                )
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(
                    receptorPip, IntentFilter(PonteJanelaFlutuante.ACAO),
                )
            }
        }
        setContent { NightProtoApp(sessaoAnterior) }
    }

    override fun onResume() {
        super.onResume()
        // Voltou ao primeiro plano: reaplica a tela acesa se algum
        // motivo (TV aberta, player, sincronização) segue vivo.
        PonteTelaAcesa.reaplicar(this)
    }

    override fun onWindowFocusChanged(temFoco: Boolean) {
        super.onWindowFocusChanged(temFoco)
        // Diálogo/banner do sistema da TV pode tirar o foco sem
        // pausar; ao voltar o foco, reaplica a tela acesa do
        // motivo vivo (sincronização/player/aplicativo).
        if (temFoco) PonteTelaAcesa.reaplicar(this)
    }

    override fun onPause() {
        // Saiu/minimizou: solta a tela na hora — a proteção do
        // aparelho volta a poder entrar fora do aplicativo.
        PonteTelaAcesa.soltarJanela(this)
        super.onPause()
    }

    override fun onPictureInPictureModeChanged(
        emPip: Boolean,
        novaConfiguracao: android.content.res.Configuration,
    ) {
        super.onPictureInPictureModeChanged(emPip, novaConfiguracao)
        // Sem isto o player não redesenhava ao entrar/sair da
        // janelinha (controles ficavam presos na tela pequena).
        PonteJanelaFlutuante.emPip = emPip
    }

    override fun onStop() {
        super.onStop()
        // Saída normal (home, trocar de app): sessão não morreu. Em
        // janela flutuante o player segue vivo, marcador fica.
        val emPip = Build.VERSION.SDK_INT >= 26 &&
            runCatching { isInPictureInPictureMode }.getOrDefault(false)
        if (!emPip) {
            runCatching {
                MarcadorSessao.limparPlayer(applicationContext)
                MarcadorSessao.marcarEstavel(applicationContext)
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Janela flutuante (PiP): só Android 8+ e com o ajuste ligado;
        // no Android 7 o ajuste fica desabilitado na tela, sem fingir.
        // Home com vídeo tocando e ajuste ligado: janelinha.
        // Pausado ou ajuste desligado: sai normal, sem PiP.
        if (PonteJanelaFlutuante.ativo && PonteJanelaFlutuante.tocando &&
            PonteJanelaFlutuante.suportado(this)
        ) {
            runCatching {
                enterPictureInPictureMode(
                    PonteJanelaFlutuante.parametros(
                        this, pausado = false, entradaAutomatica = true,
                    ),
                )
            }
        }
    }
}
