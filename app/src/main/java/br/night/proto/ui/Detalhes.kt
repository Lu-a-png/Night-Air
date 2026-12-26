package br.night.proto.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
private fun TopoDetalhe(contexto: String, aoVoltar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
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
            color = NightCores.Destaque,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Seletor de fontes aprovado pelo o usuário: abas Dublado | Legendado
 * | Outras com contagem, menu suspenso (estilo categoria) só com as
 * fontes do áudio selecionado e Testar fontes ao lado. Áudio não
 * declarado cai em Outras, nunca inventado. Índices são os da lista
 * completa de fontes. Usado no detalhe e dentro do player.
 */
@Composable
internal fun SeletorFontes(
    fontes: List<Fonte>,
    selecionada: Int,
    astroLembrado: String?,
    receitas: Map<String, Receita>,
    motorReceita: MotorReceita,
    audioPadrao: String = "Dublado",
    rotuloAtiva: String? = null,
    // Player: ao abrir o painel Fonte, o foco cai no menu suspenso.
    // No detalhe quem recebe o foco inicial é o Assistir.
    focoInicial: Boolean = false,
    aoSelecionar: (Int) -> Unit,
) {
    val escopo = rememberCoroutineScope()
    var testes by remember(fontes) { mutableStateOf<Map<Int, String>>(emptyMap()) }
    // Tempo medido de verdade em cada teste (ms), só de quem terminou.
    var temposTeste by remember(fontes) { mutableStateOf<Map<Int, Long>>(emptyMap()) }
    var testando by remember(fontes) { mutableStateOf(false) }
    var trabalhoTeste by remember(fontes) {
        mutableStateOf<kotlinx.coroutines.Job?>(null)
    }
    var aberto by remember(fontes) { mutableStateOf(false) }
    // Ao fechar a lista (escolher fonte ou voltar), o foco volta
    // para o menu suspenso em vez de sumir com a linha que saiu.
    var voltasFocoMenu by remember(fontes) { mutableIntStateOf(0) }
    BackHandler(enabled = aberto) {
        aberto = false
        voltasFocoMenu++
    }

    val abas = listOf("dub" to "Dublado", "leg" to "Legendado", null to "Outras")
    fun daAba(audio: String?, fonte: Fonte) = fonte.audio == audio
    val contagens = abas.map { (audio, _) -> fontes.count { daAba(audio, it) } }
    var abaSel by remember(fontes, selecionada) {
        mutableIntStateOf(
            run {
                val daSelecionada = fontes.getOrNull(selecionada)?.audio
                val indiceSelecionada = abas.indexOfFirst { it.first == daSelecionada }
                when {
                    indiceSelecionada >= 0 && contagens[indiceSelecionada] > 0 ->
                        indiceSelecionada
                    else -> {
                        val padrao = when (audioPadrao) {
                            "Legendado" -> 1
                            "Outras" -> 2
                            else -> 0
                        }
                        if (contagens.getOrElse(padrao) { 0 } > 0) {
                            padrao
                        } else {
                            contagens.indexOfFirst { it > 0 }.coerceAtLeast(0)
                        }
                    }
                }
            },
        )
    }
    val indicesAba = fontes.indices.filter { daAba(abas[abaSel].first, fontes[it]) }
    val fonteSelecionada = fontes.getOrNull(selecionada)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Segmentado(
            opcoes = abas.mapIndexed { i, (_, rotulo) -> "$rotulo (${contagens[i]})" },
            selecionada = abaSel,
            modifier = Modifier.fillMaxWidth(),
            // Aba sem fonte não é parada do D-pad: OK nela não fazia
            // nada e parecia travado.
            habilitadas = contagens.map { it > 0 },
        ) { indice ->
            if (contagens[indice] > 0) {
                abaSel = indice
                aberto = true
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .background(NightCores.Painel, FormaPilula)
                    .focoDpad(FormaPilula)
                    .solicitarFocoSe(
                        focoInicial || voltasFocoMenu > 0,
                        chave = voltasFocoMenu,
                    )
                    .clickable(enabled = fontes.isNotEmpty()) { aberto = !aberto }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                fonteSelecionada?.let { Icones.doAstro(it.astro) }?.let { icone ->
                    Icon(
                        icone, contentDescription = null,
                        tint = NightCores.Destaque, modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    if (fonteSelecionada != null) {
                        "Fonte ${selecionada + 1} · ${fonteSelecionada.astro}"
                    } else {
                        "Nenhuma fonte"
                    },
                    color = NightCores.Texto,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (aberto) "▴" else "▾",
                    color = NightCores.Destaque,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            }
            BotaoSecundario(
                if (testando) "Testando…" else "Testar fontes",
                habilitado = !testando && fontes.isNotEmpty(),
            ) {
                testando = true
                aberto = true
                // Resposta imediata em cada linha e resultado assim
                // que cada fonte termina: nunca mudo esperando tudo.
                // Quatro por vez (semáforo do teste): as primeiras
                // testando, o resto na fila.
                testes = fontes.indices.associateWith { indice ->
                    if (indice < 4) "testando…" else "na fila"
                }
                temposTeste = emptyMap()
                trabalhoTeste = escopo.launch {
                    try {
                        // Motor compartilhado: testar aquece o
                        // cache do play (e o pré-resolvido serve aqui).
                        // Tempo medido aqui, em volta do teste real.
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
        }
        if (testando || testes.isNotEmpty()) {
            val concluidos = testes.values.count {
                it != "testando…" && it != "na fila"
            }
            Column(
                Modifier.fillMaxWidth()
                    .background(NightCores.Painel, FormaCard)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (testando) {
                        "Testando $concluidos de ${fontes.size}"
                    } else {
                        "Teste concluído · $concluidos de ${fontes.size}"
                    },
                    color = NightCores.Texto,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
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
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val maisRapida = temposTeste
                        .filter { testes[it.key] == "OK" }
                        .minByOrNull { it.value }?.key
                    if (maisRapida != null) {
                        BotaoPrimario("Usar a mais rápida", Modifier.weight(1f)) {
                            aoSelecionar(maisRapida)
                            aberto = false
                            voltasFocoMenu++
                        }
                    }
                    if (testando) {
                        BotaoSecundario("Cancelar", Modifier.weight(1f)) {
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
                }
            }
        }
        if (aberto) {
            if (indicesAba.isEmpty()) {
                TextoSecundario("Nenhuma fonte neste áudio.")
            }
            indicesAba.forEach { indice ->
                val fonte = fontes[indice]
                // Nome numa linha só: os selos vão embaixo, nunca
                // espremendo "Fonte 1 · Bellatrix" em várias linhas
                // (print de o usuário em 2026-12-24).
                val maisRapidaTeste = temposTeste
                    .filter { testes[it.key] == "OK" }
                    .minByOrNull { it.value }?.key
                val selos = listOfNotNull(
                    if (indice == maisRapidaTeste) "Melhor" else null,
                    if (testes[indice] == "OK" && indice != maisRapidaTeste) {
                        "OK"
                    } else {
                        null
                    },
                    if (indice == indicesAba.firstOrNull()) "Recomendada" else null,
                    if (fonte.astro == astroLembrado) "Funcionou" else null,
                    if (rotuloAtiva != null && indice == selecionada) {
                        rotuloAtiva
                    } else {
                        null
                    },
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            if (indice == selecionada) {
                                NightCores.Selecionado
                            } else {
                                NightCores.Painel
                            },
                            FormaCard,
                        )
                        .focoDpad()
                        .clickable {
                            aoSelecionar(indice)
                            aberto = false
                            voltasFocoMenu++
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icones.doAstro(fonte.astro)?.let { icone ->
                            Icon(
                                icone, contentDescription = null,
                                tint = NightCores.Destaque, modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            "Fonte ${indice + 1} · ${fonte.astro}",
                            color = NightCores.Texto,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        testes[indice]?.let { resultado ->
                            Text(
                                if (resultado == "OK" && temposTeste[indice] != null) {
                                    formatarSegundosTeste(temposTeste[indice]!!)
                                } else {
                                    resultado
                                },
                                color = if (resultado == "OK" || resultado == "testando…") {
                                    NightCores.Destaque
                                } else {
                                    NightCores.TextoSecundario
                                },
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    if (selos.isNotEmpty()) {
                        Row(
                            Modifier.padding(start = 28.dp, top = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            selos.forEach { Selo(it) }
                        }
                    }
                }
            }
        }
        if (fontes.isEmpty()) {
            TextoSecundario("Nenhuma fonte neste item.")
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
        TopoDetalhe(canal.categoria.ifBlank { "Canal" }, aoVoltar)
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QuadradoLogo(canal.nome, canal.logo, tamanho = 110)
                    Column {
                        Text(
                            canal.nome,
                            color = NightCores.Texto,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        TextoSecundario(
                            listOf(
                                canal.categoria,
                                "${fontes.size} fonte${if (fontes.size == 1) "" else "s"}",
                                if (fontes.size > 1) "${fontes.size - 1} reserva" else null,
                            ).filterNotNull().filter { it.isNotBlank() }
                                .joinToString(" · "),
                        )
                        if (favorito) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(Icones.CoracaoCheio, contentDescription = null,
                                    tint = NightCores.Destaque,
                                    modifier = Modifier.size(16.dp))
                                Text("Favorito", color = NightCores.Destaque, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BotaoPrimario(
                        "Assistir",
                        Modifier.weight(1f),
                        habilitado = fontes.isNotEmpty(),
                        icone = Icones.Play,
                        focoInicial = true,
                    ) {
                        aoAssistir(fontes, selecionada)
                    }
                    BotaoSecundario(
                        if (favorito) "Favoritado" else "Favoritar",
                        Modifier.weight(1f),
                        icone = if (favorito) Icones.CoracaoCheio else Icones.Coracao,
                    ) { aoFavoritar() }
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
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextoSecundario("Fontes")
                }
            }
            item {
                Box(Modifier.padding(bottom = 24.dp)) {
                SeletorFontes(
                    fontes, selecionada, astroLembrado, receitas, motorReceita,
                ) {
                    selecionada = it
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
                    .background(NightCores.LogoFundo, RoundedCornerShape(16.dp)),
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
                                    .background(NightCores.Painel, FormaPilula)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    genero, color = NightCores.Texto,
                                    fontSize = 13.sp, maxLines = 1,
                                )
                            }
                        }
                    }
                }
                if (favorito) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icones.CoracaoCheio, contentDescription = null,
                            tint = NightCores.Destaque, modifier = Modifier.size(16.dp))
                        Text("Favorito", color = NightCores.Destaque, fontSize = 14.sp)
                    }
                }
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
            if (titulo.tipo == "serie" && episodios.isNotEmpty()) {
                val temporadas = episodios.map { it.temporada }.distinct().sorted()
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(temporadas) { temporada ->
                        Chip(
                            nome = if (temporada == 0) "Especiais" else "Temporada $temporada",
                            contagem = null,
                            selecionado = temporada == temporadaSel,
                        ) {
                            temporadaSel = temporada
                            episodios.filter { it.temporada == temporada }
                                .minByOrNull { it.episodio }
                                ?.let { episodioSel = it.temporada to it.episodio }
                            fonteSel = 0
                        }
                    }
                }
                val epsDaTemporada = episodios
                    .filter { it.temporada == temporadaSel }
                    .map { it.episodio }.distinct().sorted()
                // Linhas de episódio com estado real dos recentes:
                // Assistido / Continuar · % / Não assistido.
                epsDaTemporada.forEach { numero ->
                    val progresso = progressoEpisodios["$temporadaSel:$numero"]
                    val fracao = if (progresso != null && progresso.second > 0) {
                        (progresso.first.toFloat() / progresso.second)
                            .coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val selecionadoEp = episodioSel == (temporadaSel to numero)
                    Row(
                        Modifier.fillMaxWidth()
                            .background(
                                if (selecionadoEp) NightCores.Selecionado
                                else NightCores.Painel,
                                FormaCard,
                            )
                            .focoDpad()
                            .clickable {
                                episodioSel = temporadaSel to numero
                                fonteSel = 0
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            if (fracao >= 0.95f) Icones.Confirmar else Icones.Play,
                            contentDescription = null,
                            tint = NightCores.Destaque,
                            modifier = Modifier.size(22.dp),
                        )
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
            }
            if (!carregando) {
                SeletorFontes(
                    fontesOrdenadas,
                    fonteSel.coerceIn(0, (fontesOrdenadas.size - 1).coerceAtLeast(0)),
                    astroLembrado,
                    receitas,
                    motorReceita,
                    audioPadrao = audioPadrao,
                ) { fonteSel = it }
            }
        }
    }

    @Composable
    fun Acoes() {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BotaoPrimario(
                if (posicaoRecenteMs > 0 && titulo.tipo == "filme") {
                    "Continuar"
                } else {
                    "Assistir"
                },
                Modifier.weight(1f),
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
            BotaoSecundario(
                if (favorito) "Favoritado" else "Favoritar",
                Modifier.weight(1f),
                icone = if (favorito) Icones.CoracaoCheio else Icones.Coracao,
            ) { aoFavoritar() }
        }
    }

    Column(Modifier.fillMaxSize().background(NightCores.Fundo)) {
        TopoDetalhe(titulo.categoria, aoVoltar)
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
                    Acoes()
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxHeight().padding(bottom = 24.dp),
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
                item { Corpo() }
                item {
                    Box(Modifier.padding(bottom = 24.dp)) { Acoes() }
                }
            }
        }
    }
}

/** Tempo medido do teste: "0,8 s" (nunca estimado). */
private fun formatarSegundosTeste(ms: Long): String =
    String.format(java.util.Locale("pt", "BR"), "%.1f s", ms / 1000f)
