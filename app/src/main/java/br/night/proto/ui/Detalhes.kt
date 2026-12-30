package br.night.proto.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.night.proto.data.CancelamentoReceita
import br.night.proto.data.Canal
import br.night.proto.data.Catalogo
import br.night.proto.data.EpisodioFonte
import br.night.proto.data.Fonte
import br.night.proto.data.GuiaEpg
import br.night.proto.data.MotorReceita
import br.night.proto.data.Receita
import br.night.proto.data.TituloVod
import br.night.proto.data.lembrarLogo
import br.night.proto.data.fontePreResolvivel
import br.night.proto.data.ordenarFontes
import br.night.proto.data.resolverFonte
import br.night.proto.data.testarFonte
import br.night.proto.data.testarFontesProgressivo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun TopoDetalhe(
    contexto: String,
    favorito: Boolean = false,
    aoFavoritar: (() -> Unit)? = null,
    aoVoltar: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
            contexto,
            color = NightCores.TextoSecundario,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (aoFavoritar != null) {
            Box(
                Modifier
                    .size(48.dp)
                    .focoDpad(FormaPilula)
                    .clickable { aoFavoritar() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (favorito) Icones.CoracaoCheio else Icones.Coracao,
                    contentDescription =
                        if (favorito) "Desfavoritar" else "Favoritar",
                    tint = if (favorito) {
                        NightCores.Destaque
                    } else {
                        NightCores.Texto
                    },
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

/**
 * Seletor de fontes fiel às folhas do usuário (2026-12-26):
 * filme/série têm abas Dublado/Legendado/Outras com contagem sem
 * cortar ("Dublado 2"); canal NÃO tem aba de áudio — fontes direto.
 * Linhas com ponto, nome e estado à direita (Melhor/OK/tempo/
 * Falhou/Tocando); selecionada com borda amarela. Testar fontes
 * vira a tela da folha 4: progresso, linhas com ✓/tempo,
 * testando…/Falhou/na fila, Usar a mais rápida e Cancelar.
 * Índices são os da lista completa. Usado no detalhe e no player.
 */
/** Motivo que acompanha o "Falhou" do teste ("Falhou · no embed ·
 *  resposta sem o vídeo" → "no embed · resposta sem o vídeo"). */
private fun motivoTeste(resultado: String?): String? =
    resultado?.takeIf { it.startsWith("Falhou · ") }
        ?.removePrefix("Falhou · ")

/** Rótulo da fonte (do usuário): áudio curto + apelido. */
internal fun rotuloFonte(fonte: Fonte, comAudio: Boolean = true): String =
    if (!comAudio) {
        fonte.astro
    } else {
        when (fonte.audio) {
            "dub" -> "Dub | ${fonte.astro}"
            "leg" -> "Leg | ${fonte.astro}"
            else -> "Outras | ${fonte.astro}"
        }
    }

@Composable
internal fun SeletorFontes(
    fontes: List<Fonte>,
    selecionada: Int,
    astroLembrado: String?,
    receitas: Map<String, Receita>,
    motorReceita: MotorReceita,
    audioPadrao: String = "Dublado",
    rotuloAtiva: String? = null,
    focoInicial: Boolean = false,
    // Canal não tem Dublado/Legendado: sem abas, fontes direto.
    comAudio: Boolean = true,
    // Título do painel (player): "Fontes de Band" / "Áudio e fonte".
    titulo: String? = null,
    // Clicar de novo na fonte já selecionada dá play nela.
    aoTocarSelecionada: (() -> Unit)? = null,
    aoSelecionar: (Int) -> Unit,
) {
    val escopo = rememberCoroutineScope()
    var testes by remember(fontes) { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var temposTeste by remember(fontes) {
        mutableStateOf<Map<Int, Long>>(emptyMap())
    }
    var testando by remember(fontes) { mutableStateOf(false) }
    var trabalhoTeste by remember(fontes) {
        mutableStateOf<kotlinx.coroutines.Job?>(null)
    }

    val abas = listOf("dub" to "Dublado", "leg" to "Legendado", null to "Outras")
    fun daAba(audio: String?, fonte: Fonte) = fonte.audio == audio
    val contagens = abas.map { (audio, _) -> fontes.count { daAba(audio, it) } }
    var abaSel by remember(fontes, selecionada) {
        mutableIntStateOf(
            run {
                val daSelecionada = fontes.getOrNull(selecionada)?.audio
                val indiceSelecionada =
                    abas.indexOfFirst { it.first == daSelecionada }
                when {
                    indiceSelecionada >= 0 &&
                        contagens[indiceSelecionada] > 0 -> indiceSelecionada
                    else -> {
                        val padrao = when (audioPadrao) {
                            "Legendado" -> 1
                            "Outras" -> 2
                            else -> 0
                        }
                        if (contagens.getOrElse(padrao) { 0 } > 0) {
                            padrao
                        } else {
                            contagens.indexOfFirst { it > 0 }
                                .coerceAtLeast(0)
                        }
                    }
                }
            },
        )
    }
    // Acordeão de áudio: clica na aba abre as fontes dela,
    // clica de novo fecha. Canal (sem áudio) sempre aberto.
    var abaAberta by remember(fontes) { mutableStateOf(true) }
    val indicesVisiveis = if (comAudio) {
        fontes.indices.filter { daAba(abas[abaSel].first, fontes[it]) }
    } else {
        fontes.indices.toList()
    }.sortedByDescending { it == selecionada }
    val maisRapida = temposTeste
        .filter { testes[it.key] == "OK" }
        .minByOrNull { it.value }?.key

    fun iniciarTeste() {
        if (testando || fontes.isEmpty()) return
        testando = true
        testes = fontes.indices.associateWith { indice ->
            if (indice < 4) "testando…" else "na fila"
        }
        temposTeste = emptyMap()
        trabalhoTeste = escopo.launch {
            try {
                val inicios = mutableMapOf<Int, Long>()
                testarFontesProgressivo(
                    fontes, receitas, motorReceita,
                    testar = { fonte ->
                        val indice = fontes.indexOf(fonte)
                        inicios[indice] = System.currentTimeMillis()
                        testarFonte(fonte, receitas, motorReceita)
                    },
                ) { indice, resultado ->
                    testes = testes + (indice to resultado)
                    inicios[indice]?.let { inicio ->
                        temposTeste = temposTeste +
                            (indice to (System.currentTimeMillis() - inicio))
                    }
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                testes = fontes.indices.associateWith { indice ->
                    testes[indice]?.takeIf {
                        it != "testando…" && it != "na fila"
                    } ?: "Falhou"
                }
            } finally {
                testando = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (titulo != null) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    titulo,
                    color = NightCores.Texto,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Testar",
                    color = NightCores.Destaque,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .focoDpad(FormaPilula)
                        .clickable(enabled = !testando) { iniciarTeste() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
        if (comAudio && !testando) {
            TextoSecundario("Áudio")
            // Abas da folha: "Dublado 2" sem parênteses, fonte que
            // cabe — contagem nunca cortada.
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(NightCores.Painel, FormaPilula)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                abas.forEachIndexed { indice, (_, rotulo) ->
                    val ativa = indice == abaSel
                    val habilitada = contagens[indice] > 0
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .background(
                                if (ativa) {
                                    NightCores.Destaque
                                } else {
                                    androidx.compose.ui.graphics.Color
                                        .Transparent
                                },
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
                            .clickable(enabled = habilitada) {
                                if (indice == abaSel) {
                                    abaAberta = !abaAberta
                                } else {
                                    abaSel = indice
                                    abaAberta = true
                                }
                            }
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$rotulo ${contagens[indice]}",
                            color = when {
                                ativa -> NightCores.SobreDestaque
                                !habilitada -> NightCores.TextoSecundario
                                    .copy(alpha = 0.45f)
                                else -> NightCores.TextoSecundario
                            },
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
        // Testar fontes logo abaixo do seletor de áudio, antes
        // da lista — visível sem rolar (canal idem, sem abas).
        if (titulo == null && fontes.isNotEmpty() && !testando) {
            BotaoSecundario(
                "Testar fontes",
                Modifier.fillMaxWidth(),
            ) { iniciarTeste() }
        }
        if (testando) {
            // Folha "Testando fontes": progresso + linha por fonte.
            val concluidos = testes.values.count {
                it != "testando…" && it != "na fila"
            }
            Column(
                Modifier.fillMaxWidth()
                    .background(NightCores.Painel, FormaCard)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    if (testando) {
                        "Testando ${concluidos + 1} de ${fontes.size}"
                    } else {
                        "Teste concluído · $concluidos de ${fontes.size}"
                    },
                    color = NightCores.Texto,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                )
                Box(
                    Modifier.fillMaxWidth().height(5.dp)
                        .background(NightCores.Borda, FormaPilula),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(
                                if (fontes.isEmpty()) 0f
                                else concluidos.toFloat() / fontes.size,
                            )
                            .height(5.dp)
                            .background(NightCores.Destaque, FormaPilula),
                    )
                }
            }
            fontes.indices.forEach { indice ->
                val fonte = fontes[indice]
                val resultado = testes[indice]
                Row(
                    Modifier.fillMaxWidth()
                        .background(NightCores.Painel, FormaCard)
                        .focoDpad()
                        .clickable { aoSelecionar(indice) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        when {
                            resultado == "OK" -> Icones.Confirmar
                            resultado?.startsWith("Falhou") == true ->
                                Icones.Fechar
                            resultado == "na fila" -> Icones.Relogio
                            else -> Icones.Atualizar
                        },
                        contentDescription = null,
                        tint = when {
                            resultado == "OK" -> NightCores.Destaque
                            resultado?.startsWith("Falhou") == true ->
                                NightCores.Erro
                            else -> NightCores.TextoSecundario
                        },
                        modifier = Modifier.size(20.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            rotuloFonte(fonte, comAudio),
                            color = NightCores.Texto,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // Motivo da falha embaixo do nome, em duas
                        // linhas no máximo: cartão não quebra em pé,
                        // deitado nem na TV, e o print fecha o passo.
                        motivoTeste(resultado)?.let { motivo ->
                            Text(
                                motivo,
                                color = NightCores.Erro,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        when {
                            resultado == "OK" &&
                                temposTeste[indice] != null ->
                                formatarSegundosTeste(temposTeste[indice]!!)
                            resultado == "testando…" -> "testando…"
                            resultado?.startsWith("Falhou") == true -> "Falhou"
                            else -> resultado.orEmpty()
                        },
                        color = when {
                            resultado == "OK" -> NightCores.Destaque
                            resultado?.startsWith("Falhou") == true ->
                                NightCores.Erro
                            else -> NightCores.TextoSecundario
                        },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (maisRapida != null) {
                BotaoPrimario(
                    "Usar a mais rápida",
                    Modifier.fillMaxWidth(),
                    focoInicial = focoInicial && !testando,
                    chaveFoco = "mais-rapida-$maisRapida",
                ) { aoSelecionar(maisRapida) }
            }
            if (testando) {
                BotaoSecundario("Cancelar", Modifier.fillMaxWidth()) {
                    trabalhoTeste?.cancel()
                    testando = false
                    testes = testes.mapValues { (_, valor) ->
                        if (valor == "testando…" || valor == "na fila") {
                            "Cancelado"
                        } else {
                            valor
                        }
                    }
                }
            }
        } else if (!comAudio || abaAberta) {
            if (maisRapida != null && testes.isNotEmpty()) {
                BotaoPrimario(
                    "Usar a mais rápida · " +
                        rotuloFonte(fontes[maisRapida], comAudio),
                    Modifier.fillMaxWidth(),
                ) { aoSelecionar(maisRapida) }
            }
            if (indicesVisiveis.isEmpty()) {
                TextoSecundario(
                    if (comAudio) {
                        "Nenhuma fonte neste áudio."
                    } else {
                        "Nenhuma fonte neste item."
                    },
                )
            }
            indicesVisiveis.forEach { indice ->
                val fonte = fontes[indice]
                val ativa = indice == selecionada
                val resultadoTeste = testes[indice]
                val estadoDireita = when {
                    resultadoTeste == "OK" &&
                        temposTeste[indice] != null ->
                        formatarSegundosTeste(temposTeste[indice]!!)
                    resultadoTeste?.startsWith("Falhou") == true -> "Falhou"
                    resultadoTeste != null -> resultadoTeste
                    rotuloAtiva != null && ativa -> rotuloAtiva
                    indice == maisRapida -> "Melhor"
                    fonte.astro == astroLembrado -> "Funcionou"
                    ativa -> "Selecionada"
                    else -> "OK"
                }
                Row(
                    Modifier.fillMaxWidth()
                        .background(NightCores.Painel, FormaCard)
                        .then(
                            if (ativa) {
                                Modifier.border(
                                    1.5.dp, NightCores.Destaque, FormaCard,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .focoDpad()
                        .solicitarFocoSe(
                            focoInicial && ativa,
                            chave = "fonte-ativa-$indice",
                        )
                        .clickable {
                            if (ativa && aoTocarSelecionada != null) {
                                aoTocarSelecionada()
                            } else {
                                aoSelecionar(indice)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(10.dp).clip(CircleShape)
                            .background(
                                if (ativa) {
                                    NightCores.Destaque
                                } else {
                                    NightCores.TextoSecundario
                                },
                            ),
                    )
                    Icones.doAstro(fonte.astro)?.let { icone ->
                        Icon(
                            icone, contentDescription = null,
                            tint = NightCores.Destaque,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            rotuloFonte(fonte, comAudio),
                            color = NightCores.Texto,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (comAudio && fonte.astro == astroLembrado) {
                            Text(
                                "Funcionou da última vez",
                                color = NightCores.TextoSecundario,
                                fontSize = 13.sp,
                            )
                        }
                        motivoTeste(resultadoTeste)?.let { motivo ->
                            Text(
                                motivo,
                                color = NightCores.Erro,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        estadoDireita,
                        color = when {
                            estadoDireita == "Falhou" -> NightCores.Erro
                            ativa || estadoDireita == "Melhor" ->
                                NightCores.Destaque
                            else -> NightCores.TextoSecundario
                        },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
fun DetalheCanal(
    canal: Canal,
    guia: GuiaEpg? = null,
    receitas: Map<String, Receita>,
    motorReceita: MotorReceita,
    favorito: Boolean,
    astroLembrado: String?,
    aoFavoritar: () -> Unit,
    aoAssistir: (List<Fonte>, Int) -> Unit,
    aoVoltar: () -> Unit,
) {
    val fontes = remember(canal, astroLembrado) { ordenarFontes(canal.fontes, astroLembrado) }
    var selecionada by remember(canal) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(NightCores.Fundo)) {
        TopoDetalhe("", favorito, aoFavoritar, aoVoltar)
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QuadradoLogo(canal.nome, canal.logo, tamanho = 76)
                    Column {
                        Text(
                            canal.nome,
                            color = NightCores.Texto,
                            fontSize = 28.sp,
                            lineHeight = 33.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        TextoSecundario(
                            "${fontes.size} fonte" +
                                "${if (fontes.size == 1) "" else "s"}" +
                                if (fontes.size > 1) {
                                    " · ${fontes.size - 1} reserva"
                                } else {
                                    ""
                                },
                        )
                    }
                }
            }
            item {
                BotaoPrimario(
                    "Assistir",
                    Modifier.fillMaxWidth(),
                    habilitado = fontes.isNotEmpty(),
                    icone = Icones.Play,
                    focoInicial = true,
                ) {
                    aoAssistir(fontes, selecionada)
                }
            }
            // Agora (EPG real, quando casou): programa, barra e a seguir.
            val agoraMsCanal = System.currentTimeMillis()
            val parEpg = guia?.agoraProximo(canal, agoraMsCanal)
            if (parEpg?.first != null || parEpg?.second != null) {
                item {
                    val formatoHora = java.text.SimpleDateFormat(
                        "HH:mm", java.util.Locale("pt", "BR"),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextoSecundario("Agora")
                        Column(
                            Modifier.fillMaxWidth()
                                .background(NightCores.Painel, FormaCard)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            parEpg.first?.let { agora ->
                                Text(
                                    agora.titulo, color = NightCores.Texto,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp,
                                )
                                Box(
                                    Modifier.fillMaxWidth().height(5.dp)
                                        .background(NightCores.Borda, FormaPilula),
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth(agora.progresso(agoraMsCanal))
                                            .height(5.dp)
                                            .background(
                                                NightCores.Destaque, FormaPilula,
                                            ),
                                    )
                                }
                                TextoSecundario(
                                    formatoHora.format(java.util.Date(agora.inicioMs)) +
                                        " – " +
                                        formatoHora.format(java.util.Date(agora.fimMs)),
                                )
                            }
                            parEpg.second?.let { proximo ->
                                TextoSecundario(
                                    "a seguir: " + proximo.titulo + " · " +
                                        formatoHora.format(
                                            java.util.Date(proximo.inicioMs),
                                        ),
                                )
                            }
                        }
                    }
                }
            }
            item {
                Box(Modifier.padding(bottom = 48.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextoSecundario("Fontes")
                        SeletorFontes(
                            fontes, selecionada, astroLembrado, receitas,
                            motorReceita, comAudio = false,
                            aoTocarSelecionada = {
                                aoAssistir(fontes, selecionada)
                            },
                        ) {
                            selecionada = it
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DetalheVod(
    titulo: TituloVod,
    catalogo: Catalogo,
    receitas: Map<String, Receita>,
    motorReceita: MotorReceita,
    favorito: Boolean,
    astroLembrado: String?,
    posicaoRecenteMs: Long,
    // Progresso real por episódio ("temporada:episodio" -> pos/dur),
    // vindo dos recentes; sem registro = não assistido.
    progressoEpisodios: Map<String, Pair<Long, Long>> = emptyMap(),
    episodioInicial: Pair<Int, Int>?,
    audioPadrao: String = "Dublado",
    aoFavoritar: () -> Unit,
    aoAssistir: (List<Fonte>, Int, Pair<Int, Int>?) -> Unit,
    aoVoltar: () -> Unit,
) {
    var fontesFilme by remember(titulo.id) { mutableStateOf<List<Fonte>>(emptyList()) }
    var episodios by remember(titulo.id) { mutableStateOf<List<EpisodioFonte>>(emptyList()) }
    var carregando by remember(titulo.id) { mutableStateOf(true) }
    var temporadaSel by remember(titulo.id) {
        mutableIntStateOf(episodioInicial?.first ?: -1)
    }
    var episodioSel by remember(titulo.id) {
        mutableStateOf<Pair<Int, Int>?>(episodioInicial)
    }
    var fonteSel by remember(titulo.id) { mutableIntStateOf(0) }
    var sinopseAberta by remember(titulo.id) { mutableStateOf(false) }

    LaunchedEffect(titulo.id) {
        carregando = true
        // Catalogo quebrado nao fecha o app: detalhe abre sem fontes
        // e o Assistir fica desabilitado, com o resto da tela viva.
        runCatching {
            withContext(Dispatchers.IO) {
                if (titulo.tipo == "filme") {
                    fontesFilme = catalogo.fontesFilme(titulo.id)
                } else {
                    episodios = catalogo.episodios(titulo)
                }
            }
        }
        if (titulo.tipo == "serie" && episodioSel == null && episodios.isNotEmpty()) {
            val primeiro = episodios.minWithOrNull(
                compareBy({ it.temporada }, { it.episodio }),
            )!!
            episodioSel = primeiro.temporada to primeiro.episodio
            temporadaSel = primeiro.temporada
        }
        carregando = false
    }

    val fontesDoItem: List<Fonte> = if (titulo.tipo == "filme") {
        fontesFilme
    } else {
        episodios.filter {
            episodioSel != null &&
                it.temporada == episodioSel!!.first && it.episodio == episodioSel!!.second
        }.map { it.fonte }
    }
    // Lista completa ordenada (quem funcionou primeiro); o seletor
    // filtra por aba de áudio e os índices são os desta lista.
    val fontesOrdenadas = remember(fontesDoItem, astroLembrado) {
        ordenarFontes(fontesDoItem, astroLembrado)
    }

    // Pré-resolver a fonte selecionada (a que o Assistir toca) depois
    // que o detalhe assenta: debounce curto, só VOD com cache, falha
    // silenciosa, sem selo novo, sem reordenar fontes nem trocar a
    // seleção. Sair do detalhe ou trocar de episódio/fonte cancela o
    // que ainda anda (pedido em voo desconecta); o já resolvido fica
    // no cache do motor compartilhado para o play sair imediato.
    // Nunca na abertura do app nem na retomada: só existe neste detalhe.
    val fontePre = fontesOrdenadas.getOrNull(
        fonteSel.coerceIn(0, (fontesOrdenadas.size - 1).coerceAtLeast(0)),
    )
    val chavePre = fontePre?.let { it.endereco + "|" + (it.audio ?: "") }
    if (chavePre != null && fontePreResolvivel(fontePre, receitas, motorReceita)) {
        val cancelamentoPre = remember(chavePre) { CancelamentoReceita() }
        DisposableEffect(chavePre) {
            onDispose { cancelamentoPre.cancelar() }
        }
        LaunchedEffect(chavePre) {
            delay(800)
            runCatching {
                withContext(Dispatchers.IO) {
                    resolverFonte(fontePre, receitas, motorReceita, cancelamentoPre)
                }
            }
        }
    }

    val paisagem = LocalConfiguration.current.screenWidthDp >
        LocalConfiguration.current.screenHeightDp
    val capa = lembrarLogo(titulo.capa, ladoMaxPx = 420)

    @Composable
    fun CapaEInfo() {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier
                    .width(110.dp)
                    .height(165.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(NightCores.LogoFundo),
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
                            modifier = Modifier.size(44.dp),
                        )
                        Text(
                            titulo.titulo.trim().take(1).uppercase().ifEmpty { "?" },
                            color = NightCores.Destaque,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    titulo.titulo,
                    color = NightCores.Texto,
                    fontSize = 26.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.Bold,
                )
                TextoSecundario(
                    listOfNotNull(
                        titulo.ano?.toString(),
                        titulo.categoria,
                        if (titulo.tipo == "serie") {
                            titulo.nTemporadas?.let {
                                "$it temporada${if (it == 1) "" else "s"}"
                            }
                        } else {
                            null
                        },
                        if (titulo.tipo == "serie") {
                            titulo.nEpisodios?.let { "$it episódios" }
                        } else {
                            null
                        },
                    ).joinToString(" · "),
                )
                titulo.generos?.let { generos ->
                    LazyRow(
                        Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            generos.split(',', '·', '/')
                                .map { it.trim() }.filter { it.isNotEmpty() },
                        ) { genero ->
                            Box(
                                Modifier
                                    .border(1.dp, NightCores.Borda, FormaPilula)
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    genero, color = NightCores.Texto,
                                    fontSize = 13.sp, maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun Acoes() {
        BotaoPrimario(
            if (posicaoRecenteMs > 0 && titulo.tipo == "filme") {
                "Continuar"
            } else {
                "Assistir"
            },
            Modifier.fillMaxWidth(),
            habilitado = fontesOrdenadas.isNotEmpty(),
            icone = Icones.Play,
            focoInicial = true,
        ) {
            if (fontesOrdenadas.isNotEmpty()) {
                aoAssistir(
                    fontesOrdenadas,
                    fonteSel.coerceIn(0, fontesOrdenadas.size - 1),
                    if (titulo.tipo == "serie") episodioSel else null,
                )
            }
        }
    }

    @Composable
    fun Corpo() {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            titulo.sinopse?.let { sinopse ->
                Column {
                    Text(
                        sinopse,
                        color = NightCores.Texto,
                        fontSize = 15.sp,
                        maxLines = if (sinopseAberta) Int.MAX_VALUE else 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (sinopse.length > 280) {
                        Text(
                            if (sinopseAberta) "ler menos" else "ler mais",
                            color = NightCores.Destaque,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .focoDpad(FormaPilula)
                                .clickable { sinopseAberta = !sinopseAberta }
                                .padding(vertical = 6.dp),
                        )
                    }
                }
            }
            if (carregando) {
                TextoSecundario("Carregando fontes…")
            }
            Acoes()
            if (!carregando) {
                SeletorFontes(
                    fontesOrdenadas,
                    fonteSel.coerceIn(
                        0, (fontesOrdenadas.size - 1).coerceAtLeast(0),
                    ),
                    astroLembrado,
                    receitas,
                    motorReceita,
                    audioPadrao = audioPadrao,
                    aoTocarSelecionada = {
                        if (fontesOrdenadas.isNotEmpty()) {
                            aoAssistir(
                                fontesOrdenadas,
                                fonteSel.coerceIn(
                                    0, fontesOrdenadas.size - 1,
                                ),
                                if (titulo.tipo == "serie") {
                                    episodioSel
                                } else {
                                    null
                                },
                            )
                        }
                    },
                ) { fonteSel = it }
            }
            if (titulo.tipo == "serie" && episodios.isNotEmpty()) {
                Text(
                    "Episódios",
                    color = NightCores.Texto,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                )
                @Composable
                fun LinhaEpisodio(numero: Int, temporada: Int) {
                
                    val progresso = progressoEpisodios["$temporada:$numero"]
                    val fracao = if (progresso != null && progresso.second > 0) {
                        (progresso.first.toFloat() / progresso.second)
                            .coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val selecionadoEp = episodioSel == (temporada to numero)
                    Row(
                        Modifier.fillMaxWidth()
                            .background(NightCores.Painel, FormaCard)
                            .then(
                                if (selecionadoEp) {
                                    Modifier.border(
                                        1.5.dp, NightCores.Destaque, FormaCard,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .focoDpad()
                            .clickable {
                                episodioSel = temporada to numero
                                fonteSel = 0
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            Modifier.width(86.dp).height(56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(NightCores.Selecionado),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (fracao >= 0.95f) {
                                    Icones.Confirmar
                                } else {
                                    Icones.Play
                                },
                                contentDescription = null,
                                tint = NightCores.Destaque,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                "$numero · Episódio $numero",
                                color = NightCores.Texto,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                            )
                            if (fracao > 0f && fracao < 0.95f) {
                                Box(
                                    Modifier.fillMaxWidth()
                                        .padding(vertical = 5.dp)
                                        .height(4.dp)
                                        .background(NightCores.Borda, FormaPilula),
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth(fracao)
                                            .height(4.dp)
                                            .background(
                                                NightCores.Destaque, FormaPilula,
                                            ),
                                    )
                                }
                            }
                            Text(
                                when {
                                    fracao >= 0.95f -> "Assistido"
                                    fracao > 0f ->
                                        "Continuar · ${(fracao * 100).toInt()}%"
                                    else -> "Não assistido"
                                },
                                color = if (fracao > 0f && fracao < 0.95f) {
                                    NightCores.Destaque
                                } else {
                                    NightCores.TextoSecundario
                                },
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
                val temporadas = episodios.map { it.temporada }.distinct().sorted()
                // Acordeão de temporadas: clica abre os episódios
                // dela, clica de novo fecha.
                var temporadaAberta by remember(titulo.id) {
                    mutableStateOf<Int?>(temporadaSel)
                }
                temporadas.forEach { temporada ->
                    val aberta = temporadaAberta == temporada
                    val qtdEps = episodios
                        .filter { it.temporada == temporada }
                        .map { it.episodio }.distinct().size
                    Row(
                        Modifier.fillMaxWidth()
                            .background(
                                if (temporada == temporadaSel) {
                                    NightCores.Selecionado
                                } else {
                                    NightCores.Painel
                                },
                                FormaCard,
                            )
                            .focoDpad()
                            .clickable {
                                if (aberta) {
                                    temporadaAberta = null
                                } else {
                                    temporadaAberta = temporada
                                    temporadaSel = temporada
                                    if (episodioSel?.first != temporada) {
                                        episodios
                                            .filter {
                                                it.temporada == temporada
                                            }
                                            .minByOrNull { it.episodio }
                                            ?.let {
                                                episodioSel =
                                                    it.temporada to it.episodio
                                            }
                                        fonteSel = 0
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            if (temporada == 0) {
                                "Especiais"
                            } else {
                                "Temporada $temporada"
                            },
                            color = NightCores.Texto,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            modifier = Modifier.weight(1f),
                        )
                        TextoSecundario("$qtdEps episódios")
                        Text(
                            if (aberta) "▲" else "▼",
                            color = NightCores.Destaque,
                            fontSize = 14.sp,
                        )
                    }
                    if (aberta) {
                        val epsDaTemporada = episodios
                            .filter { it.temporada == temporada }
                            .map { it.episodio }.distinct().sorted()
                        epsDaTemporada.forEach { numero ->
                            LinhaEpisodio(numero, temporada)
                        }
                    }
                }

            }
        }
    }

    Column(Modifier.fillMaxSize().background(NightCores.Fundo)) {
        TopoDetalhe(titulo.categoria, favorito, aoFavoritar, aoVoltar)
        if (paisagem) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column(
                    Modifier.width(300.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CapaEInfo()
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxHeight().padding(bottom = 48.dp),
                ) {
                    item { Corpo() }
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item { CapaEInfo() }
                item {
                    Box(Modifier.padding(bottom = 48.dp)) { Corpo() }
                }
            }
        }
    }
}

/** Tempo medido do teste: "0,8 s" (nunca estimado). */
private fun formatarSegundosTeste(ms: Long): String =
    String.format(java.util.Locale("pt", "BR"), "%.1f s", ms / 1000f)
