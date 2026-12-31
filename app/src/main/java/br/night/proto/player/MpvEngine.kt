package br.night.proto.player

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import dev.jdtech.mpv.MPVLib

/**
 * Motor de reserva libmpv, integração mínima sobre a API pública do
 * artefato tv.own.owntv:libmpv (o mesmo do Night TV): criar, opções,
 * init, anexar a Surface, loadfile. Sem copiar código do OwnTV.
 *
 * O artefato declara minSdk 26: em Android 7 o mpv não é chamado
 * (o Media3 segue como motor único) — [disponivel] guarda isso.
 */
class MpvEngine(
    contexto: Context,
    private val aoTocar: () -> Unit,
    private val aoFalhar: (String) -> Unit,
) {
    private val principal = Handler(Looper.getMainLooper())
    private var lib: MPVLib? = null
    private var superficie: Surface? = null
    @Volatile private var destruido = false

    val view: SurfaceView = SurfaceView(contexto).apply {
        holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                superficie = holder.surface
                runCatching { lib?.attachSurface(holder.surface) }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
                superficie = holder.surface
                runCatching { lib?.attachSurface(holder.surface) }
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                superficie = null
                runCatching { lib?.detachSurface() }
            }
        })
    }

    private val observador = object : MPVLib.EventObserver {
        override fun eventProperty(nome: String) {}
        override fun eventProperty(nome: String, valor: Long) {}
        override fun eventProperty(nome: String, valor: Double) {}
        override fun eventProperty(nome: String, valor: Boolean) {}
        override fun eventProperty(nome: String, valor: String) {}
        override fun event(evento: Int) {
            if (evento == MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED) {
                principal.post { if (!destruido) aoTocar() }
            }
        }

        override fun endFile(razao: Int, erro: Int) {
            if (razao == MPVLib.MpvEndFileReason.ERROR) {
                // Para a carga morta já aqui: trocar de motor/fonte
                // ou sair do player não encontra o mpv ainda preso
                // no arquivo que falhou.
                runCatching { lib?.command(arrayOf("stop")) }
                principal.post { if (!destruido) aoFalhar("mpv não abriu a fonte (erro $erro)") }
            }
        }
    }

    private fun garantirLib(contexto: Context): MPVLib? {
        lib?.let { return it }
        if (!disponivel) return null
        // Tudo blindado: opção/init nativo que lança (inclusive Error)
        // vira "mpv indisponível" e o player tenta o outro motor —
        // nunca fecha o aplicativo.
        return runCatching { criarLib(contexto) }.getOrNull()
    }

    private fun criarLib(contexto: Context): MPVLib? {
        val nova = MPVLib.create(contexto.applicationContext) ?: return null
        // Opções enxutas para aparelho fraco: decodificação por hardware,
        // cache de rede pequeno, perfil rápido.
        nova.setOptionString("vo", "gpu")
        nova.setOptionString("gpu-context", "android")
        nova.setOptionString("hwdec", "auto")
        nova.setOptionString("ao", "audiotrack")
        nova.setOptionString("idle", "yes")
        nova.setOptionString("ytdl", "no")
        nova.setOptionString("profile", "fast")
        nova.setOptionString("cache", "yes")
        nova.setOptionString("demuxer-max-bytes", "16MiB")
        nova.setOptionString("demuxer-max-back-bytes", "4MiB")
        nova.init()
        nova.addObserver(observador)
        superficie?.let { nova.attachSurface(it) }
        lib = nova
        return nova
    }

    fun tocar(
        contexto: Context,
        endereco: String,
        cabecalhos: Map<String, String>,
        agente: String?,
        proporcao: String = "Automática",
        posicaoInicialMs: Long = 0,
        /** Teto de altura do vídeo (ajuste Qualidade máxima). */
        tetoAltura: Int = 1080,
        /** Manifesto efetivo da fonte resolvida (hls/dash/ts/null). */
        manifesto: String? = null,
    ): Boolean = runCatching {
        tocarInterno(contexto, endereco, cabecalhos, agente, proporcao,
            posicaoInicialMs, tetoAltura, manifesto)
    }.getOrElse { false }

    private fun tocarInterno(
        contexto: Context,
        endereco: String,
        cabecalhos: Map<String, String>,
        agente: String?,
        proporcao: String,
        posicaoInicialMs: Long,
        tetoAltura: Int,
        manifesto: String?,
    ): Boolean {
        val mpv = garantirLib(contexto) ?: return false
        // Opções por carga vão por setPropertyString: setOptionString
        // depois do init pode não valer para a carga seguinte.
        // User-Agent resolvido (da lista ou dos cabeçalhos da fonte) vira
        // o agente do mpv — antes ele era descartado dos cabeçalhos.
        val agenteEfetivo = agente
            ?: cabecalhos.entries.firstOrNull {
                it.key.equals("User-Agent", ignoreCase = true)
            }?.value
            ?: br.night.proto.data.Http.UA_NAVEGADOR
        mpv.setPropertyString("user-agent", agenteEfetivo)
        val campos = cabecalhos.entries
            .filter { !it.key.equals("User-Agent", ignoreCase = true) }
            .joinToString(",") { "${it.key}: ${it.value.replace(",", " ")}" }
        mpv.setPropertyString("http-header-fields", campos)
        aplicarProporcaoInterno(mpv, proporcao)
        // Qualidade máxima também no mpv: reduz acima do teto.
        if (tetoAltura < 1080) {
            mpv.setPropertyString("vf", "scale=-2:'min(ih,$tetoAltura)'")
        } else {
            mpv.setPropertyString("vf", "")
        }
        if (posicaoInicialMs > 0) {
            mpv.setPropertyString("start", "+${posicaoInicialMs / 1000}")
        } else {
            mpv.setPropertyString("start", "none")
        }
        // HLS disfarçado (sem .m3u8): força o demuxer e libera as
        // extensões, senão o FFmpeg recusa o manifesto. Fora disso
        // limpa as duas opções em toda carga — nunca vaza para a
        // próxima fonte do mesmo motor.
        for ((nome, valor) in br.night.proto.data.opcoesDemuxerMpv(
            manifesto, endereco,
        )) {
            mpv.setPropertyString(nome, valor)
        }
        return runCatching {
            mpv.command(arrayOf("loadfile", endereco))
            true
        }.getOrElse { false }
    }

    private fun aplicarProporcaoInterno(mpv: MPVLib, proporcao: String) {
        when (proporcao) {
            "Preencher" -> {
                mpv.setPropertyString("keepaspect", "yes")
                mpv.setPropertyString("panscan", "1.0")
            }
            "Esticar" -> {
                mpv.setPropertyString("keepaspect", "no")
                mpv.setPropertyString("panscan", "0")
            }
            else -> {
                mpv.setPropertyString("keepaspect", "yes")
                mpv.setPropertyString("panscan", "0")
            }
        }
    }

    /** Proporção ao vivo, sem recarregar o arquivo (botão
     *  Preencher/Ajustar do vídeo vertical, v0.2.28). */
    fun aplicarProporcao(proporcao: String) {
        val mpv = lib ?: return
        runCatching { aplicarProporcaoInterno(mpv, proporcao) }
    }

    /** Tamanho do vídeo carregado (largura x altura), null sem
     *  vídeo ainda. É o que diz se ele é vertical de verdade. */
    fun tamanhoVideo(): Pair<Int, Int>? = runCatching {
        val largura = lib?.getPropertyInt("width") ?: 0
        val altura = lib?.getPropertyInt("height") ?: 0
        if (largura > 0 && altura > 0) largura to altura else null
    }.getOrNull()

    fun alternarPausa() {
        runCatching { lib?.command(arrayOf("cycle", "pause")) }
    }

    /** Avança/volta N segundos (negativo volta). */
    fun buscarRelativo(segundos: Int) {
        runCatching { lib?.command(arrayOf("seek", segundos.toString(), "relative")) }
    }

    /** Vai para a posição absoluta em segundos. */
    fun buscarAbsoluto(segundos: Long) {
        runCatching { lib?.command(arrayOf("seek", segundos.toString(), "absolute")) }
    }

    /** Posição atual em ms (0 sem reprodução). */
    fun posicaoMs(): Long = runCatching {
        ((lib?.getPropertyDouble("time-pos") ?: 0.0) * 1000).toLong()
            .coerceAtLeast(0)
    }.getOrDefault(0)

    /** Duração em ms (0 quando desconhecida/ao vivo). */
    fun duracaoMs(): Long = runCatching {
        ((lib?.getPropertyDouble("duration") ?: 0.0) * 1000).toLong()
            .coerceAtLeast(0)
    }.getOrDefault(0)

    /**
     * Faixas reais do arquivo (track-list do mpv): áudio e legenda
     * com id, idioma, título e qual está selecionada. Lista vazia
     * quando o motor ainda não carregou ou não há faixa extra.
     */
    fun faixas(): List<br.night.proto.data.FaixaMidia> = runCatching {
        val mpv = lib ?: return@runCatching emptyList()
        val total = mpv.getPropertyInt("track-list/count") ?: 0
        val saida = mutableListOf<br.night.proto.data.FaixaMidia>()
        for (i in 0 until total.coerceAtMost(64)) {
            val tipoBruto = mpv.getPropertyString("track-list/$i/type") ?: continue
            val tipo = when (tipoBruto) {
                "audio" -> "audio"
                "sub" -> "legenda"
                else -> continue
            }
            val id = mpv.getPropertyInt("track-list/$i/id") ?: continue
            saida += br.night.proto.data.FaixaMidia(
                tipo = tipo,
                idioma = mpv.getPropertyString("track-list/$i/lang"),
                titulo = mpv.getPropertyString("track-list/$i/title"),
                selecionada = mpv.getPropertyBoolean("track-list/$i/selected")
                    ?: false,
                grupo = id,
                indice = id,
            )
        }
        saida
    }.getOrDefault(emptyList())

    /** Troca o áudio sem reiniciar (aid do mpv). */
    fun selecionarAudio(id: Int) {
        runCatching { lib?.setPropertyInt("aid", id) }
    }

    /** Troca a legenda; null desliga (sid=no). */
    fun selecionarLegenda(id: Int?) {
        runCatching {
            if (id == null) lib?.setPropertyString("sid", "no")
            else lib?.setPropertyInt("sid", id)
        }
    }

    fun parar() {
        runCatching { lib?.command(arrayOf("stop")) }
    }

    fun destruir() {
        destruido = true
        // Sequência segura, cada passo blindado: sem observador,
        // para a reprodução, solta a superfície e só então destrói
        // o nativo. Crash nativo não roda handler nenhum — este é
        // o caminho suspeito da sessão que morreu sem registrar
        // depois do play que falhou; a prova final é no aparelho.
        runCatching { lib?.removeObserver(observador) }
        runCatching { lib?.command(arrayOf("stop")) }
        runCatching { lib?.detachSurface() }
        runCatching { lib?.destroy() }
        lib = null
    }

    companion object {
        /** O artefato do libmpv exige Android 8+; no 7, só Media3. */
        val disponivel: Boolean get() = Build.VERSION.SDK_INT >= 26
    }
}
