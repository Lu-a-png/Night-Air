package br.night.proto.ui

import android.app.Activity
import android.os.Build
import android.content.pm.ActivityInfo
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import android.media.AudioManager
import android.content.Context
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets as InsetsCompose
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.zIndex
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import br.night.proto.data.Ajustes
import br.night.proto.data.Canal
import br.night.proto.data.FaixaMidia
import br.night.proto.data.Fonte
import br.night.proto.data.FonteResolvida
import br.night.proto.data.Http
import br.night.proto.data.ItemSalvo
import br.night.proto.data.MotorReceita
import br.night.proto.data.Receita
import br.night.proto.data.SessaoFaixas
import br.night.proto.data.mensagemNaoTocouCiclo
import br.night.proto.data.ordemCicloFontes
import br.night.proto.data.proximoIndiceCiclo
import br.night.proto.data.totalFontesMesmoAudio
import br.night.proto.data.mostrarBotaoFaixas
import br.night.proto.data.resolverFonte
import br.night.proto.data.AcaoVoltarPlayer
import br.night.proto.data.acaoVoltarPlayer
import br.night.proto.data.alvoBuscaMs
import br.night.proto.data.controlesPodemSumirSozinhos
import br.night.proto.data.transportePodeSumirSozinho
import br.night.proto.data.barrasSistemaVisiveis
import br.night.proto.data.categoriasDeCanais
import br.night.proto.data.filtrarCanaisPainel
import br.night.proto.data.alturaVideoEmPeDp
import br.night.proto.data.alturaVideoVerticalEmPeDp
import br.night.proto.data.devePreResolverProximo
import br.night.proto.data.mostrarCartaoProximo
import br.night.proto.data.proporcaoEfetiva
import br.night.proto.data.restanteMs
import br.night.proto.data.videoVertical
import br.night.proto.data.reservaLateralDp
import br.night.proto.data.alturaMaxFolhaDp
import br.night.proto.data.fracaoProgresso
import br.night.proto.data.playerDeitado
import br.night.proto.data.tetoAlturaVideo
import br.night.proto.player.MpvEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class Motor { MEDIA3, MPV }

/** O que o player toca: canal, filme ou episódio, com suas fontes. */
data class PedidoPlay(
    val titulo: String,
    val subtitulo: String,
    val fontes: List<Fonte>,
    val indiceInicial: Int = 0,
    val aoVivo: Boolean = false,
    val item: ItemSalvo,
    val posicaoInicialMs: Long = 0,
    /** Todos os canais da lista, para o atalho trocar sem sair do player. */
    val todosCanais: List<Canal> = emptyList(),
    /** Categoria do canal tocando (atalho abre nela, mas troca p/ todas). */
    val categoriaAtual: String? = null,
    /** Trocar de canal pelo atalho mantém a tela cheia que já estava. */
    val telaCheiaInicial: Boolean = false,
    /** Rótulo do 4º botão do rodapé: Canais / Episódios / Detalhes. */
    val rotuloExtra: String = "Detalhes",
    /** Astro que tocou da última vez (selo Funcionou no seletor). */
    val astroLembrado: String? = null,
    /** Rótulo do próximo episódio, quando existe (série). */
    val proximoRotulo: String? = null,
    /** Fontes do próximo episódio, para pré-resolver antes do
     *  fim (v0.2.28); vazia = sem pré-resolução. */
    val proximoFontes: List<Fonte> = emptyList(),
)

/**
 * Player da base: topo "‹ nome … Astro i/N", selo AO VIVO (só canal),
 * rodapé Fonte/Proporção/Favoritar/Canais. Media3 primeiro; em erro
 * (ou pelo painel de Fonte) cai para o libmpv; depois a próxima fonte
 * do bloco. Astro sem receita avisa e pula para a próxima, sem fingir.
 * Girar o celular não reinicia: a Activity trata configChanges e os
 * motores vivem no remember, fora do layout portrait/landscape.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    pedido: PedidoPlay,
    receitas: Map<String, Receita>,
    /** Play sob demanda: esquema sem receita no aparelho busca,
     *  baixa e instala pelo endereço de resolvedores; devolve o
     *  mapa em vigor (igual ao atual se não conseguiu). */
    aoBuscarReceita: suspend (String) -> Map<String, Receita> = { receitas },
    motorReceita: MotorReceita,
    ajustes: Ajustes,
    favorito: Boolean,
    aoAlternarFavorito: () -> Unit,
    aoRegistrarRecente: (ItemSalvo) -> Unit,
    aoProgresso: (String, Long, Long) -> Unit,
    aoFonteTocou: (String, String) -> Unit,
    aoTrocarCanal: (Canal) -> Unit,
    aoTelaCheiaMudou: (Boolean) -> Unit = {},
    aoSalvarAjustes: () -> Unit = {},
    aoProximoEpisodio: (() -> Unit)? = null,
    aoVoltar: () -> Unit,
) {
    val contexto = LocalContext.current
    var indiceFonte by remember { mutableIntStateOf(pedido.indiceInicial) }
    // Ajuste "Motor preferido": Automático/Media3 abrem no Media3;
    // mpv abre no mpv quando o aparelho suporta (Android 8+).
    var motor by remember {
        mutableStateOf(
            if (ajustes.motorPreferido == "mpv" && MpvEngine.disponivel) {
                Motor.MPV
            } else {
                Motor.MEDIA3
            },
        )
    }
    var estado by remember { mutableStateOf("preparando…") }
    // Troca manual de motor: se o novo não tocar e o anterior
    // estava tocando, volta sozinho pra ele e avisa (v0.2.19).
    var motorQueTocou by remember { mutableStateOf<Motor?>(null) }
    var voltarParaMotor by remember { mutableStateOf<Motor?>(null) }
    var avisoMotor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(estado, motor) {
        if (estado == "tocando") {
            motorQueTocou = motor
            avisoMotor = null
        }
    }
    var terminou by remember { mutableStateOf(false) }
    var contagemProximo by remember { mutableIntStateOf(5) }
    var proximoCancelado by remember { mutableStateOf(false) }
    // Detalhe do último erro, legível inteiro na área de Detalhes —
    // a faixa mostra só a mensagem curta, sem parêntese cortado.
    var ultimoErro by remember { mutableStateOf<String?>(null) }
    var resolvida by remember { mutableStateOf<Pair<Int, FonteResolvida>?>(null) }
    var painel by remember { mutableStateOf<String?>(if (ajustes.estiloPlayer == "Dividido") "fonte" else null) }
    var proporcao by remember { mutableStateOf(ajustes.proporcao) }
    // Vídeo vertical 9:16 (v0.2.28): preencher é escolha lembrada
    // por aparelho, nunca corte automático. Tamanho real do vídeo
    // vem do motor (Media3 avisa, mpv é consultado no relógio).
    var preencherVertical by remember {
        mutableStateOf(ajustes.preencherVertical)
    }
    var videoLargura by remember { mutableIntStateOf(0) }
    var videoAltura by remember { mutableIntStateOf(0) }
    val ehVertical = videoVertical(videoLargura, videoAltura)
    val proporcaoAtual = proporcaoEfetiva(
        proporcao, ehVertical, preencherVertical,
    )
    // Pré-resolução do próximo episódio: uma vez por abertura.
    var preResolveuProximo by remember { mutableStateOf(false) }
    var viuCartaoProximo by remember { mutableStateOf(false) }
    var pausado by remember { mutableStateOf(false) }
    var telaCheia by remember { mutableStateOf(pedido.telaCheiaInicial) }
    // Controles só ao tocar no vídeo; somem sozinhos sem toque.
    var controlesVisiveis by remember { mutableStateOf(true) }
    // Transporte sobre o vídeo some sozinho também em pé
    // (v0.2.21): a parte de baixo fica, o play/pause não.
    var transporteVisivel by remember { mutableStateOf(true) }
    val estiloPlayer = ajustes.estiloPlayer
    var indicadorGesto by remember { mutableStateOf<String?>(null) }
    // Rolagem da parte de baixo fora do if de visibilidade:
    // recriar o estado ao esconder/mostrar resetava a rolagem
    // e parecia travada (print do usuário, v0.2.19).
    val rolagemBaixo = rememberScrollState()
    var ultimoToque by remember { mutableIntStateOf(0) }
    // Foco D-pad: topo e parte de baixo avisam se o foco do
    // controle está dentro deles (auto-hide não some com foco).
    var focoTopo by remember { mutableStateOf(false) }
    var focoBaixo by remember { mutableStateOf(false) }
    var focoPalco by remember { mutableStateOf(false) }
    // Mostrar por tecla pede foco no pausar; mostrar por toque não
    // (no celular o auto-hide de 4 s continua como aprovado).
    var pedirFocoPausa by remember { mutableStateOf(false) }
    var versaoPedidoPausa by remember { mutableIntStateOf(0) }
    // OK que mostra os controles não pode, no KeyUp, clicar no
    // pausar que acabou de receber o foco.
    var engolirOk by remember { mutableStateOf(false) }
    val ehTv = lembrarEhTv()
    val focoPalcoSolicitante = remember { FocusRequester() }
    var versaoFocoCategoriaPainel by remember { mutableIntStateOf(0) }
    val focoPausaSolicitante = remember { FocusRequester() }

    fun mostrarControles(focarPausa: Boolean) {
        controlesVisiveis = true
        transporteVisivel = true
        ultimoToque++
        pedirFocoPausa = focarPausa
        if (focarPausa) versaoPedidoPausa++
    }

    fun esconderControles() {
        // Esconder fecha o painel junto: painel aberto sem
        // controles deixaria o foco atrás do overlay.
        painel = null
        controlesVisiveis = false
        transporteVisivel = false
        pedirFocoPausa = false
    }
    var arrastando by remember { mutableStateOf<Float?>(null) }
    // Atalho de canais: abre na categoria do canal tocando, mas
    // troca para qualquer categoria (null = Todas) sem sair do player.
    var categoriaPainel by remember { mutableStateOf(pedido.categoriaAtual) }
    var buscaCanais by remember { mutableStateOf("") }
    val atividade = contexto as? Activity
    var posicaoMs by remember { mutableLongStateOf(pedido.posicaoInicialMs) }
    var duracaoMs by remember { mutableLongStateOf(0L) }
    val tentativas = remember { mutableSetOf<Pair<Int, Motor>>() }
    // Ciclo de fontes: ordem a partir da fonte clicada, só do mesmo
    // áudio, dando a volta; fontes já tentadas nesta abertura.
    val fontesTentadas = remember { mutableSetOf<Int>() }
    var ordemCiclo by remember {
        mutableStateOf(ordemCicloFontes(pedido.fontes, pedido.indiceInicial))
    }
    // Seleção manual da mesma fonte tem que tentar de novo.
    var tentativaManual by remember { mutableIntStateOf(0) }
    var faixasAudio by remember { mutableStateOf<List<FaixaMidia>>(emptyList()) }
    var faixasLegenda by remember { mutableStateOf<List<FaixaMidia>>(emptyList()) }
    var gruposExo by remember {
        mutableStateOf<Map<String, TrackGroup>>(emptyMap())
    }
    val fontes = pedido.fontes
    val fonte = fontes.getOrNull(indiceFonte)

    // Motor que falha ao CRIAR (Error nativo incluso) nao fecha o
    // app: vira motivo na tela e tenta o outro motor/a reserva.
    val exo = remember {
        runCatching {
        val renderizadores = DefaultRenderersFactory(contexto)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        val seletor = DefaultTrackSelector(contexto).apply {
            // Ajuste "Qualidade máxima": teto de resolução do Media3.
            val teto = tetoAlturaVideo(ajustes.qualidadeMaxima)
            setParameters(
                buildUponParameters().setMaxVideoSize(teto * 16 / 9, teto),
            )
        }
        ExoPlayer.Builder(contexto, renderizadores).setTrackSelector(seletor).build()
        }.getOrNull()
    }

    fun motorInicial(): Motor =
        if (ajustes.motorPreferido == "mpv" && MpvEngine.disponivel) {
            Motor.MPV
        } else {
            Motor.MEDIA3
        }

    /**
     * Avança no ciclo de fontes (mesmo áudio, dando a volta, teto
     * de 8 por abertura — ver CicloFontes.kt). False = ciclo
     * esgotado: todas as fontes do áudio já foram tentadas uma vez.
     */
    fun avancarCiclo(): Boolean {
        fontesTentadas += indiceFonte
        val proximo = proximoIndiceCiclo(ordemCiclo, fontesTentadas)
            ?: return false
        estado = "tentando…"
        indiceFonte = proximo
        motor = motorInicial()
        return true
    }

    /** Mensagem final honesta: nenhuma só se todas do áudio tentadas. */
    fun mensagemFinalCiclo(): String {
        fontesTentadas += indiceFonte
        return mensagemNaoTocouCiclo(
            indiceFonte = indiceFonte,
            astro = fonte?.astro ?: "Fonte",
            audio = fonte?.audio,
            tentadas = fontesTentadas.size,
            totalMesmoAudio = totalFontesMesmoAudio(fontes, indiceFonte),
        )
    }

    fun falhar(
        mensagem: String,
        semReceita: Boolean = false,
        falhaResolucao: Boolean = false,
    ) {
        if (fontes.isEmpty()) {
            estado = "nenhuma fonte neste item"
            return
        }
        ultimoErro = mensagem
        indiceFonte = indiceFonte.coerceIn(0, fontes.lastIndex)
        tentativas += indiceFonte to motor
        val alvoVolta = voltarParaMotor
        if (!semReceita && !falhaResolucao && alvoVolta != null &&
            alvoVolta != motor && motorQueTocou == alvoVolta
        ) {
            voltarParaMotor = null
            avisoMotor = "Não tocou neste motor — voltei pro " +
                (if (alvoVolta == Motor.MEDIA3) "Media3" else "mpv") +
                ", que estava tocando."
            tentativas.clear()
            fontesTentadas.remove(indiceFonte)
            motor = alvoVolta
            if (resolvida == null) tentativaManual++
            return
        }
        when {
            semReceita -> {
                val astro = fonte?.astro ?: "Fonte"
                ultimoErro = "$astro ainda sem receita nesta versão"
                if (!avancarCiclo()) {
                    estado = mensagemFinalCiclo()
                }
            }
            // Falha de resolução não é falha de motor: trocar de
            // motor na mesma fonte não resolve nada (não há endereço
            // para abrir) e só esperava o vigia inteiro. Avança
            // direto no ciclo — e só declara que nenhuma tocou
            // quando todas as fontes do áudio foram tentadas.
            falhaResolucao && ajustes.trocaAutomatica -> {
                if (!avancarCiclo()) {
                    estado = mensagemFinalCiclo()
                }
            }
            falhaResolucao -> estado = mensagemFinalCiclo()
            motor == Motor.MEDIA3 && ajustes.motorPreferido != "Media3" &&
                MpvEngine.disponivel &&
                (indiceFonte to Motor.MPV) !in tentativas -> {
                estado = "Media3 falhou, tentando mpv…"
                motor = Motor.MPV
            }
            motor == Motor.MPV &&
                (indiceFonte to Motor.MEDIA3) !in tentativas -> {
                estado = "mpv falhou, tentando Media3…"
                motor = Motor.MEDIA3
            }
            ajustes.trocaAutomatica -> {
                if (!avancarCiclo()) {
                    estado = mensagemFinalCiclo()
                }
            }
            else -> estado = mensagemFinalCiclo()
        }
    }

    val mpv = remember {
        runCatching {
        MpvEngine(
            contexto,
            aoTocar = {
                estado = "tocando"
                ultimoErro = null
                fonte?.let { aoFonteTocou(pedido.item.chave, it.astro) }
            },
            aoFalhar = { mensagem -> runCatching { falhar(mensagem) } },
        )
        }.getOrNull()
    }

    /** Lê as faixas reais do motor atual (Media3 ou mpv). */
    fun lerFaixas() {
        runCatching {
            if (motor == Motor.MPV) {
                val todas = mpv?.faixas().orEmpty()
                faixasAudio = todas.filter { it.tipo == "audio" }
                faixasLegenda = todas.filter { it.tipo == "legenda" }
                gruposExo = emptyMap()
            } else {
                val e = exo ?: return@runCatching
                val audios = mutableListOf<FaixaMidia>()
                val legendas = mutableListOf<FaixaMidia>()
                val grupos = mutableMapOf<String, TrackGroup>()
                for ((gi, grupo) in e.currentTracks.groups.withIndex()) {
                    val tipo = when (grupo.type) {
                        C.TRACK_TYPE_AUDIO -> "audio"
                        C.TRACK_TYPE_TEXT -> "legenda"
                        else -> continue
                    }
                    for (i in 0 until grupo.length) {
                        if (!grupo.isTrackSupported(i)) continue
                        val formato = grupo.getTrackFormat(i)
                        val faixa = FaixaMidia(
                            tipo = tipo,
                            idioma = formato.language,
                            titulo = formato.label,
                            selecionada = grupo.isTrackSelected(i),
                            grupo = gi,
                            indice = i,
                        )
                        grupos["$tipo-$gi-$i"] = grupo.mediaTrackGroup
                        if (tipo == "audio") audios += faixa else legendas += faixa
                    }
                }
                faixasAudio = audios
                faixasLegenda = legendas
                gruposExo = grupos
            }
        }
    }

    fun selecionarFaixa(faixa: FaixaMidia) {
        runCatching {
            if (motor == Motor.MPV) {
                if (faixa.tipo == "audio") mpv?.selecionarAudio(faixa.indice)
                else mpv?.selecionarLegenda(faixa.indice)
            } else {
                val e = exo ?: return@runCatching
                val grupo = gruposExo["${faixa.tipo}-${faixa.grupo}-${faixa.indice}"]
                    ?: return@runCatching
                val construtor = e.trackSelectionParameters.buildUpon()
                    .setOverrideForType(
                        TrackSelectionOverride(grupo, faixa.indice),
                    )
                if (faixa.tipo == "legenda") {
                    construtor.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                }
                e.trackSelectionParameters = construtor.build()
            }
            if (faixa.tipo == "audio") {
                SessaoFaixas.idiomaAudio = faixa.idioma
            } else {
                SessaoFaixas.idiomaLegenda = faixa.idioma
                SessaoFaixas.legendaDesligada = false
            }
            estado = if (faixa.tipo == "audio") {
                "áudio: ${faixa.rotulo}"
            } else {
                "legenda: ${faixa.rotulo}"
            }
        }
        lerFaixas()
    }

    fun desligarLegenda() {
        runCatching {
            if (motor == Motor.MPV) {
                mpv?.selecionarLegenda(null)
            } else {
                val e = exo ?: return@runCatching
                e.trackSelectionParameters = e.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            SessaoFaixas.legendaDesligada = true
            estado = "legenda desligada"
        }
        lerFaixas()
    }

    /** Aplica a escolha lembrada da sessão quando as faixas chegam. */
    fun aplicarSessaoFaixas() {
        val audioPref = SessaoFaixas.idiomaAudio
        if (audioPref != null) {
            val alvo = faixasAudio.firstOrNull {
                it.idioma.equals(audioPref, ignoreCase = true)
            }
            if (alvo != null && !alvo.selecionada) selecionarFaixa(alvo)
        }
        if (SessaoFaixas.legendaDesligada) {
            if (faixasLegenda.any { it.selecionada }) desligarLegenda()
        } else {
            val legendaPref = SessaoFaixas.idiomaLegenda
            if (legendaPref != null) {
                val alvo = faixasLegenda.firstOrNull {
                    it.idioma.equals(legendaPref, ignoreCase = true)
                }
                if (alvo != null && !alvo.selecionada) selecionarFaixa(alvo)
            }
        }
    }

    DisposableEffect(ajustes.janelaFlutuante) {
        br.night.proto.PonteJanelaFlutuante.ativo = ajustes.janelaFlutuante
        onDispose {
            br.night.proto.PonteJanelaFlutuante.ativo = false
            // Orientação NÃO volta aqui: trocar de canal pelo atalho
            // recria esta tela e tem que manter a tela cheia. Quem
            // sai do player de verdade restaura (App).
        }
    }

    fun alternarTelaCheia() {
        telaCheia = !telaCheia
        aoTelaCheiaMudou(telaCheia)
        runCatching {
        atividade?.requestedOrientation = if (telaCheia) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            // Sensor de verdade: UNSPECIFIED mantinha a última
            // orientação e o app ficava deitado com o celular em pé.
            ActivityInfo.SCREEN_ORIENTATION_SENSOR
        }
        }
    }

    fun alternarPausa() {
        runCatching {
            if (motor == Motor.MEDIA3) {
                val e = exo ?: return@runCatching
                if (e.isPlaying) e.pause() else e.play()
                pausado = !e.isPlaying
                if (pausado && !pedido.aoVivo && e.currentPosition > 0) {
                    aoProgresso(pedido.item.chave, e.currentPosition, e.duration)
                }
            } else {
                mpv?.alternarPausa()
                pausado = !pausado
                if (pausado && !pedido.aoVivo) {
                    val pos = mpv?.posicaoMs() ?: 0
                    if (pos > 0) {
                        aoProgresso(pedido.item.chave, pos, mpv?.duracaoMs() ?: 0)
                    }
                }
            }
        }
    }

    // Botão pausar/tocar de dentro da janelinha PiP chama aqui.
    DisposableEffect(Unit) {
        br.night.proto.PonteJanelaFlutuante.aoAlternarPausa = {
            alternarPausa()
        }
        onDispose {
            br.night.proto.PonteJanelaFlutuante.aoAlternarPausa = null
            br.night.proto.PonteJanelaFlutuante.tocando = false
        }
    }

    fun buscar(deltaMs: Long) {
        runCatching {
        if (motor == Motor.MEDIA3) {
            val e = exo ?: return@runCatching
            val alvo = (e.currentPosition + deltaMs).coerceAtLeast(0)
            e.seekTo(alvo)
            posicaoMs = alvo
        } else {
            mpv?.buscarRelativo((deltaMs / 1000).toInt())
        }
        }
    }

    DisposableEffect(exo) {
        val e = exo
        val ouvinte = object : Player.Listener {
            override fun onPlayerError(erro: PlaybackException) {
                runCatching {
                    if (motor == Motor.MEDIA3) falhar(erro.errorCodeName)
                }
            }

            override fun onIsPlayingChanged(tocando: Boolean) {
                runCatching {
                    if (motor == Motor.MEDIA3 && e != null) pausado = !tocando &&
                        e.playbackState != Player.STATE_BUFFERING
                }
            }

            override fun onVideoSizeChanged(tamanho: VideoSize) {
                runCatching {
                    if (motor == Motor.MEDIA3) {
                        videoLargura = tamanho.width
                        videoAltura = tamanho.height
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                runCatching {
                    if (motor == Motor.MEDIA3) {
                        lerFaixas()
                        aplicarSessaoFaixas()
                    }
                }
            }

            override fun onPlaybackStateChanged(estadoPlayer: Int) {
                runCatching {
                    if (estadoPlayer == Player.STATE_READY && motor == Motor.MEDIA3) {
                        estado = "tocando"
                        ultimoErro = null
                        fonte?.let { aoFonteTocou(pedido.item.chave, it.astro) }
                    }
                    if (estadoPlayer == Player.STATE_ENDED && !pedido.aoVivo) {
                        estado = "terminou"
                        terminou = true
                        // Terminou: marca o fim para sair do Continuar.
                        e?.let {
                            if (it.duration > 0) {
                                aoProgresso(
                                    pedido.item.chave, it.duration, it.duration,
                                )
                            }
                        }
                    }
                }
            }
        }
        runCatching { e?.addListener(ouvinte) }
        runCatching { aoRegistrarRecente(pedido.item) }
        if (e == null && motor == Motor.MEDIA3) {
            estado = "Media3 não abriu neste aparelho, tentando o outro motor…"
        }
        onDispose {
            runCatching { e?.removeListener(ouvinte) }
            runCatching {
                if (!pedido.aoVivo && e != null && e.currentPosition > 0) {
                    aoProgresso(pedido.item.chave, e.currentPosition, e.duration)
                }
                if (!pedido.aoVivo && motor == Motor.MPV) {
                    val pos = mpv?.posicaoMs() ?: 0
                    if (pos > 0) {
                        aoProgresso(pedido.item.chave, pos, mpv?.duracaoMs() ?: 0)
                    }
                }
            }
            runCatching { e?.release() }
            runCatching { mpv?.destruir() }
        }
    }

    // Próximo episódio automático (v0.2.28): cartão nos últimos
    // 5 s; quem viu o cartão segue direto no fim, quem pulou para
    // o fim ganha a contagem de 5 s no cartão de baixo. Desligado
    // nos Ajustes, nada segue sozinho — só o botão manual.
    val temProximo = pedido.proximoRotulo != null && aoProximoEpisodio != null
    val cartaoProximoVisivel = mostrarCartaoProximo(
        posicaoMs, duracaoMs, temProximo,
        ajustes.proximoAutomatico, proximoCancelado, pausado,
    ) && !terminou
    LaunchedEffect(cartaoProximoVisivel) {
        if (cartaoProximoVisivel) viuCartaoProximo = true
    }
    LaunchedEffect(terminou, proximoCancelado) {
        if (terminou && !proximoCancelado && temProximo &&
            ajustes.proximoAutomatico
        ) {
            if (!viuCartaoProximo) {
                contagemProximo = 5
                while (contagemProximo > 0 && !proximoCancelado) {
                    delay(1000)
                    contagemProximo--
                }
            }
            if (!proximoCancelado) aoProximoEpisodio?.invoke()
        }
    }

    // Pré-resolução do próximo: faltando ~30 s, resolve em
    // segundo plano a fonte do mesmo áudio (preferindo o mesmo
    // astro que está tocando) e aquece o cache compartilhado —
    // episódio curto não espera a cadeia inteira na virada.
    // Falhar aqui é silencioso: na virada o ciclo tenta de novo
    // e cai para a próxima fonte do mesmo áudio como hoje.
    LaunchedEffect(posicaoMs, duracaoMs) {
        if (!devePreResolverProximo(
                posicaoMs, duracaoMs,
                temProximo = pedido.proximoFontes.isNotEmpty(),
                automatico = ajustes.proximoAutomatico,
                jaPreResolveu = preResolveuProximo,
            )
        ) {
            return@LaunchedEffect
        }
        val audioAtual = fonte?.audio
        val candidatas = pedido.proximoFontes.filter {
            audioAtual == null || it.audio == audioAtual
        }
        val alvo = candidatas.firstOrNull { it.astro == fonte?.astro }
            ?: candidatas.firstOrNull()
            ?: return@LaunchedEffect
        preResolveuProximo = true
        var mapa = receitas
        if (!alvo.direta && mapa[alvo.esquema] == null) {
            mapa = runCatching { aoBuscarReceita(alvo.esquema) }
                .getOrElse { receitas }
        }
        val mapaFinal = mapa
        withContext(Dispatchers.IO) {
            runCatching { resolverFonte(alvo, mapaFinal, motorReceita) }
        }
    }

    LaunchedEffect(motor) {
        while (true) {
            delay(1000)
            if (!pedido.aoVivo) {
                runCatching {
                    if (motor == Motor.MEDIA3 && exo != null) {
                        posicaoMs = exo.currentPosition.coerceAtLeast(0)
                        duracaoMs = exo.duration.coerceAtLeast(0)
                    } else if (motor == Motor.MPV) {
                        posicaoMs = mpv?.posicaoMs() ?: posicaoMs
                        duracaoMs = mpv?.duracaoMs() ?: duracaoMs
                        mpv?.tamanhoVideo()?.let { (largura, altura) ->
                            videoLargura = largura
                            videoAltura = altura
                        }
                    }
                    if (posicaoMs > 0) {
                        // Estado só grava em disco a cada 5 s de
                        // diferença: salvar sempre sem pesar.
                        aoProgresso(pedido.item.chave, posicaoMs, duracaoMs)
                    }
                }
            }
        }
    }

    // Faixas do mpv chegam depois do loadfile: lê com folga e aplica
    // a escolha lembrada da sessão.
    LaunchedEffect(motor, resolvida) {
        if (motor == Motor.MPV) {
            delay(1_500)
            lerFaixas()
            aplicarSessaoFaixas()
        }
    }

    LaunchedEffect(pedido.item.chave, indiceFonte) {
        // Arrastar herdado de outro título/fonte prendia o ponto da
        // barra onde foi solto (ex.: na direita, como se estivesse
        // no fim, com o filme em 0:08).
        arrastando = null
    }

    LaunchedEffect(indiceFonte, tentativaManual) {
        resolvida = null
        val atual = fonte ?: return@LaunchedEffect
        estado = "tentando…"
        // Sob demanda: esquema sem receita no aparelho busca no
        // índice de resolvedores, baixa, instala e toca; falhar
        // cai para a próxima fonte como hoje (falhar/ciclo).
        var mapa = receitas
        if (!atual.direta && mapa[atual.esquema] == null) {
            mapa = runCatching { aoBuscarReceita(atual.esquema) }
                .getOrElse { receitas }
        }
        val mapaFinal = mapa
        val resultado = withContext(Dispatchers.IO) {
            runCatching { resolverFonte(atual, mapaFinal, motorReceita) }
        }
        resultado.onSuccess { resolvida = indiceFonte to it }
            .onFailure {
                falhar(
                    "não consegui abrir a fonte ${atual.astro}",
                    semReceita = !atual.direta && mapaFinal[atual.esquema] == null,
                    falhaResolucao = true,
                )
            }
    }

    LaunchedEffect(resolvida, motor) {
        val (indiceResolvido, atual) = resolvida ?: return@LaunchedEffect
        if (indiceResolvido != indiceFonte) return@LaunchedEffect
        val f = fonte ?: return@LaunchedEffect
        when (motor) {
            Motor.MEDIA3 -> {
                runCatching { mpv?.parar() }
                estado = "tentando…"
                val e = exo
                val abriu = if (e == null) {
                    Result.failure(IllegalStateException("Media3 indisponível"))
                } else {
                    runCatching {
                        tocarExo(contexto, e, f, atual, pedido.posicaoInicialMs)
                    }
                }
                if (abriu.isFailure) {
                    falhar("Media3 não abriu esta fonte")
                } else {
                    pausado = false
                }
            }
            Motor.MPV -> {
                runCatching { exo?.stop() }
                estado = "tentando…"
                val ok = runCatching {
                    mpv?.tocar(
                        contexto, atual.endereco, atual.cabecalhos, atual.agente,
                        proporcaoAtual, pedido.posicaoInicialMs,
                        tetoAlturaVideo(ajustes.qualidadeMaxima),
                        atual.manifesto,
                    ) ?: false
                }.getOrElse { false }
                if (!ok) falhar("mpv indisponível neste Android")
                pausado = false
            }
        }
    }

    // Proporção ao vivo no mpv (Preencher/Ajustar do vertical e
    // ciclo de proporção): troca sem recarregar o arquivo. No
    // Media3 quem aplica é o resizeMode do PlayerView, no update.
    LaunchedEffect(proporcaoAtual, motor) {
        if (motor == Motor.MPV) mpv?.aplicarProporcao(proporcaoAtual)
    }

    // Vigia do play: nunca ficar preto sem aviso. Teto por fonte:
    // receita lenta (Castor resolve em 15-25s, teto de 45s) ganha o
    // tempo dela + abertura; as demais seguem nos 25s de sempre.
    // Teto como chave: receita baixada sob demanda com teto maior
    // reinicia o vigia com o tempo dela, sem cortar a resolução.
    val tetoVigiaMs = br.night.proto.data.tetoPlayFonteMs(fonte, receitas)
    LaunchedEffect(indiceFonte, motor, resolvida, tetoVigiaMs) {
        delay(tetoVigiaMs)
        if (estado != "tocando" && estado != "terminou" && !pausado) {
            falhar("a fonte demorou demais para abrir")
        }
    }

    // Janela flutuante: so o video, ocupando a janelinha inteira —
    // nada de controles espremidos/deslocados para baixo.
    // Observável: entrar/sair da janelinha redesenha na hora
    // (antes lia isInPictureInPictureMode uma vez e os controles
    // ficavam presos na tela pequena).
    val emPip = br.night.proto.PonteJanelaFlutuante.emPip
    val pipSuportado = remember {
        br.night.proto.PonteJanelaFlutuante.suportado(contexto)
    }
    // Voltou da janelinha: controles de volta, vídeo sem reiniciar
    // (motores vivem no remember, fora do layout).
    var esteveEmPip by remember { mutableStateOf(false) }
    LaunchedEffect(emPip) {
        if (emPip) {
            esteveEmPip = true
        } else if (esteveEmPip) {
            esteveEmPip = false
            mostrarControles(focarPausa = ehTv)
        }
    }
    // Ponte do PiP: tocando de verdade + parâmetros da janelinha
    // (botão pausar/tocar dentro dela, entrada automática no
    // Android 12+ quando o ajuste está ligado).
    LaunchedEffect(estado, pausado, ajustes.janelaFlutuante) {
        val tocando = estado == "tocando" && !pausado
        br.night.proto.PonteJanelaFlutuante.tocando = tocando
        if (pipSuportado) {
            runCatching {
                atividade?.setPictureInPictureParams(
                    br.night.proto.PonteJanelaFlutuante.parametros(
                        contexto, pausado,
                        entradaAutomatica = ajustes.janelaFlutuante && tocando,
                    ),
                )
            }
        }
    }

    val configuracao = LocalConfiguration.current
    val deitadoAgora = playerDeitado(
        configuracao.screenWidthDp.toFloat(),
        configuracao.screenHeightDp.toFloat(),
        telaCheia, emPip,
    )
    // Some sozinho depois de 4s só deitado/tela cheia, tocando,
    // sem painel aberto e sem foco do controle nos controles.
    // Em pé a parte de baixo é a tela (título/fontes/ações):
    // sumir com ela no meio da rolagem travava a rolagem.
    LaunchedEffect(
        controlesVisiveis, pausado, painel, ultimoToque,
        focoTopo, focoBaixo, deitadoAgora,
    ) {
        if (controlesPodemSumirSozinhos(
                controlesVisiveis, pausado, painel != null,
                focoTopo || focoBaixo, deitadoAgora,
            )
        ) {
            delay(4_000)
            controlesVisiveis = false
            transporteVisivel = false
        }
    }
    // Transporte tem timer próprio, mas NÃO derruba os controles:
    // antes ele escondia os controles deitado mesmo com foco do
    // controle remoto neles e com o outro timer bloqueado
    // (v0.2.23). Quem esconde controle é só o efeito acima.
    LaunchedEffect(transporteVisivel, pausado, painel, ultimoToque) {
        if (transportePodeSumirSozinho(
                transporteVisivel, pausado, painel != null,
            )
        ) {
            delay(4_000)
            transporteVisivel = false
        }
    }
    // Modo imersivo (v0.2.8): deitado/tela cheia as barras do
    // sistema (notificação + navegação) ficam escondidas e só
    // aparecem junto com os controles ao tocar, sumindo com eles
    // depois de 4s. Em pé e na janela flutuante, barras normais.
    // Ao sair do player, barras e layout voltam ao normal.
    LaunchedEffect(deitadoAgora, controlesVisiveis, emPip) {
        val act = atividade ?: return@LaunchedEffect
        runCatching {
            aplicarBarrasSistema(
                act,
                imersivo = deitadoAgora && !emPip,
                mostrar = barrasSistemaVisiveis(
                    deitadoAgora, controlesVisiveis, emPip,
                ),
            )
        }
    }
    // Restaurar as barras ao sair é do App (sairPlayer): aqui no
    // dispose quebraria a troca de canal pelo atalho, que recria
    // esta tela mantendo tela cheia e imersivo.
    // Chegou em tela cheia trocando de canal pelo atalho: mantém
    // a orientação deitada sem ele apertar tela cheia de novo.
    LaunchedEffect(Unit) {
        if (pedido.telaCheiaInicial) {
            runCatching {
                atividade?.requestedOrientation =
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }
    // Foco inicial: no projetor/TV cai no pausar (visível); no
    // celular fica no palco invisível e o toque manda. Ao mostrar
    // por tecla, foco no pausar; ao esconder, foco volta ao palco
    // para a próxima tecla mostrar os controles de novo.
    LaunchedEffect(controlesVisiveis, pedirFocoPausa, versaoPedidoPausa, ehTv) {
        if (controlesVisiveis) {
            if (ehTv || pedirFocoPausa) {
                androidx.compose.runtime.withFrameNanos { }
                if (!runCatching { focoPausaSolicitante.requestFocus() }
                        .getOrDefault(false)
                ) {
                    delay(120)
                    runCatching { focoPausaSolicitante.requestFocus() }
                }
            }
        } else {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { focoPalcoSolicitante.requestFocus() }
        }
    }

    // Voltar previsível em camadas: fecha o teclado (busca do
    // atalho de canais), depois o painel, depois esconde os
    // controles e só então sai do player. Este BackHandler é
    // registrado depois do do App, então ele é chamado primeiro.
    val tecladoAbertoPlayer = lembrarTecladoAberto()
    val controladorTecladoPlayer = LocalSoftwareKeyboardController.current
    val gerenciadorFocoPlayer = LocalFocusManager.current
    BackHandler {
        // Cartão do próximo episódio na tela: voltar cancela ele
        // antes de qualquer outra camada (desenho aprovado).
        if ((cartaoProximoVisivel ||
                (terminou && temProximo && !proximoCancelado)) &&
            ajustes.proximoAutomatico
        ) {
            proximoCancelado = true
            return@BackHandler
        }
        when (acaoVoltarPlayer(
            painel != null, controlesVisiveis, tecladoAbertoPlayer,
            deitado = deitadoAgora,
        )) {
            AcaoVoltarPlayer.FECHAR_TECLADO -> {
                // Esconder explicitamente: só mover o foco não
                // esconde o teclado no projetor. Foco volta pra
                // categoria atual do painel.
                controladorTecladoPlayer?.hide()
                gerenciadorFocoPlayer.clearFocus(force = true)
                versaoFocoCategoriaPainel++
                ultimoToque++
            }
            AcaoVoltarPlayer.FECHAR_PAINEL -> {
                controladorTecladoPlayer?.hide()
                painel = null
                // Fecha só o painel: não ressuscita controles que
                // estavam escondidos nem pede foco no celular —
                // era um voltar a mais até sair (v0.2.23). O toque
                // renova o timer de esconder sozinho.
                ultimoToque++
                if (ehTv) mostrarControles(focarPausa = true)
            }
            AcaoVoltarPlayer.ESCONDER_CONTROLES -> esconderControles()
            AcaoVoltarPlayer.SAIR -> aoVoltar()
        }
    }

    // Layout (v0.2.7): deitado o vídeo ocupa a tela toda e os
    // controles ficam sobrepostos, aparecendo ao tocar. Antes era
    // uma coluna: topo + vídeo com peso + título/faixa/Pausar/
    // ícones sem peso. Em paisagem a altura é curta, os filhos sem
    // peso eram medidos primeiro e consumiam quase tudo — sobrava
    // uma tirinha para o vídeo. Em pé: vídeo 16:9 no topo e
    // informações/controles abaixo, sem espremer o vídeo.
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(NightCores.Fundo)
            // Controle remoto: com controles escondidos, OK/seta
            // mostra E põe o foco no pausar (antes só mostrava, e o
            // foco ficava numa raiz invisível/camada de toque em
            // tela cheia — opções não navegáveis no projetor).
            // Com controles visíveis, a tecla segue o caminho
            // normal do foco e só renova o tempo de exibição.
            .onPreviewKeyEvent { evento ->
                val teclaOk = evento.key in listOf(
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter,
                )
                val teclaSeta = evento.key in listOf(
                    Key.DirectionUp, Key.DirectionDown,
                    Key.DirectionLeft, Key.DirectionRight,
                )
                when {
                    // KeyUp do OK que mostrou os controles: engole,
                    // senão ele clica no pausar recém-focado.
                    engolirOk && teclaOk &&
                        evento.type == KeyEventType.KeyUp -> {
                        engolirOk = false
                        true
                    }
                    evento.type != KeyEventType.KeyDown -> false
                    evento.key in listOf(
                        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause,
                    ) -> {
                        mostrarControles(focarPausa = true)
                        alternarPausa()
                        true
                    }
                    evento.key == Key.MediaFastForward -> {
                        mostrarControles(focarPausa = true)
                        buscar(10_000)
                        true
                    }
                    evento.key == Key.MediaRewind -> {
                        mostrarControles(focarPausa = true)
                        buscar(-10_000)
                        true
                    }
                    teclaOk || teclaSeta -> {
                        ultimoToque++
                        when {
                            !controlesVisiveis -> {
                                mostrarControles(focarPausa = true)
                                if (teclaOk) engolirOk = true
                                true
                            }
                            // OK com foco no palco (mostrou por toque):
                            // entra nos controles em vez de não fazer nada.
                            teclaOk && focoPalco -> {
                                mostrarControles(focarPausa = true)
                                engolirOk = true
                                true
                            }
                            else -> false
                        }
                    }
                    else -> false
                }
            },
    ) {
        // Palco: guarda o foco (invisível) só enquanto os controles
        // estão escondidos, para a tecla chegar aqui. Com controles
        // visíveis e foco neles, ele sai da busca de foco — nunca é
        // uma parada invisível no meio da navegação.
        Box(
            Modifier
                .align(Alignment.Center)
                .size(1.dp)
                .focusProperties {
                    canFocus = !controlesVisiveis || focoPalco
                }
                .focusRequester(focoPalcoSolicitante)
                .onFocusChanged { focoPalco = it.isFocused }
                .focusable(),
        )
        val deitado = playerDeitado(
            maxWidth.value, maxHeight.value, telaCheia, emPip,
        )
        // Reserva de margem das barras só onde o conteúdo vai
        // atrás delas: imersivo (deitado) ou Android 15+
        // (edge-to-edge forçado). Em pé no Android antigo a
        // janela já nasce abaixo das barras — reservar de novo
        // dobraria o afastamento.
        val reservarBarras = deitado || Build.VERSION.SDK_INT >= 35
        // Margem segura de TV/projetor (overscan/keystone corta a
        // borda): no projetor os controles afastam 20 dp da borda;
        // no celular, zero — a tela é a tela.
        val margemTv = if (ehTv) 20.dp else 0.dp
        // Vertical em pé ganha altura de verdade (a faixa 16:9
        // espremia o 9:16); deitado já é tela toda.
        val alturaVideo = if (ehVertical && !deitado) {
            alturaVideoVerticalEmPeDp(maxWidth.value, maxHeight.value).dp
        } else {
            alturaVideoEmPeDp(maxWidth.value, maxHeight.value).dp
        }

        // Vídeo: deitado tela toda; em pé faixa 16:9 no topo.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .then(
                    if (deitado) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier.fillMaxWidth().height(alturaVideo)
                    },
                )
                .background(NightCores.VideoFundo),
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exo
                        useController = false
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    }
                },
                update = { view ->
                    view.visibility = if (motor == Motor.MEDIA3) {
                        android.view.View.VISIBLE
                    } else {
                        android.view.View.INVISIBLE
                    }
                    view.resizeMode = when (proporcaoAtual) {
                        "Preencher" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        "Esticar" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            val mpvLocal = mpv
            if (mpvLocal != null) AndroidView(
                factory = { mpvLocal.view },
                update = {
                    it.visibility = if (motor == Motor.MPV) {
                        android.view.View.VISIBLE
                    } else {
                        android.view.View.INVISIBLE
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            // Camada de toque acima do vídeo: tocar mostra/esconde
            // os controles (pausar é no botão, com controles
            // visíveis). É gesto, não clickable: clickable em tela
            // cheia virava um alvo de foco invisível cobrindo o
            // vídeo e roubava a navegação do controle remoto.
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(estiloPlayer, ajustes.gestosPlayer) {
                        if (estiloPlayer == "Gestos" && ajustes.gestosPlayer) {
                            detectVerticalDragGestures { mudanca, arrasto ->
                                val esquerda = mudanca.position.x < size.width / 2f
                                if (esquerda) {
                                    val act = atividade
                                    if (act != null) {
                                        val lp = act.window.attributes
                                        val atual = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                        lp.screenBrightness = (atual - arrasto / size.height).coerceIn(0.05f, 1f)
                                        act.window.attributes = lp
                                        indicadorGesto = "Brilho " + (lp.screenBrightness * 100).toInt() + "%"
                                    }
                                } else {
                                    val am = contexto.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                                    if (am != null) {
                                        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                        val atual = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        val novo = (atual - (arrasto / size.height * max).toInt()).coerceIn(0, max)
                                        am.setStreamVolume(AudioManager.STREAM_MUSIC, novo, 0)
                                        indicadorGesto = "Volume " + (novo * 100 / max.coerceAtLeast(1)) + "%"
                                    }
                                }
                                ultimoToque++
                            }
                        }
                    }
                    .pointerInput(estiloPlayer, ajustes.gestosPlayer) {
                        detectTapGestures(
                            onDoubleTap = { toque ->
                                if (estiloPlayer == "Gestos" && ajustes.gestosPlayer && !pedido.aoVivo) {
                                    buscar(if (toque.x < size.width / 2f) -10_000 else 10_000)
                                    indicadorGesto = if (toque.x < size.width / 2f) "-10s" else "+10s"
                                    mostrarControles(focarPausa = ehTv)
                                }
                            },
                        ) { toque ->
                            // Centro do vídeo = pausar/retomar na
                            // hora (v0.2.19): antes o primeiro
                            // toque só abria as opções e o clique
                            // pra pausar não pausava. Fora do
                            // centro, tocar mostra/esconde.
                            val centroX = size.width / 2f
                            val centroY = size.height / 2f
                            val raioX = size.width * 0.20f
                            val raioY = size.height * 0.28f
                            val noCentro =
                                kotlin.math.abs(toque.x - centroX) <= raioX &&
                                    kotlin.math.abs(toque.y - centroY) <= raioY
                            if (noCentro) {
                                alternarPausa()
                                mostrarControles(focarPausa = ehTv)
                            } else if (controlesVisiveis && deitado) {
                                esconderControles()
                            } else if (!deitado && transporteVisivel) {
                                transporteVisivel = false
                            } else {
                                mostrarControles(focarPausa = ehTv)
                            }
                        }
                    },
            )

            // Transporte dentro do vídeo (folha): -10, pausar/tocar
            // grande no meio, +10; progresso e tempos na base.
            if (!emPip && transporteVisivel) {
                Row(
                    Modifier.align(Alignment.Center)
                        .padding(bottom = if (deitado) 110.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(36.dp),
                ) {
                    if (!pedido.aoVivo) {
                        Box(
                            Modifier.size(56.dp)
                                .focoDpad(CircleShape)
                                .clickable { buscar(-10_000) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icones.Retroceder,
                                contentDescription = "Voltar 10 segundos",
                                tint = NightCores.Texto,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }
                    Box(
                        Modifier.size(64.dp)
                            .focoDpad(CircleShape)
                            .focusRequester(focoPausaSolicitante)
                            .clickable { alternarPausa() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (pausado) Icones.Play else Icones.Pausa,
                            contentDescription =
                                if (pausado) "Tocar" else "Pausar",
                            tint = NightCores.Destaque,
                            modifier = Modifier.size(48.dp),
                        )
                    }
                    if (!pedido.aoVivo) {
                        Box(
                            Modifier.size(56.dp)
                                .focoDpad(CircleShape)
                                .clickable { buscar(10_000) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icones.Avancar,
                                contentDescription = "Avançar 10 segundos",
                                tint = NightCores.Texto,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }
                }
                if (!pedido.aoVivo && duracaoMs > 0) {
                    Column(
                        Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(
                                start = 16.dp + margemTv,
                                end = 16.dp + margemTv + reservaLateralDp(
                                    estiloPlayer, controlesVisiveis, emPip,
                                ).dp,
                                top = 6.dp,
                                // Deitado com controles, a barra
                                // inferior cobre a base do vídeo:
                                // progresso sobe pra cima dela.
                                bottom = if (deitado && controlesVisiveis) {
                                    104.dp
                                } else {
                                    6.dp
                                },
                            ),
                    ) {
                        Slider(
                            value = fracaoProgresso(
                                posicaoMs, duracaoMs, arrastando,
                            ),
                            valueRange = 0f..1f,
                            onValueChange = {
                                arrastando = it.coerceIn(0f, 1f)
                            },
                            onValueChangeFinished = {
                                val alvo = alvoBuscaMs(
                                    arrastando ?: 0f, duracaoMs,
                                )
                                runCatching {
                                    if (motor == Motor.MEDIA3) {
                                        exo?.seekTo(alvo)
                                    } else {
                                        mpv?.buscarAbsoluto(alvo / 1000)
                                    }
                                }
                                posicaoMs = alvo
                                arrastando = null
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = NightCores.Destaque,
                                activeTrackColor = NightCores.Destaque,
                                inactiveTrackColor = NightCores.Borda,
                            ),
                            modifier = Modifier.fillMaxWidth()
                                .focoDpad(FormaPilula),
                        )
                        Row(Modifier.fillMaxWidth()) {
                            Text(
                                formatarTempo(
                                    arrastando?.let {
                                        (it * duracaoMs).toLong()
                                    } ?: posicaoMs,
                                ),
                                color = NightCores.Texto,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                formatarTempo(duracaoMs),
                                color = NightCores.TextoSecundario,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
            if (pedido.aoVivo && !(deitado && controlesVisiveis)) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        // Afastado da barra de navegação/recorte
                        // mesmo quando as barras aparecem junto.
                        .then(
                            if (reservarBarras) Modifier.windowInsetsPadding(
                                InsetsCompose.navigationBarsIgnoringVisibility
                                    .union(InsetsCompose.displayCutout),
                            ) else Modifier,
                        )
                        .padding(12.dp)
                        .background(NightCores.SeloFundo.copy(alpha = 0.85f), FormaPilula)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        "● AO VIVO",
                        color = NightCores.Destaque,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (pausado && !transporteVisivel) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .padding(bottom = if (deitado) 110.dp else 0.dp)
                        .size(72.dp)
                        .background(NightCores.Destaque, CircleShape)
                        .clickable {
                            alternarPausa()
                            mostrarControles(focarPausa = ehTv)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icones.Play, contentDescription = "Tocar",
                        tint = NightCores.SobreDestaque, modifier = Modifier.size(34.dp))
                }
            }
            // Preencher/Ajustar do vídeo vertical (desenho
            // aprovado): só aparece em vídeo vertical, com os
            // controles; escolha lembrada por aparelho. Foco do
            // controle alcança os dois botões no projetor.
            if (!emPip && ehVertical && transporteVisivel) {
                Row(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(
                            start = 16.dp + margemTv,
                            end = 16.dp + margemTv,
                            bottom = if (deitado && controlesVisiveis) {
                                150.dp
                            } else {
                                58.dp
                            },
                        ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.weight(1f).heightIn(min = 44.dp)
                            .background(
                                if (preencherVertical) {
                                    NightCores.Destaque
                                } else {
                                    NightCores.Painel.copy(alpha = 0.9f)
                                },
                                FormaPilula,
                            )
                            .focoDpad(FormaPilula)
                            .clickable {
                                preencherVertical = true
                                ajustes.preencherVertical = true
                                aoSalvarAjustes()
                                ultimoToque++
                            }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Preencher tela",
                            color = if (preencherVertical) {
                                NightCores.SobreDestaque
                            } else {
                                NightCores.Texto
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }
                    Box(
                        Modifier.weight(1f).heightIn(min = 44.dp)
                            .background(
                                if (!preencherVertical) {
                                    NightCores.Destaque
                                } else {
                                    NightCores.Painel.copy(alpha = 0.9f)
                                },
                                FormaPilula,
                            )
                            .focoDpad(FormaPilula)
                            .clickable {
                                preencherVertical = false
                                ajustes.preencherVertical = false
                                aoSalvarAjustes()
                                ultimoToque++
                            }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Ajustar",
                            color = if (!preencherVertical) {
                                NightCores.SobreDestaque
                            } else {
                                NightCores.Texto
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
            // Cartão do próximo episódio nos últimos 5 s (desenho
            // aprovado): tocar vai agora, ✕ ou voltar cancela.
            if (!emPip && cartaoProximoVisivel) {
                val segundos = ((restanteMs(posicaoMs, duracaoMs) + 999) / 1000)
                    .coerceAtLeast(1)
                Row(
                    Modifier.align(Alignment.BottomEnd)
                        .padding(
                            end = 16.dp + margemTv,
                            bottom = if (deitado && controlesVisiveis) {
                                210.dp
                            } else if (ehVertical && transporteVisivel) {
                                112.dp
                            } else {
                                58.dp
                            },
                        )
                        .widthIn(max = 320.dp)
                        .background(
                            NightCores.Painel.copy(alpha = 0.95f), FormaCard,
                        )
                        .border(1.dp, NightCores.Borda, FormaCard)
                        .focoDpad(FormaCard)
                        .clickable { aoProximoEpisodio?.invoke() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(
                            "Próximo episódio em ${segundos}s" +
                                if (preResolveuProximo) " · já resolvendo" else "",
                            color = NightCores.Texto,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                        Text(
                            (pedido.proximoRotulo ?: "") +
                                " · toca pra ir agora",
                            color = NightCores.TextoSecundario,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        Modifier.size(36.dp)
                            .focoDpad(CircleShape)
                            .clickable { proximoCancelado = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "✕",
                            color = NightCores.Texto,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                    }
                }
            }
        }

        // Topo sobreposto ao vídeo: voltar, título e astro i/N.
        // Margem da barra de status/recorte reservada sempre
        // (ignorando visibilidade): no imersivo o conteúdo vai
        // atrás das barras, e sem isso título/voltar entravam
        // colados na barra de notificação ao tocar (v0.2.12).
        // Reservar sempre = sem salto quando as barras somem.
        if (!emPip && controlesVisiveis && deitado) Row(
            Modifier
                .align(Alignment.TopCenter)
                .zIndex(2f)
                .onFocusChanged { focoTopo = it.hasFocus }
                .fillMaxWidth()
                // Gradiente limpo, sem borda dura no meio do vídeo.
                .background(
                    Brush.verticalGradient(
                        listOf(
                            NightCores.Fundo.copy(alpha = 0.94f),
                            NightCores.Fundo.copy(alpha = 0.55f),
                            NightCores.Fundo.copy(alpha = 0f),
                        ),
                    ),
                )
                // Toque na faixa não cai pra camada do vídeo
                // (não esconde os controles nem pausa sem querer).
                .pointerInput(Unit) { detectTapGestures { } }
                .then(
                    if (reservarBarras) Modifier.windowInsetsPadding(
                        InsetsCompose.statusBarsIgnoringVisibility
                            .union(InsetsCompose.navigationBarsIgnoringVisibility)
                            .union(InsetsCompose.displayCutout),
                    ) else Modifier,
                )
                .padding(
                    start = 16.dp + margemTv,
                    // Termina antes da coluna Lateral: o rótulo da
                    // fonte não fica escondido atrás dela (print).
                    end = 16.dp + margemTv + if (painel != "fonte") {
                        reservaLateralDp(
                            estiloPlayer, controlesVisiveis, emPip,
                        ).dp
                    } else {
                        0.dp
                    },
                    top = 8.dp + margemTv,
                    bottom = 14.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .focoDpad(FormaPilula)
                    .clickable { aoVoltar() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icones.Voltar, contentDescription = "Voltar",
                    tint = NightCores.Texto, modifier = Modifier.size(26.dp))
            }
            Text(
                pedido.titulo,
                color = NightCores.Texto,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            fonte?.astro?.let { astro ->
                Icones.doAstro(astro)?.let { icone ->
                    Icon(
                        icone, contentDescription = null,
                        tint = NightCores.Destaque, modifier = Modifier.size(20.dp),
                    )
                }
            }
            Text(
                "${fonte?.astro.orEmpty()} ${indiceFonte + 1}/${fontes.size}",
                color = NightCores.Destaque,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                softWrap = false,
            )
        }

        // Em pé: só o voltar sobre o vídeo — título/fonte/motor
        // aparecem uma vez só, embaixo (sem duplicar 3x).
        if (!emPip && controlesVisiveis && !deitado) Box(
            Modifier
                .align(Alignment.TopStart)
                .zIndex(2f)
                .then(
                    if (reservarBarras) Modifier.windowInsetsPadding(
                        InsetsCompose.statusBarsIgnoringVisibility
                            .union(InsetsCompose.displayCutout),
                    ) else Modifier,
                )
                .padding(8.dp)
                .size(48.dp)
                .background(NightCores.Fundo.copy(alpha = 0.45f), FormaPilula)
                .focoDpad(FormaPilula)
                .clickable { aoVoltar() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icones.Voltar, contentDescription = "Voltar",
                tint = NightCores.Texto, modifier = Modifier.size(26.dp))
        }

        // Parte de baixo: deitado é faixa sobreposta ao vídeo;
        // em pé ocupa o espaço abaixo do vídeo.
        if (!emPip && (!deitado || controlesVisiveis)) Column(
            Modifier
                .align(Alignment.BottomCenter)
                .onFocusChanged { focoBaixo = it.hasFocus }
                .fillMaxWidth()
                .then(
                    if (deitado) {
                        Modifier
                            .then(
                                if (painel != null) {
                                    // Painel aberto deitado: folha
                                    // opaca — vídeo não vaza por
                                    // trás dos botões (print).
                                    Modifier.background(
                                        NightCores.Fundo,
                                        RoundedCornerShape(
                                            topStart = 20.dp,
                                            topEnd = 20.dp,
                                        ),
                                    )
                                } else {
                                    Modifier.background(
                                        Brush.verticalGradient(
                                            listOf(
                                                NightCores.Fundo
                                                    .copy(alpha = 0f),
                                                NightCores.Fundo
                                                    .copy(alpha = 0.72f),
                                                NightCores.Fundo
                                                    .copy(alpha = 0.96f),
                                            ),
                                        ),
                                    )
                                },
                            )
                            .pointerInput(Unit) {
                                detectTapGestures { }
                            }
                    } else {
                        Modifier
                            .fillMaxHeight()
                            .padding(top = alturaVideo)
                            .background(NightCores.Fundo)
                    },
                )
                // Idem embaixo: margem da barra de navegação
                // reservada sempre — antes dependia da barra
                // visível e os botões entravam colados nela.
                .then(
                    if (reservarBarras) Modifier.windowInsetsPadding(
                        InsetsCompose.navigationBarsIgnoringVisibility
                            .union(InsetsCompose.displayCutout),
                    ) else Modifier,
                )
                .then(
                    if (deitado) {
                        // Deitado a faixa rola dentro de um teto:
                        // cartão de erro/painel nunca esmaga as
                        // ações nem ocupa a tela toda.
                        Modifier
                            .heightIn(max = maxHeight * 0.84f)
                            .verticalScroll(rolagemBaixo)
                    } else {
                        Modifier.verticalScroll(rolagemBaixo)
                    },
                )
                // Estilo Lateral: o conteúdo encolhe pela largura
                // da coluna de ferramentas — nada passa por baixo
                // dela (v0.2.22, print cortando "Trocar fonte").
                .padding(
                    start = 16.dp + margemTv,
                    end = 16.dp + margemTv + reservaLateralDp(
                        estiloPlayer, controlesVisiveis, emPip,
                    ).dp,
                    top = if (deitado && painel != null) 16.dp else 10.dp,
                    bottom = 28.dp + margemTv,
                ),
        ) {
            if (!deitado) {
                Text(
                    pedido.titulo,
                    color = NightCores.Texto,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pedido.subtitulo,
                    color = NightCores.TextoSecundario,
                    fontSize = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Cartão da fonte (folha): só qual fonte está, sem
            // narrar o que está fazendo ("tentando…" saiu a pedido
            // do usuário). Erro de verdade aparece nomeado abaixo.
            if (ajustes.mostrarIndicadorFonte) Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = if (deitado) 0.dp else 12.dp)
                    .background(NightCores.Painel, FormaCard)
                    .padding(horizontal = 16.dp, vertical = if (deitado) 8.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(10.dp)
                        .background(NightCores.Destaque, CircleShape),
                )
                Text(
                    (fonte?.let { rotuloFonte(it, !pedido.aoVivo) }
                        ?: "") +
                        " · ${if (motor == Motor.MEDIA3) "Media3" else "mpv"}",
                    color = NightCores.Texto,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Trocar fonte",
                    color = NightCores.Destaque,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .focoDpad(FormaPilula)
                        .clickable {
                            painel = if (painel == "fonte") null else "fonte"
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
            avisoMotor?.let { aviso ->
                Text(
                    aviso,
                    color = NightCores.Destaque,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            // Fonte falhou (folha): só quando nenhuma tocou de
            // verdade — nomeia, e oferece motor/próxima/todas.
            val nenhumaTocou = estado.contains("nenhuma") ||
                estado.contains("não tocou")
            if (nenhumaTocou && !terminou) {
                Column(
                    Modifier.fillMaxWidth()
                        .padding(top = if (deitado) 6.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(
                        if (deitado) 6.dp else 10.dp,
                    ),
                ) {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(NightCores.Painel, FormaCard)
                            .padding(
                                horizontal = 16.dp,
                                vertical = if (deitado) 8.dp else 14.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(
                            if (deitado) 2.dp else 6.dp,
                        ),
                    ) {
                        Text(
                            (fonte?.let {
                                rotuloFonte(it, !pedido.aoVivo)
                            } ?: "") + " não respondeu",
                            color = NightCores.Erro,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                        )
                        Text(
                            estado,
                            color = NightCores.TextoSecundario,
                            fontSize = 14.sp,
                        )
                    }
                    BotaoPrimario(
                        if (motor == Motor.MEDIA3) {
                            "Usar mpv"
                        } else {
                            "Usar Media3"
                        },
                        Modifier.fillMaxWidth(),
                        alturaMinima = if (deitado) 42 else 52,
                        habilitado = MpvEngine.disponivel ||
                            motor == Motor.MPV,
                    ) {
                        tentativas.clear()
                        fontesTentadas.remove(indiceFonte)
                        motor = if (motor == Motor.MEDIA3) {
                            Motor.MPV
                        } else {
                            Motor.MEDIA3
                        }
                        if (resolvida == null) tentativaManual++
                        ultimoToque++
                    }
                    BotaoSecundario(
                        "Próxima fonte",
                        Modifier.fillMaxWidth(),
                        alturaMinima = if (deitado) 42 else 52,
                        habilitado = ordemCiclo.size > 1,
                    ) {
                        val posicao = ordemCiclo.indexOf(indiceFonte)
                        val alvo = ordemCiclo[
                            (posicao + 1).mod(ordemCiclo.size)
                        ]
                        tentativas.clear()
                        fontesTentadas.clear()
                        ordemCiclo = ordemCicloFontes(fontes, alvo)
                        indiceFonte = alvo
                        motor = motorInicial()
                        ultimoErro = null
                        tentativaManual++
                        ultimoToque++
                    }
                    BotaoSecundario(
                        "Ver todas as fontes",
                        Modifier.fillMaxWidth(),
                        alturaMinima = if (deitado) 42 else 52,
                    ) { painel = "fonte" }
                }
            }
            if (terminou && pedido.proximoRotulo != null &&
                aoProximoEpisodio != null && !proximoCancelado
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Próximo episódio",
                        color = NightCores.Texto,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                    )
                    if (ajustes.proximoAutomatico) {
                        TextoSecundario("Começa em $contagemProximo s")
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .background(NightCores.Painel, FormaCard)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            Modifier.size(width = 86.dp, height = 56.dp)
                                .background(
                                    NightCores.Selecionado, FormaCard,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icones.Play, contentDescription = null,
                                tint = NightCores.Destaque,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Text(
                            pedido.proximoRotulo,
                            color = NightCores.Texto,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (ajustes.proximoAutomatico) Box(
                        Modifier.fillMaxWidth().height(5.dp)
                            .background(NightCores.Borda, FormaPilula),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(
                                    (5 - contagemProximo) / 5f,
                                )
                                .height(5.dp)
                                .background(
                                    NightCores.Destaque, FormaPilula,
                                ),
                        )
                    }
                    BotaoPrimario(
                        "Reproduzir agora", Modifier.fillMaxWidth(),
                        icone = Icones.Play, focoInicial = true,
                    ) { aoProximoEpisodio.invoke() }
                    BotaoSecundario("Cancelar", Modifier.fillMaxWidth()) {
                        proximoCancelado = true
                    }
                }
            }
            if (!deitado && !MpvEngine.disponivel) {
                Text(
                    "Neste Android o mpv de reserva não roda (exige Android 8+); fica só o Media3.",
                    color = NightCores.TextoSecundario,
                    fontSize = 12.sp,
                )
            }
            // Ações em círculos da folha, dividindo a largura —
            // nada cortado na borda. Motor troca Media3/mpv aqui.
            fun trocarMotor() {
                if (estado == "tocando") voltarParaMotor = motor
                tentativas.clear()
                fontesTentadas.remove(indiceFonte)
                motor = if (motor == Motor.MEDIA3) {
                    Motor.MPV
                } else {
                    Motor.MEDIA3
                }
                if (resolvida == null) tentativaManual++
                ultimoToque++
            }
            if (estiloPlayer != "Lateral" && estiloPlayer != "Gestos") Row(
                Modifier.fillMaxWidth().padding(top = if (deitado) 6.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                if (pedido.aoVivo) {
                    AcaoPlayer(
                        if (favorito) Icones.CoracaoCheio else Icones.Coracao,
                        "Favoritar",
                        modifier = Modifier.weight(1f), compacto = true,
                    ) { aoAlternarFavorito() }
                    if (pipSuportado) {
                        AcaoPlayer(
                            Icones.JanelaFlutuante, "Janelinha",
                            modifier = Modifier.weight(1f), compacto = true,
                        ) {
                            runCatching {
                                atividade?.enterPictureInPictureMode(
                                    br.night.proto.PonteJanelaFlutuante
                                        .parametros(
                                            contexto, pausado,
                                            entradaAutomatica = false,
                                        ),
                                )
                            }
                        }
                    }
                    AcaoPlayer(
                        Icones.Tv, "Canais",
                        modifier = Modifier.weight(1f), compacto = true,
                    ) {
                        painel = if (painel == "canais") null else "canais"
                    }
                    AcaoPlayer(
                        Icones.Atualizar,
                        if (motor == Motor.MEDIA3) "Motor mpv" else "Motor Media3",
                        modifier = Modifier.weight(1f), compacto = true,
                    ) { trocarMotor() }
                    AcaoPlayer(
                        Icones.TelaCheia, "Tela",
                        modifier = Modifier.weight(1f), compacto = true,
                    ) { alternarTelaCheia() }
                } else {
                    if (pedido.rotuloExtra == "Episódios") {
                        AcaoPlayer(
                            Icones.Listas, "Episód.",
                            modifier = Modifier.weight(1f), compacto = true,
                        ) {
                            painel = if (painel == "detalhes") {
                                null
                            } else {
                                "detalhes"
                            }
                        }
                    }
                    AcaoPlayer(
                        Icones.Legenda, "Áudio",
                        modifier = Modifier.weight(1f), compacto = true,
                    ) {
                        lerFaixas()
                        painel = if (painel == "faixas") null else "faixas"
                    }
                    AcaoPlayer(
                        Icones.Fonte, "Fonte",
                        modifier = Modifier.weight(1f), compacto = true,
                    ) {
                        painel = if (painel == "fonte") null else "fonte"
                    }
                    AcaoPlayer(
                        Icones.Atualizar,
                        if (motor == Motor.MEDIA3) "Motor mpv" else "Motor Media3",
                        modifier = Modifier.weight(1f), compacto = true,
                    ) { trocarMotor() }
                    AcaoPlayer(
                        Icones.TelaCheia, "Tela",
                        modifier = Modifier.weight(1f), compacto = true,
                    ) { alternarTelaCheia() }
                    if (pedido.rotuloExtra != "Episódios") {
                        AcaoPlayer(
                            Icones.Detalhes, "Info",
                            modifier = Modifier.weight(1f), compacto = true,
                        ) {
                            painel = if (painel == "detalhes") {
                                null
                            } else {
                                "detalhes"
                            }
                        }
                    }
                }
            }
            // Trocar de canal / A seguir (folha, em pé): próximo da
            // lista ou próximo episódio, sem inventar parecido.
            if (!deitado && painel == null) {
                if (pedido.aoVivo && pedido.todosCanais.size > 1) {
                    val indiceAtual = pedido.todosCanais.indexOfFirst {
                        it.nome == pedido.titulo &&
                            it.categoria == pedido.categoriaAtual
                    }
                    // Próximos canais da lista (não só um): a área
                    // abaixo do vídeo não fica um vão morto depois
                    // do primeiro cartão (v0.2.22).
                    val proximosCanais = (1..6).map { passo ->
                        pedido.todosCanais[
                            (indiceAtual + passo)
                                .mod(pedido.todosCanais.size)
                        ]
                    }.distinctBy { it.nome + "|" + it.categoria }
                    Column(
                        Modifier.padding(top = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextoSecundario("Trocar de canal")
                        proximosCanais.forEach { canalProximo ->
                            Box {
                                CardCanal(canalProximo, compacto = true) {
                                    aoTrocarCanal(canalProximo)
                                }
                            }
                        }
                    }
                }
                if (!pedido.aoVivo && pedido.proximoRotulo != null &&
                    !terminou
                ) {
                    Column(
                        Modifier.padding(top = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextoSecundario("A seguir")
                        Row(
                            Modifier.fillMaxWidth()
                                .background(NightCores.Painel, FormaCard)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(width = 86.dp, height = 56.dp)
                                    .background(
                                        NightCores.Selecionado, FormaCard,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icones.Play, contentDescription = null,
                                    tint = NightCores.Destaque,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Text(
                                pedido.proximoRotulo,
                                color = NightCores.Texto,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                            )
                        }
                    }
                }
            }

            // Painel (fonte/detalhes/canais): deitado rola dentro de
            // um teto sobre o vídeo; em pé usa o espaço que sobra.
            when (painel) {
                // Sem rolagem própria: painel dentro da coluna que
                // já rola = rolagem aninhada travando a de fora.
                // Quem rola é a parte de baixo inteira, uma só.
                "detalhes", "faixas" -> Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (painel == "faixas") {
                        Text(
                            "Áudio e legenda",
                            color = NightCores.Texto,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                        )
                        if (faixasAudio.size > 1) {
                            TextoSecundario("Áudio")
                            faixasAudio.forEach { faixa ->
                                LinhaFaixa(faixa) { selecionarFaixa(faixa) }
                            }
                        }
                        if (faixasLegenda.isNotEmpty()) {
                            TextoSecundario("Legenda")
                            LinhaFaixa(
                                FaixaMidia(
                                    "legenda", null, "Desligada",
                                    faixasLegenda.none { it.selecionada }, -1, -1,
                                ),
                            ) { desligarLegenda() }
                            faixasLegenda.forEach { faixa ->
                                LinhaFaixa(faixa) { selecionarFaixa(faixa) }
                            }
                        }
                        if (!mostrarBotaoFaixas(faixasAudio, faixasLegenda)) {
                            TextoSecundario(
                                "Esta fonte não traz áudio ou legenda " +
                                    "extra neste motor.",
                            )
                        }
                    }
                    if (painel == "detalhes") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // Título não duplica em nenhuma
                            // orientação: em pé está logo acima,
                            // deitado está na faixa do topo.
                            Text(
                                listOf(
                                    if (deitado) pedido.subtitulo else "",
                                    "Fonte ${indiceFonte + 1}/${fontes.size} · " +
                                        fonte?.astro.orEmpty(),
                                    "Motor " +
                                        if (motor == Motor.MEDIA3) "Media3" else "mpv",
                                    estado,
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                color = NightCores.TextoSecundario,
                                fontSize = 14.sp,
                            )
                            // Detalhe do último erro inteiro aqui
                            // (sem maxLines: não corta, não duplica a
                            // mensagem curta da faixa).
                            ultimoErro?.let { erro ->
                                Text(
                                    "Último erro: $erro",
                                    color = NightCores.TextoSecundario,
                                    fontSize = 14.sp,
                                )
                            }
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(10.dp),
                            ) {
                                BotaoSecundario(
                                    "Proporção · " + when (proporcao) {
                                        "Automática" -> "Auto"
                                        else -> proporcao
                                    },
                                    Modifier.weight(1f),
                                    alturaMinima = if (deitado) 50 else 56,
                                ) {
                                    proporcao = when (proporcao) {
                                        "Automática" -> "Preencher"
                                        "Preencher" -> "Esticar"
                                        else -> "Automática"
                                    }
                                }
                                BotaoSecundario(
                                    if (favorito) {
                                        "Favoritado"
                                    } else {
                                        "Favoritar"
                                    },
                                    Modifier.weight(1f),
                                    alturaMinima = if (deitado) 50 else 56,
                                ) { aoAlternarFavorito() }
                            }
                            if (pipSuportado) {
                                BotaoSecundario(
                                    "Janelinha (PiP)",
                                    Modifier.fillMaxWidth(),
                                    alturaMinima = if (deitado) 50 else 56,
                                ) {
                                    runCatching {
                                        atividade
                                            ?.enterPictureInPictureMode(
                                                br.night.proto
                                                    .PonteJanelaFlutuante
                                                    .parametros(
                                                        contexto, pausado,
                                                        entradaAutomatica =
                                                            false,
                                                    ),
                                            )
                                    }
                                }
                            }
                        }
                    }
                }
                "canais" -> {
                    // Atalho de canais (v0.2.8): categorias para
                    // trocar (não só a atual), busca em todos e o
                    // canal tocando marcado. Selecionar troca direto
                    // no player, mantendo tela cheia/orientação —
                    // sem passar pelo detalhe.
                    val categorias = remember(pedido.todosCanais) {
                        categoriasDeCanais(pedido.todosCanais)
                    }
                    val visiveis = remember(
                        pedido.todosCanais, categoriaPainel, buscaCanais,
                    ) {
                        filtrarCanaisPainel(
                            pedido.todosCanais, categoriaPainel, buscaCanais,
                        )
                    }
                    val gerenciadorFoco = LocalFocusManager.current
                    EsconderTecladoAoSair()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .then(
                                if (deitado) {
                                    Modifier.heightIn(max = 300.dp)
                                } else {
                                    Modifier.heightIn(max = 460.dp)
                                },
                            ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = buscaCanais,
                            onValueChange = {
                                buscaCanais = it
                                ultimoToque++
                            },
                            label = { Text("Buscar em todos os canais") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Search,
                            ),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    gerenciadorFoco.moveFocus(
                                        FocusDirection.Down,
                                    )
                                },
                            ),
                            trailingIcon = {
                                if (buscaCanais.isNotEmpty()) {
                                    Box(
                                        Modifier.size(48.dp)
                                            .focoDpad(FormaPilula)
                                            .clickable { buscaCanais = "" },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icones.Fechar,
                                            contentDescription = "Limpar busca",
                                            tint = NightCores.TextoSecundario,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                                .esconderTecladoAoPerderFoco(),
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item {
                                Chip(
                                    "Todas", pedido.todosCanais.size,
                                    categoriaPainel == null && buscaCanais.isBlank(),
                                    solicitarFoco = categoriaPainel == null,
                                    chaveFoco = versaoFocoCategoriaPainel,
                                ) {
                                    categoriaPainel = null
                                    buscaCanais = ""
                                    ultimoToque++
                                }
                            }
                            items(categorias, key = { it.first }) { (nome, qtd) ->
                                Chip(
                                    nome, qtd,
                                    categoriaPainel == nome &&
                                        buscaCanais.isBlank(),
                                    solicitarFoco = categoriaPainel == nome,
                                    chaveFoco = versaoFocoCategoriaPainel,
                                ) {
                                    categoriaPainel = nome
                                    buscaCanais = ""
                                    ultimoToque++
                                }
                            }
                        }
                        if (visiveis.isEmpty()) {
                            Text(
                                "Nenhum canal encontrado.",
                                color = NightCores.TextoSecundario,
                                fontSize = 14.sp,
                            )
                        }
                        LazyColumn(
                            Modifier.fillMaxWidth().weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(
                                visiveis,
                                key = { i, c -> "$i|" + c.nome + "|" + c.categoria },
                            ) { _, canal ->
                                val tocando = canal.nome == pedido.titulo &&
                                    canal.categoria == pedido.categoriaAtual
                                Box {
                                    CardCanal(canal, compacto = true) {
                                        aoTrocarCanal(canal)
                                    }
                                    if (tocando) {
                                        Text(
                                            "● Tocando",
                                            color = NightCores.Destaque,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(top = 6.dp, end = 12.dp)
                                                .background(
                                                    NightCores.SeloFundo.copy(
                                                        alpha = 0.9f,
                                                    ),
                                                    FormaPilula,
                                                )
                                                .padding(
                                                    horizontal = 8.dp,
                                                    vertical = 2.dp,
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Estilo B: ferramentas em coluna à direita, no espaço
        // reservado dela (o conteúdo de baixo encolhe — ver
        // reservaLateralDp). Margem das barras do sistema
        // reservada: deitado a navegação fica à direita e cortava
        // os ícones quando aparecia junto com os controles.
        // Deitado os itens encolhem: 5 x 80 dp não cabem na
        // altura curta e a coluna vazava pelas bordas.
        if (!emPip && estiloPlayer == "Lateral" && controlesVisiveis &&
            painel != "fonte"
        ) Column(
            Modifier.align(Alignment.CenterEnd)
                .zIndex(3f)
                .then(
                    if (reservarBarras) Modifier.windowInsetsPadding(
                        InsetsCompose.statusBarsIgnoringVisibility
                            .union(InsetsCompose.navigationBarsIgnoringVisibility)
                            .union(InsetsCompose.displayCutout),
                    ) else Modifier,
                )
                .padding(end = 8.dp + margemTv)
                .background(NightCores.Fundo.copy(alpha = 0.96f), FormaCard)
                .border(1.dp, NightCores.Borda, FormaCard)
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(if (deitado) 2.dp else 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val alturaAcao = if (deitado) 56 else 80
            AcaoPlayer(Icones.Legenda, "Áudio", compacto = true, alturaMinima = alturaAcao, modifier = Modifier.width(56.dp)) { lerFaixas(); painel = if (painel == "faixas") null else "faixas" }
            AcaoPlayer(Icones.Fonte, "Fonte", compacto = true, alturaMinima = alturaAcao, modifier = Modifier.width(56.dp)) { painel = if (painel == "fonte") null else "fonte" }
            AcaoPlayer(Icones.Atualizar, "Motor", compacto = true, alturaMinima = alturaAcao, modifier = Modifier.width(56.dp)) {
                tentativas.clear(); fontesTentadas.remove(indiceFonte)
                motor = if (motor == Motor.MEDIA3) Motor.MPV else Motor.MEDIA3
                if (resolvida == null) tentativaManual++; ultimoToque++
            }
            AcaoPlayer(Icones.TelaCheia, "Tela", compacto = true, alturaMinima = alturaAcao, modifier = Modifier.width(56.dp)) { alternarTelaCheia() }
            AcaoPlayer(Icones.Detalhes, "Info", compacto = true, alturaMinima = alturaAcao, modifier = Modifier.width(56.dp)) { painel = if (painel == "detalhes") null else "detalhes" }
        }
        // Estilo C: só Opções + indicador de gesto.
        // Opções no canto superior direito, abaixo da faixa do
        // topo deitado e ao lado do voltar em pé: nunca sobrepõe
        // a barra inferior nem o "Trocar fonte" (print v0.2.22).
        if (!emPip && estiloPlayer == "Gestos" && transporteVisivel &&
            painel == null
        ) Box(
            Modifier.align(Alignment.TopEnd)
                .zIndex(3f)
                .then(
                    if (reservarBarras) Modifier.windowInsetsPadding(
                        InsetsCompose.statusBarsIgnoringVisibility
                            .union(InsetsCompose.navigationBarsIgnoringVisibility)
                            .union(InsetsCompose.displayCutout),
                    ) else Modifier,
                )
                .padding(
                    end = 14.dp + margemTv,
                    top = (if (deitado) 84.dp else 14.dp) + margemTv,
                )
                .background(NightCores.Fundo.copy(alpha = 0.92f), FormaPilula)
                .border(1.dp, NightCores.Borda, FormaPilula)
                .focoDpad(FormaPilula)
                .clickable { painel = if (painel == "detalhes") null else "detalhes"; mostrarControles(focarPausa = ehTv) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) { Text("··· Opções", color = NightCores.Destaque, fontWeight = FontWeight.Bold) }
        indicadorGesto?.let { texto ->
            Box(
                Modifier.align(Alignment.Center).padding(bottom = 120.dp)
                    .background(NightCores.Fundo.copy(alpha = 0.65f), FormaPilula)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) { Text(texto, color = NightCores.Texto, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
            LaunchedEffect(texto, ultimoToque) { delay(900); indicadorGesto = null }
        }
        // Folha inferior de fontes/áudio/info (v0.2.23): opaca,
        // largura total, abraçando o conteúdo — a gaveta lateral
        // ocupava a altura toda com um vão enorme vazio embaixo
        // e uma faixinha do fundo vazando na esquerda (print).
        // Deitado/projetor a folha centra com largura máxima e o
        // conteúdo rola dentro do teto. Tocar no véu ou voltar
        // fecha a folha primeiro.
        if (!emPip && (painel == "fonte" ||
                (estiloPlayer == "Dividido" &&
                    painel in listOf("faixas", "detalhes")))
        ) {
            Box(
                Modifier.fillMaxSize()
                    .zIndex(4f)
                    .background(
                        androidx.compose.ui.graphics.Color.Black
                            .copy(alpha = 0.55f),
                    )
                    .pointerInput(Unit) {
                        detectTapGestures { painel = null }
                    },
            )
            Column(
            Modifier
                .align(Alignment.BottomCenter)
                .zIndex(5f)
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .heightIn(
                    max = alturaMaxFolhaDp(
                        deitado, maxHeight.value,
                    ).dp,
                )
                .background(
                    NightCores.Fundo,
                    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                )
                .border(
                    1.dp, NightCores.Borda,
                    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                )
                .pointerInput(Unit) { detectTapGestures { } }
                .then(
                    if (reservarBarras) Modifier.windowInsetsPadding(
                        InsetsCompose.navigationBarsIgnoringVisibility
                            .union(InsetsCompose.displayCutout),
                    ) else Modifier,
                )
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp + margemTv,
                    end = 16.dp + margemTv,
                    top = 10.dp,
                    bottom = 20.dp + margemTv,
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Alça da folha: sinal de que abraça o conteúdo e
            // fecha tocando fora/voltar.
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 44.dp, height = 5.dp)
                    .background(NightCores.Borda, FormaPilula),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    "Fechar",
                    color = NightCores.Destaque,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .focoDpad(FormaPilula)
                        .clickable { painel = null }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            if (estiloPlayer == "Dividido") Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf("fonte" to "Fontes", "faixas" to "Áudio", "detalhes" to "Info").forEach { (id, rotulo) ->
                    Text(rotulo, color = if (painel == id) NightCores.Destaque else NightCores.TextoSecundario,
                        fontWeight = FontWeight.Bold, fontSize = 16.sp,
                        modifier = Modifier.focoDpad(FormaPilula).clickable { if (id == "faixas") lerFaixas(); painel = id }.padding(6.dp))
                }
            }
            if (painel == "fonte") {
                    // Mesmo seletor do detalhe: abas de áudio com
                    // contagem, menu suspenso e Testar fontes ao lado.
                    // Trocar de fonte aqui não sai do vídeo.
                    SeletorFontes(
                        fontes = fontes,
                        selecionada = indiceFonte,
                        astroLembrado = pedido.astroLembrado,
                        receitas = receitas,
                        motorReceita = motorReceita,
                        audioPadrao = ajustes.audioPadrao,
                        rotuloAtiva = "Tocando",
                        focoInicial = true,
                        comAudio = !pedido.aoVivo,
                        titulo = if (pedido.aoVivo) {
                            "Fontes de ${pedido.titulo}"
                        } else {
                            "Áudio e fonte"
                        },
                        aoTocarSelecionada = { painel = null },
                    ) { indice ->
                        tentativas.clear()
                        fontesTentadas.clear()
                        ordemCiclo = ordemCicloFontes(fontes, indice)
                        indiceFonte = indice
                        motor = motorInicial()
                        ultimoErro = null
                        tentativaManual++
                        ultimoToque++
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .background(NightCores.Painel, FormaCard)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Trocar de fonte se falhar",
                            color = NightCores.Texto,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f),
                        )
                        androidx.compose.material3.Switch(
                            checked = ajustes.trocaAutomatica,
                            onCheckedChange = {
                                ajustes.trocaAutomatica = it
                                aoSalvarAjustes()
                            },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotaoSecundario(
                            if (motor == Motor.MEDIA3) "Usar mpv" else "Usar Media3",
                            Modifier.weight(1f),
                        ) {
                            tentativas.clear()
                            fontesTentadas.remove(indiceFonte)
                            motor = if (motor == Motor.MEDIA3) Motor.MPV else Motor.MEDIA3
                            // Sem endereço resolvido (resolução falhou),
                            // trocar de motor sozinho não tenta nada:
                            // resolve de novo.
                            if (resolvida == null) tentativaManual++
                            ultimoToque++
                        }
                        BotaoSecundario(
                            "Próxima fonte",
                            Modifier.weight(1f),
                            habilitado = ordemCiclo.size > 1,
                        ) {
                            // Próxima do ciclo (mesmo áudio, dando a
                            // volta); seleção manual reinicia o ciclo
                            // a partir dela.
                            val posicao = ordemCiclo.indexOf(indiceFonte)
                            val alvo = ordemCiclo[
                                (posicao + 1).mod(ordemCiclo.size)
                            ]
                            tentativas.clear()
                            fontesTentadas.clear()
                            ordemCiclo = ordemCicloFontes(fontes, alvo)
                            indiceFonte = alvo
                            motor = motorInicial()
                            ultimoErro = null
                            tentativaManual++
                            ultimoToque++
                        }
                    }
            }
            if (estiloPlayer == "Dividido" && painel == "faixas") {
                Text("Áudio e legenda", color = NightCores.Texto, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                if (faixasAudio.size > 1) {
                    TextoSecundario("Áudio")
                    faixasAudio.forEach { faixa -> LinhaFaixa(faixa) { selecionarFaixa(faixa) } }
                }
                if (faixasLegenda.isNotEmpty()) {
                    TextoSecundario("Legenda")
                    LinhaFaixa(
                        FaixaMidia(
                            "legenda", null, "Desligada",
                            faixasLegenda.none { it.selecionada }, -1, -1,
                        ),
                    ) { desligarLegenda() }
                    faixasLegenda.forEach { faixa -> LinhaFaixa(faixa) { selecionarFaixa(faixa) } }
                }
                if (!mostrarBotaoFaixas(faixasAudio, faixasLegenda)) TextoSecundario("Esta fonte não traz áudio ou legenda extra neste motor.")
            }
            if (estiloPlayer == "Dividido" && painel == "detalhes") {
                // Sem título duplicado (já está no topo/abaixo do
                // vídeo) e com as mesmas ações do Info dos outros
                // estilos — antes era só texto, sem botão nenhum.
                TextoSecundario(
                    listOf(
                        pedido.subtitulo,
                        "Fonte ${indiceFonte + 1}/${fontes.size} · " +
                            fonte?.astro.orEmpty(),
                        "Motor " +
                            if (motor == Motor.MEDIA3) "Media3" else "mpv",
                        estado,
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                )
                ultimoErro?.let { erro ->
                    TextoSecundario("Último erro: $erro")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BotaoSecundario(
                        "Proporção · " + when (proporcao) {
                            "Automática" -> "Auto"
                            else -> proporcao
                        },
                        Modifier.weight(1f),
                        alturaMinima = if (deitado) 50 else 56,
                    ) {
                        proporcao = when (proporcao) {
                            "Automática" -> "Preencher"
                            "Preencher" -> "Esticar"
                            else -> "Automática"
                        }
                    }
                    BotaoSecundario(
                        if (favorito) "Favoritado" else "Favoritar",
                        Modifier.weight(1f),
                        alturaMinima = if (deitado) 50 else 56,
                    ) { aoAlternarFavorito() }
                }
                if (pipSuportado) {
                    BotaoSecundario(
                        "Janelinha (PiP)",
                        Modifier.fillMaxWidth(),
                        alturaMinima = if (deitado) 50 else 56,
                    ) {
                        runCatching {
                            atividade?.enterPictureInPictureMode(
                                br.night.proto.PonteJanelaFlutuante
                                    .parametros(
                                        contexto, pausado,
                                        entradaAutomatica = false,
                                    ),
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun LinhaFaixa(faixa: FaixaMidia, aoClicar: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                if (faixa.selecionada) NightCores.Selecionado
                else NightCores.Painel,
                FormaCard,
            )
            .focoDpad()
            .clickable { aoClicar() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            faixa.rotulo,
            color = NightCores.Texto,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
        )
        if (faixa.selecionada) {
            Text(
                "Atual",
                color = NightCores.Destaque,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun AcaoPlayer(
    icone: androidx.compose.ui.graphics.vector.ImageVector,
    rotulo: String,
    solicitanteFoco: FocusRequester? = null,
    modifier: Modifier = Modifier,
    compacto: Boolean = false,
    alturaMinima: Int = if (compacto) 80 else 92,
    aoClicar: () -> Unit,
) {
    Column(
        modifier
            .heightIn(min = alturaMinima.dp)
            .focoDpad(FormaCard)
            .then(
                if (solicitanteFoco != null) {
                    Modifier.focusRequester(solicitanteFoco)
                } else {
                    Modifier
                },
            )
            .clickable { aoClicar() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier.size(if (compacto) 42.dp else 54.dp)
                .border(1.dp, NightCores.Borda, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icone, contentDescription = rotulo, tint = NightCores.Texto,
                modifier = Modifier.size(if (compacto) 20.dp else 24.dp))
        }
        Text(
            rotulo, color = NightCores.TextoSecundario,
            fontSize = if (compacto) 11.sp else 12.sp,
            // "Motor Media3" não cabe numa linha na fatia dele:
            // quebra em duas ("Motor" / "Media3") sem cortar.
            lineHeight = 13.sp, maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

private fun formatarTempo(ms: Long): String {
    val totalSeg = ms / 1000
    val h = totalSeg / 3600
    val m = (totalSeg % 3600) / 60
    val s = totalSeg % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun tocarExo(
    contexto: android.content.Context,
    exo: ExoPlayer,
    fonte: Fonte,
    resolvida: FonteResolvida,
    posicaoInicialMs: Long,
) {
    val http = DefaultHttpDataSource.Factory()
        .setUserAgent(resolvida.agente ?: Http.UA_NAVEGADOR)
        .setDefaultRequestProperties(resolvida.cabecalhos)
        .setAllowCrossProtocolRedirects(true)
    val fabrica = DefaultMediaSourceFactory(contexto).setDataSourceFactory(http)
    fonte.chave?.let { chave ->
        val json = jsonClearKey(chave)
        if (json != null) {
            fabrica.setDrmSessionManagerProvider {
                DefaultDrmSessionManager.Builder()
                    .setUuidAndExoMediaDrmProvider(
                        C.CLEARKEY_UUID,
                        FrameworkMediaDrm.DEFAULT_PROVIDER,
                    )
                    .build(LocalMediaDrmCallback(json.toByteArray(Charsets.UTF_8)))
            }
        }
    }
    val item = MediaItem.Builder()
        .setUri(resolvida.endereco)
        .setMimeType(mimeDe(resolvida.manifesto))
        .build()
    exo.setMediaSource(fabrica.createMediaSource(item))
    exo.prepare()
    if (posicaoInicialMs > 0) exo.seekTo(posicaoInicialMs)
    exo.playWhenReady = true
}

/**
 * Mime pelo manifesto EFETIVO da fonte resolvida (receita > lista >
 * extensão): HLS disfarçado de .txt entra como HLS, não como
 * progressivo — sem isso o Media3 recusava a fonte que resolvia.
 */
private fun mimeDe(manifesto: String?): String? = when (manifesto) {
    "hls" -> MimeTypes.APPLICATION_M3U8
    "dash" -> MimeTypes.APPLICATION_MPD
    "ts" -> "video/mp2t"
    else -> null
}

private fun jsonClearKey(chave: String): String? {
    val (kidHex, keyHex) = chave.split(":").takeIf { it.size == 2 } ?: return null
    fun hexParaBase64Url(hex: String): String {
        val bytes = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
    }
    return JSONObject()
        .put(
            "keys",
            JSONArray().put(
                JSONObject()
                    .put("kty", "oct")
                    .put("kid", hexParaBase64Url(kidHex))
                    .put("k", hexParaBase64Url(keyHex)),
            ),
        )
        .put("type", "temporary")
        .toString()
}

/**
 * Barras do sistema no player. [imersivo] = deitado/tela cheia:
 * conteúdo atrás das barras (sem pular quando elas aparecem) e
 * barras escondidas, salvo quando [mostrar] (controles visíveis).
 * Fora do imersivo restaura o normal. API 30+ usa o controlador
 * novo (deslizar da borda mostra transitório, gesto de voltar
 * segue funcionando); Android 7–10 usa as flags clássicas com
 * IMMERSIVE_STICKY, pelo mesmo motivo.
 */
internal fun aplicarBarrasSistema(
    atividade: Activity,
    imersivo: Boolean,
    mostrar: Boolean,
) {
    val janela = atividade.window ?: return
    if (Build.VERSION.SDK_INT >= 30) {
        janela.setDecorFitsSystemWindows(!imersivo)
        val controlador = janela.insetsController ?: return
        controlador.systemBarsBehavior =
            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val barras = WindowInsets.Type.statusBars() or
            WindowInsets.Type.navigationBars()
        if (imersivo && !mostrar) controlador.hide(barras)
        else controlador.show(barras)
    } else {
        @Suppress("DEPRECATION")
        janela.decorView.systemUiVisibility = if (imersivo) {
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (!mostrar) {
                flags = flags or View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            }
            flags
        } else {
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }
}
