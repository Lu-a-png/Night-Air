package br.night.proto.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.night.proto.data.Canal
import br.night.proto.data.TituloVod
import br.night.proto.data.formatarNumero
import br.night.proto.data.lembrarLogo
import br.night.proto.data.rotuloCategoria

/** Tokens amostrados das 16 telas-base (TELAS-BASE.md §7). */
object NightCores {
    val Fundo = Color(0xFF0B0D1A)
    val Painel = Color(0xFF151A30)
    val PainelInterno = Color(0xFF111527)
    val Selecionado = Color(0xFF283058)
    val LogoFundo = Color(0xFF070810)
    val VideoFundo = Color(0xFF10121D)
    val SeloFundo = Color(0xFF191C2B)
    val Destaque = Color(0xFFFFC857)
    val SobreDestaque = Color(0xFF2A1A6B)
    val Texto = Color(0xFFE8E9F2)
    val TextoSecundario = Color(0xFF9A9CB4)
    val Borda = Color(0xFF3A3D55)
    val SwitchOff = Color(0xFF46485A)
    val Erro = Color(0xFFFF8A80)
}

val FormaCard = RoundedCornerShape(16.dp)
val FormaLogo = RoundedCornerShape(12.dp)
val FormaPilula = RoundedCornerShape(50)

/**
 * Borda amarela de foco D-pad (2,5 dp) + fundo um tom acima, sem
 * brigar com o selecionado. Escala só onde a base permite (capa,
 * no máximo 1,02); linha de lista não escala.
 *
 * CAUSA do "primeiro clique só foca" no projetor: aqui era
 * `it.isFocused`, mas este modificador fica ANTES do `clickable` na
 * cadeia, ou seja, é pai do nó focável — para o pai, `isFocused` é
 * sempre falso e quem acende é `hasFocus` (ele ou um descendente).
 * Resultado: a borda nunca aparecia, o foco andava invisível e o
 * primeiro OK parecia só "acordar" o item. Com `hasFocus`, focar e
 * ativar são coisas separadas e visíveis: seta foca (borda), um OK
 * no item focado ativa na hora (o `clickable` do Compose já trata
 * DirectionCenter/Enter no KeyUp).
 */
@Composable
fun Modifier.focoDpad(
    forma: RoundedCornerShape = FormaCard,
    escala: Float = 1f,
    // Sobre fundo amarelo (botão primário, aba ativa) a borda
    // amarela some: quem chama passa o roxo de sobre-destaque
    // para foco e selecionado continuarem distinguíveis.
    corFoco: Color = NightCores.Destaque,
): Modifier {
    var focado by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { focado = it.hasFocus }
        .zIndex(if (focado) 1f else 0f)
        .graphicsLayer {
            val s = if (focado) escala else 1f
            scaleX = s
            scaleY = s
        }
        .then(
            if (focado) {
                Modifier.background(
                    corFoco.copy(alpha = 0.14f), forma,
                )
            } else {
                Modifier
            },
        )
        .border(
            width = if (focado) 2.5.dp else 0.dp,
            color = if (focado) corFoco else Color.Transparent,
            shape = forma,
        )
}

/**
 * Aparelho de controle remoto (projetor/TV): modo TV do sistema ou
 * sem tela de toque. Só nesses o foco inicial é pedido sozinho —
 * no celular o toque manda e nenhuma borda aparece sem ele pedir.
 */
@Composable
fun lembrarEhTv(): Boolean {
    val contexto = LocalContext.current
    return remember(contexto) {
        val modoTv = runCatching {
            val uiMode = contexto.getSystemService(
                android.content.Context.UI_MODE_SERVICE,
            ) as? android.app.UiModeManager
            uiMode?.currentModeType ==
                android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
        }.getOrDefault(false)
        val semToque = runCatching {
            !contexto.packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_TOUCHSCREEN,
            )
        }.getOrDefault(false)
        // Projetor pode não se declarar TV no uiMode nem tirar o
        // touchscreen, mas declara leanback: sem isto o foco
        // inicial não era pedido e a primeira tecla caía onde o
        // sistema quisesse (ex.: na busca, abrindo o teclado).
        val leanback = runCatching {
            contexto.packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_LEANBACK,
            )
        }.getOrDefault(false)
        modoTv || semToque || leanback
    }
}

/**
 * Ponte da tela acesa: cada motivo vivo (TV aberta, player,
 * sincronização, programação, fontes, download) entra com um nome
 * e sai quando termina; a janela segura a tela enquanto houver
 * pelo menos um: flag da janela + keepScreenOn da view + trava
 * de tela (WAKE_LOCK), tudo soltando ao sair do aplicativo.
 */
object PonteTelaAcesa {
    private val motivos = mutableSetOf<String>()
    private var emPrimeiroPlano = true
    private var travaTela: android.os.PowerManager.WakeLock? = null

    /** Activity de verdade por trás de qualquer ContextWrapper. */
    private fun atividadeDe(
        contexto: android.content.Context,
    ): android.app.Activity? {
        var atual: android.content.Context? = contexto
        while (atual != null) {
            if (atual is android.app.Activity) return atual
            atual = (atual as? android.content.ContextWrapper)
                ?.baseContext
        }
        return null
    }

    @Synchronized
    fun definir(contexto: android.content.Context, motivo: String, ativo: Boolean) {
        if (ativo) motivos.add(motivo) else motivos.remove(motivo)
        aplicar(contexto)
    }

    /** Voltou ao primeiro plano/foco: reaplica o que estiver vivo. */
    @Synchronized
    fun reaplicar(contexto: android.content.Context) {
        emPrimeiroPlano = true
        aplicar(contexto)
    }

    @Synchronized
    fun soltarJanela(contexto: android.content.Context) {
        emPrimeiroPlano = false
        aplicar(contexto)
    }

    private fun aplicar(contexto: android.content.Context) {
        val act = atividadeDe(contexto) ?: return
        val segurar = br.night.proto.data.deveSegurarTelaAcesa(
            emPrimeiroPlano, motivos.toSet(),
        )
        if (segurar) {
            act.window.addFlags(
                android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            )
        } else {
            act.window.clearFlags(
                android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            )
        }
        // Reforços (TV Aiwa entrou em proteção durante a
        // sincronização mesmo com o motivo registrado): o
        // keepScreenOn da própria view e uma trava de tela do
        // sistema enquanto houver motivo em primeiro plano.
        // Solta junto ao sair/minimizar — nada segura fora do app.
        runCatching { act.window.decorView.keepScreenOn = segurar }
        runCatching {
            if (segurar) {
                if (travaTela?.isHeld != true) {
                    val energia = act.getSystemService(
                        android.content.Context.POWER_SERVICE,
                    ) as android.os.PowerManager
                    @Suppress("DEPRECATION")
                    travaTela = energia.newWakeLock(
                        android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK,
                        "NightAir:tela-acesa",
                    ).apply {
                        setReferenceCounted(false)
                        acquire()
                    }
                }
            } else if (travaTela?.isHeld == true) {
                travaTela?.release()
            }
        }
    }
}

/** Segura a tela acesa enquanto [ativo], soltando ao sair da tela. */
@androidx.compose.runtime.Composable
fun SegurarTelaAcesa(motivo: String, ativo: Boolean) {
    val contexto = LocalContext.current
    androidx.compose.runtime.DisposableEffect(motivo, ativo) {
        PonteTelaAcesa.definir(contexto, motivo, ativo)
        onDispose {
            if (ativo) PonteTelaAcesa.definir(contexto, motivo, false)
        }
    }
}

/**
 * Pede o foco para este item quando [condicao] vira verdadeira
 * (abrir a tela, trocar de seção, voltar de um painel). Não rouba
 * de novo enquanto a condição continua verdadeira: só dispara na
 * virada ou quando [chave] muda. Fora de TV/projetor não pede —
 * o celular segue só no toque, como aprovado.
 */
@Composable
fun Modifier.solicitarFocoSe(
    condicao: Boolean,
    chave: Any? = Unit,
): Modifier {
    val solicitante = remember { FocusRequester() }
    val ehTv = lembrarEhTv()
    LaunchedEffect(condicao, chave, ehTv) {
        if (condicao && ehTv) {
            // Um quadro para o item existir na tela (lista preguiçosa
            // pode ainda não ter colocado o item); uma segunda
            // tentativa curta se a primeira chegar cedo demais.
            withFrameNanos { }
            if (!runCatching { solicitante.requestFocus() }
                    .getOrDefault(false)
            ) {
                kotlinx.coroutines.delay(120)
                runCatching { solicitante.requestFocus() }
            }
        }
    }
    return this.focusRequester(solicitante)
}

/** Teclado do sistema visível agora (insets do IME). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun lembrarTecladoAberto(): Boolean {
    val densidade = LocalDensity.current
    return WindowInsets.ime.getBottom(densidade) > 0
}

/**
 * Campo de texto: ao perder o foco (seta pra grade/categoria,
 * voltar, trocar de tela), esconde o teclado EXPLICITAMENTE.
 * No projetor, só mover o foco não esconde — o teclado ficava
 * cobrindo metade da tela inicial (foto do usuário, 24/12).
 */
@Composable
fun Modifier.esconderTecladoAoPerderFoco(): Modifier {
    val teclado = LocalSoftwareKeyboardController.current
    var jaTeveFoco by remember { mutableStateOf(false) }
    return this.onFocusChanged { estado ->
        if (estado.hasFocus) {
            jaTeveFoco = true
        } else if (jaTeveFoco) {
            jaTeveFoco = false
            teclado?.hide()
        }
    }
}

/** Ao sair da tela/painel com campo de texto, o teclado não sobra. */
@Composable
fun EsconderTecladoAoSair() {
    val teclado = LocalSoftwareKeyboardController.current
    DisposableEffect(teclado) {
        onDispose { teclado?.hide() }
    }
}

@Composable
fun TituloTela(texto: String, tamanho: Int = 28) {
    Text(
        texto,
        color = NightCores.Destaque,
        fontSize = tamanho.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun BotaoPrimario(
    texto: String,
    modifier: Modifier = Modifier,
    habilitado: Boolean = true,
    icone: ImageVector? = null,
    focoInicial: Boolean = false,
    chaveFoco: Any? = Unit,
    alturaMinima: Int = 52,
    aoClicar: () -> Unit,
) {
    Box(
        modifier
            .heightIn(min = alturaMinima.dp)
            .widthIn(min = 96.dp)
            .background(
                if (habilitado) NightCores.Destaque else NightCores.SwitchOff,
                FormaPilula,
            )
            .focoDpad(FormaPilula, corFoco = NightCores.SobreDestaque)
            .solicitarFocoSe(focoInicial && habilitado, chaveFoco)
            .clickable(enabled = habilitado) { aoClicar() }
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icone != null) {
                Icon(icone, contentDescription = null, tint = NightCores.SobreDestaque,
                    modifier = Modifier.size(20.dp))
            }
            Text(
                texto,
                color = NightCores.SobreDestaque,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun BotaoSecundario(
    texto: String,
    modifier: Modifier = Modifier,
    habilitado: Boolean = true,
    icone: ImageVector? = null,
    focoInicial: Boolean = false,
    chaveFoco: Any? = Unit,
    alturaMinima: Int = 52,
    aoClicar: () -> Unit,
) {
    Box(
        modifier
            .heightIn(min = alturaMinima.dp)
            .widthIn(min = 88.dp)
            // Fundo opaco: botão só com borda deixava o vídeo
            // vazar por dentro dele no painel deitado (print).
            .background(NightCores.PainelInterno, FormaPilula)
            .border(1.dp, NightCores.Borda, FormaPilula)
            .focoDpad(FormaPilula)
            .solicitarFocoSe(focoInicial && habilitado, chaveFoco)
            .clickable(enabled = habilitado) { aoClicar() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (icone != null) {
                Icon(icone, contentDescription = null,
                    tint = if (habilitado) NightCores.Texto else NightCores.TextoSecundario,
                    modifier = Modifier.size(19.dp))
            }
            Text(
            texto,
            color = if (habilitado) NightCores.Texto else NightCores.TextoSecundario,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Segmentado em pílula da base (seções, Favoritos/Recentes, áudio). */
@Composable
fun Segmentado(
    opcoes: List<String>,
    selecionada: Int,
    modifier: Modifier = Modifier,
    icones: List<ImageVector>? = null,
    // Índice que recebe o foco ao abrir/trocar (ex.: seção atual).
    // Null = não pede foco (seletor dentro de outra tela).
    solicitarFocoEm: Int? = null,
    // Opção desabilitada não é parada do D-pad nem ativa no OK
    // (ex.: aba de áudio sem nenhuma fonte).
    habilitadas: List<Boolean>? = null,
    // Deitado o espaço aperta: fonte/ícone menores pra nenhum
    // rótulo cortar ("TV a…", "Film…" no print).
    compacto: Boolean = false,
    aoSelecionar: (Int) -> Unit,
) {
    Row(
        modifier
            .background(NightCores.Painel, FormaPilula)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        opcoes.forEachIndexed { indice, rotulo ->
            val ativa = indice == selecionada
            val habilitada = habilitadas?.getOrNull(indice) ?: true
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .background(
                        if (ativa) NightCores.Destaque else Color.Transparent,
                        FormaPilula,
                    )
                    .focoDpad(
                        FormaPilula,
                        corFoco = if (ativa) {
                            NightCores.SobreDestaque
                        } else {
                            NightCores.Destaque
                        },
                    )
                    .solicitarFocoSe(
                        solicitarFocoEm == indice && habilitada,
                    )
                    .clickable(enabled = habilitada) {
                        aoSelecionar(indice)
                    }
                    .padding(horizontal = if (compacto) 2.dp else 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(
                        if (compacto) 3.dp else 6.dp,
                    ),
                ) {
                    icones?.getOrNull(indice)?.let { icone ->
                        Icon(
                            icone, contentDescription = null,
                            tint = when {
                                ativa -> NightCores.SobreDestaque
                                !habilitada -> NightCores.TextoSecundario
                                    .copy(alpha = 0.45f)
                                else -> NightCores.TextoSecundario
                            },
                            modifier = Modifier.size(
                                if (compacto) 15.dp else 19.dp,
                            ),
                        )
                    }
                    Text(
                        rotulo,
                        color = when {
                            ativa -> NightCores.SobreDestaque
                            !habilitada -> NightCores.TextoSecundario
                                .copy(alpha = 0.45f)
                            else -> NightCores.TextoSecundario
                        },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (compacto) 13.sp else 15.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Chip de categoria/filtro em pílula: nome + contagem, uma linha só. */
@Composable
fun Chip(
    nome: String,
    contagem: Int?,
    selecionado: Boolean,
    modifier: Modifier = Modifier,
    solicitarFoco: Boolean = false,
    chaveFoco: Any? = Unit,
    aoClicar: () -> Unit,
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 76.dp)
            .background(
                if (selecionado) NightCores.Selecionado else NightCores.Painel,
                FormaPilula,
            )
            .then(
                if (selecionado) {
                    Modifier.border(1.5.dp, NightCores.Destaque, FormaPilula)
                } else {
                    Modifier
                },
            )
            .focoDpad(FormaPilula)
            .solicitarFocoSe(solicitarFoco, chaveFoco)
            .clickable { aoClicar() }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            rotuloCategoria(nome, contagem),
            color = if (selecionado) NightCores.Destaque else NightCores.TextoSecundario,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Linha de categoria da coluna landscape/TV. */
@Composable
fun LinhaCategoria(
    nome: String,
    contagem: Int,
    selecionada: Boolean,
    altura: Int = 52,
    aoClicar: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(altura.dp)
            .background(
                if (selecionada) NightCores.Selecionado else NightCores.Painel,
                RoundedCornerShape(12.dp),
            )
            .then(
                if (selecionada) {
                    Modifier.border(1.5.dp, NightCores.Destaque, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                },
            )
            .focoDpad(RoundedCornerShape(12.dp))
            .clickable { aoClicar() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            nome,
            Modifier.weight(1f),
            color = if (selecionada) NightCores.Destaque else NightCores.Texto,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            formatarNumero(contagem),
            color = if (selecionada) NightCores.Destaque else NightCores.TextoSecundario,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Quadrado de logo com inicial amarela quando não há logo (base). */
@Composable
fun QuadradoLogo(
    nome: String,
    logo: String?,
    tamanho: Int = 56,
    iconePlaceholder: ImageVector = Icones.Tv,
) {
    val imagem = lembrarLogo(logo, ladoMaxPx = tamanho * 3)
    Box(
        Modifier
            .size(tamanho.dp)
            .background(NightCores.LogoFundo, FormaLogo),
        contentAlignment = Alignment.Center,
    ) {
        if (imagem != null) {
            Image(
                bitmap = imagem,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp),
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    iconePlaceholder, contentDescription = null,
                    tint = NightCores.Destaque,
                    modifier = Modifier.size((tamanho / 2.6).dp),
                )
                Text(
                    nome.trim().take(1).uppercase().ifEmpty { "?" },
                    color = NightCores.Destaque,
                    fontSize = (tamanho / 4.2).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Card de canal da base: logo, nome, categoria, astro à direita. */
@Composable
fun CardCanal(
    canal: Canal,
    favorito: Boolean = false,
    modifier: Modifier = Modifier,
    // Compacto (v0.2.23): dentro do player o cartão divide a
    // largura com a coluna Lateral e o nome truncava em
    // "24H Dois H...". Logo menor, nome em até 2 linhas e
    // rótulo da fonte menor devolvem o nome inteiro.
    compacto: Boolean = false,
    aoClicar: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(NightCores.Painel, FormaCard)
            .focoDpad()
            .clickable { aoClicar() }
            .padding(
                horizontal = if (compacto) 10.dp else 12.dp,
                vertical = if (compacto) 8.dp else 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(
            if (compacto) 8.dp else 12.dp,
        ),
    ) {
        QuadradoLogo(canal.nome, canal.logo, tamanho = if (compacto) 44 else 56)
        Column(Modifier.weight(1f)) {
            Text(
                canal.nome,
                color = NightCores.Texto,
                fontSize = if (compacto) 15.sp else 17.sp,
                lineHeight = if (compacto) 18.sp else 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (compacto) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                canal.categoria,
                color = NightCores.TextoSecundario,
                fontSize = if (compacto) 13.sp else 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (favorito) {
            Icon(Icones.CoracaoCheio, contentDescription = "Favorito",
                tint = NightCores.Destaque, modifier = Modifier.size(18.dp))
        }
        canal.fontes.firstOrNull()?.astro?.let { astro ->
            Icones.doAstro(astro)?.let { icone ->
                Icon(
                    icone, contentDescription = null,
                    tint = NightCores.Destaque,
                    modifier = Modifier.size(if (compacto) 15.dp else 19.dp),
                )
            }
        }
        Text(
            canal.fontes.firstOrNull()?.astro.orEmpty() +
                if (canal.fontes.size > 1) " (${canal.fontes.size})" else "",
            color = NightCores.Destaque,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (compacto) 12.sp else 14.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Capa 2:3 da grade de filmes/séries, com título e ano/categoria. */
@Composable
fun CardCapa(
    titulo: TituloVod,
    favorito: Boolean = false,
    progresso: Float? = null,
    // Falso quando a capa mora dentro de uma linha já clicável
    // (Favoritos/Recentes): um alvo só, sem parada dupla no D-pad.
    clicavel: Boolean = true,
    // Verdadeiro dentro de linha que já mostra título/ano ao lado
    // (Favoritos/Recentes): só a capa, sem repetir o título embaixo.
    somenteCapa: Boolean = false,
    aoClicar: () -> Unit,
) {
    val capa = lembrarLogo(titulo.capa, ladoMaxPx = 320)
    Column(
        if (clicavel) {
            Modifier
                .focoDpad(RoundedCornerShape(12.dp), escala = 1.02f)
                .clickable { aoClicar() }
        } else {
            Modifier
        },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .background(NightCores.LogoFundo, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (capa != null) {
                Image(
                    bitmap = capa,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        if (titulo.tipo == "serie") Icones.Serie else Icones.Filme,
                        contentDescription = null,
                        tint = NightCores.Destaque,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        titulo.titulo.trim().take(1).uppercase().ifEmpty { "?" },
                        color = NightCores.Destaque,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            if (favorito) {
                Icon(
                    Icones.CoracaoCheio, contentDescription = "Favorito",
                    tint = NightCores.Destaque,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp),
                )
            }
            if (progresso != null && progresso > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(progresso.coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(NightCores.Destaque),
                )
            }
        }
        if (!somenteCapa) Text(
            titulo.titulo,
            color = NightCores.Texto,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (!somenteCapa) Text(
            listOfNotNull(titulo.ano?.toString(), titulo.categoria).joinToString(" · "),
            color = NightCores.TextoSecundario,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun EstadoVazio(texto: String, botao: String? = null, aoClicar: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(texto, color = NightCores.TextoSecundario, fontSize = 15.sp)
        if (botao != null && aoClicar != null) {
            BotaoPrimario(botao) { aoClicar() }
        }
    }
}

@Composable
fun Selo(texto: String) {
    Box(
        Modifier
            .background(NightCores.Destaque, FormaPilula)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            texto,
            color = NightCores.SobreDestaque,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

val TemaNight = androidx.compose.material3.darkColorScheme(
    primary = NightCores.Destaque,
    onPrimary = NightCores.SobreDestaque,
    background = NightCores.Fundo,
    surface = NightCores.Painel,
    onBackground = NightCores.Texto,
    onSurface = NightCores.Texto,
    onSurfaceVariant = NightCores.TextoSecundario,
    outline = NightCores.Borda,
)

@Composable
fun TextoSecundario(texto: String, modifier: Modifier = Modifier) {
    Text(
        texto,
        modifier = modifier,
        color = NightCores.TextoSecundario,
        fontSize = 14.sp,
        style = MaterialTheme.typography.bodyMedium,
    )
}
