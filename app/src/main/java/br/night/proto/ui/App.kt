package br.night.proto.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.night.proto.data.Canal
import br.night.proto.data.CarregadorEpg
import br.night.proto.data.GuiaEpg
import br.night.proto.data.Catalogo
import br.night.proto.data.Estado
import br.night.proto.data.Fonte
import br.night.proto.data.ItemSalvo
import br.night.proto.data.ListaInfo
import br.night.proto.data.LogoLoader
import br.night.proto.data.MarcadorSessao
import br.night.proto.data.MotorReceita
import br.night.proto.data.SessaoAnterior
import br.night.proto.data.RegistroErro
import br.night.proto.data.decisaoAbertura
import br.night.proto.data.erroRecente
import br.night.proto.data.erroValidoParaRecuperacao
import br.night.proto.data.textoRecuperacao
import br.night.proto.data.listaVencida
import br.night.proto.data.Receita
import br.night.proto.data.ResultadoImportacao
import br.night.proto.data.TituloVod
import br.night.proto.data.chaveItem
import br.night.proto.data.formatarNumero
import br.night.proto.data.indicesAbasVisiveis
import br.night.proto.data.nomeDeLista
import br.night.proto.data.fontesEpgDoAjuste
import br.night.proto.data.fracaoAssistida
import br.night.proto.data.itensContinuar
import br.night.proto.data.normalizarTexto
import br.night.proto.data.AcaoVoltar
import br.night.proto.data.acaoVoltar
import br.night.proto.data.ordenarFontes
import br.night.proto.data.posicaoRetomarMs
import br.night.proto.data.textoFaltam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ABAS = listOf(
    Icones.Inicio to "Início",
    Icones.Guia to "Guia",
    Icones.Coracao to "Favoritos",
    Icones.Listas to "Listas",
    Icones.Ajustes to "Ajustes",
)

@Composable
fun NightProtoApp(sessaoAnterior: SessaoAnterior = SessaoAnterior()) {
    MaterialTheme(colorScheme = TemaNight) {
        val contexto = LocalContext.current
        // Teclado que sobrou aberto sobre a tela (voltar da busca
        // movia o foco pras categorias mas NÃO escondia o teclado
        // no projetor): voltar fecha o teclado e só ele. Telas com
        // camada própria (Busca, Listas, Ajustes, player) registram
        // o voltar delas depois e tratam a camada delas primeiro.
        val tecladoAberto = lembrarTecladoAberto()
        val controladorTeclado = LocalSoftwareKeyboardController.current
        BackHandler(enabled = tecladoAberto) {
            controladorTeclado?.hide()
        }
        var tentativa by remember { mutableIntStateOf(0) }
        var modoSeguro by remember { mutableStateOf(false) }
        var erroAbertura by remember { mutableStateOf<String?>(null) }
        // Ciclo de crash da v0.2.4: sessao anterior morreu (play em
        // todos os titulos, depois nem abria, sem tela nenhuma).
        // Recuperação aparece ANTES de qualquer player automático e
        // esta abertura nunca retoma canal sozinha.
        val crashAnterior = sessaoAnterior.bloquearRetomada
        var recuperacaoPendente by remember {
            mutableStateOf(
                sessaoAnterior.mostrarRecuperacao ||
                    // Estado herdado da v0.2.4 com erro RECENTE
                    // registrado: a recuperacao que nao apareceu la
                    // aparece agora. Erro velho não força recuperação.
                    (sessaoAnterior.estadoHerdadoSemMarcador &&
                        erroRecente(
                            RegistroErro.registradoEmMs(contexto),
                            System.currentTimeMillis(),
                        )),
            )
        }
        // Blindagem de abertura: inicializacao que falha vira tela de
        // recuperacao, nunca fecha o app nem apaga os dados dele.
        val estado = remember(tentativa, modoSeguro) {
            runCatching { Estado(contexto, somenteLeitura = modoSeguro) }
                .onFailure {
                    RegistroErro.registrar(contexto, "abertura (estado)", it)
                    erroAbertura = RegistroErro.formatar("abertura (estado)", it)
                }
                .getOrElse { Estado(contexto, somenteLeitura = true) }
        }
        val catalogo = remember(tentativa) {
            runCatching { Catalogo(contexto) }
                .onFailure {
                    RegistroErro.registrar(contexto, "abertura (catalogo)", it)
                    erroAbertura = RegistroErro.formatar("abertura (catalogo)", it)
                }
                .getOrElse { Catalogo(contexto) }
        }
        if ((recuperacaoPendente || erroAbertura != null) && !modoSeguro) {
            TelaRecuperacao(
                // Só erro desta abertura ou erro válido da sessão
                // que morreu; sem erro novo, texto honesto com a
                // data da sessão anterior — nunca erro antigo
                // reciclado (print de 24/12: erro de 21/12).
                erro = textoRecuperacao(
                    erroAtual = erroAbertura,
                    erroGuardado = RegistroErro.ler(contexto),
                    erroGuardadoValido = erroValidoParaRecuperacao(
                        RegistroErro.registradoEmMs(contexto),
                        sessaoAnterior.inicioSessaoAnteriorMs,
                        System.currentTimeMillis(),
                    ),
                    playerEstavaAberto = sessaoAnterior.playerEstavaAberto,
                    inicioSessaoAnteriorMs =
                        sessaoAnterior.inicioSessaoAnteriorMs,
                ),
                aoTentarDeNovo = {
                    // Abrir normalmente por cima do estado quebrado,
                    // sem apagar nada; retomar canal segue desligado
                    // NESTA abertura (crashAnterior nao muda).
                    runCatching { MarcadorSessao.limparTudo(contexto) }
                    recuperacaoPendente = false
                    erroAbertura = null
                    tentativa++
                },
                aoModoSeguro = {
                    runCatching { MarcadorSessao.limparTudo(contexto) }
                    recuperacaoPendente = false
                    erroAbertura = null
                    modoSeguro = true
                    tentativa++
                },
            )
            return@MaterialTheme
        }
        val escopo = rememberCoroutineScope()
        val receitas = remember(tentativa) {
            runCatching { carregarReceitas(contexto) }.getOrElse { emptyMap() }
        }
        // Motor único compartilhado: o cache de resolução atravessa
        // detalhe (pré-resolver) -> Testar fontes -> play. O cache de
        // mapeamento mora em arquivo próprio nos dados do app.
        val motorReceita = remember {
            MotorReceita(
                pastaMapas = java.io.File(contexto.filesDir, "mapas-receitas"),
            )
        }
        var bump by remember { mutableIntStateOf(0) }
        fun refrescar() { bump++ }

        var canais by remember { mutableStateOf<ResultadoImportacao?>(null) }
        var aba by remember { mutableIntStateOf(0) }
        var secao by remember { mutableIntStateOf(0) } // 0 TV, 1 Filmes, 2 Séries
        var categoriaTv by remember { mutableStateOf<String?>(null) }
        var categoriaFilme by remember { mutableStateOf<String?>(null) }
        var categoriaSerie by remember { mutableStateOf<String?>(null) }
        var buscaAberta by remember { mutableStateOf(false) }
        var detalheCanal by remember { mutableStateOf<Canal?>(null) }
        var detalheVod by remember { mutableStateOf<TituloVod?>(null) }
        var episodioInicial by remember { mutableStateOf<Pair<Int, Int>?>(null) }
        var pedido by remember { mutableStateOf<PedidoPlay?>(null) }
        // Tela cheia do player: trocar de canal pelo atalho mantém;
        // sair do player restaura orientação e zera.
        var playerTelaCheia by remember { mutableStateOf(false) }
        var vodVersao by remember { mutableIntStateOf(0) }
        val progressoLista = remember { mutableStateOf<Map<String, String>>(emptyMap()) }
        val erroLista = remember { mutableStateOf<Map<String, String>>(emptyMap()) }
        var retomou by remember { mutableStateOf(false) }
        var guiaEpg by remember { mutableStateOf<GuiaEpg?>(null) }
        var avisoEpg by remember { mutableStateOf<String?>(null) }
        var carregandoEpg by remember { mutableStateOf(false) }
        var versaoEpg by remember { mutableIntStateOf(0) }

        // EPG só baixa com a Guia ligada e canais importados; roda em
        // segundo plano junto das listas, sem travar a abertura, e o
        // cache em disco (6 h) evita baixar tudo a cada vez.
        LaunchedEffect(
            estado.ajustes.mostrarGuia,
            canais?.canais?.size,
            estado.ajustes.fontesEpg,
            versaoEpg,
        ) {
            if (!estado.ajustes.mostrarGuia || canais == null) {
                return@LaunchedEffect
            }
            carregandoEpg = true
            val resultado = withContext(Dispatchers.IO) {
                runCatching {
                    CarregadorEpg.carregar(
                        fontesEpgDoAjuste(estado.ajustes.fontesEpg),
                        java.io.File(contexto.filesDir, "epg-cache"),
                        forcar = versaoEpg > 0,
                    )
                }.getOrNull()
            }
            carregandoEpg = false
            if (resultado != null) {
                guiaEpg = resultado.guia ?: guiaEpg
                avisoEpg = resultado.aviso
            } else if (guiaEpg == null) {
                avisoEpg = "Não consegui baixar a programação (EPG)."
            }
        }

        // Tela estavel por alguns segundos = sessao saudavel; zera o
        // contador de aberturas emendadas. Se crashar antes (ex.:
        // retomar canal), o contador sobe e a recuperacao aparece.
        LaunchedEffect(tentativa, modoSeguro) {
            delay(6_000)
            if (pedido == null) {
                runCatching { MarcadorSessao.marcarEstavel(contexto) }
            }
        }
        // Crash anterior: o canal que estava tocando nao volta
        // sozinho nunca mais; limpa a retomada, dados ficam.
        LaunchedEffect(tentativa) {
            if (crashAnterior && !modoSeguro && estado.ultimoCanalChave != null) {
                estado.ultimoCanalChave = null
                estado.salvar()
            }
        }

        fun itemDeCanal(canal: Canal) = ItemSalvo(
            chave = chaveItem("canal", canal.nome, categoria = canal.categoria),
            tipo = "canal",
            titulo = canal.nome,
            categoria = canal.categoria,
            imagem = canal.logo,
        )

        fun itemDeVod(titulo: TituloVod, episodio: Pair<Int, Int>? = null) = ItemSalvo(
            chave = if (episodio != null) {
                titulo.chave + "|${episodio.first}x${episodio.second}"
            } else {
                titulo.chave
            },
            tipo = if (episodio != null) "episodio" else titulo.tipo,
            titulo = titulo.titulo,
            categoria = titulo.categoria,
            ano = titulo.ano,
            imagem = titulo.capa,
            temporada = episodio?.first,
            episodio = episodio?.second,
        )

        fun tocarCanal(
            canal: Canal,
            fontes: List<Fonte>,
            indice: Int,
            telaCheiaInicial: Boolean = false,
        ) {
            runCatching { MarcadorSessao.marcarPlayerAberto(contexto) }
            estado.ultimoCanalChave = itemDeCanal(canal).chave
            estado.salvar()
            pedido = PedidoPlay(
                titulo = canal.nome,
                subtitulo = canal.categoria,
                fontes = fontes,
                indiceInicial = indice,
                aoVivo = true,
                item = itemDeCanal(canal),
                todosCanais = canais?.canais.orEmpty(),
                categoriaAtual = canal.categoria,
                telaCheiaInicial = telaCheiaInicial,
                rotuloExtra = "Canais",
                astroLembrado = estado.fonteQueTocou[itemDeCanal(canal).chave],
            )
        }

        fun importarLista(lista: ListaInfo) {
            if (progressoLista.value.containsKey(lista.id)) return
            erroLista.value = erroLista.value - lista.id
            progressoLista.value = progressoLista.value + (lista.id to "Importando…")
            escopo.launch {
                val resultado = withContext(Dispatchers.IO) {
                    runCatching {
                        val indice = catalogo.lerIndice(lista.link)
                        val temCanais = indice.canaisDeclarados != null
                        val temVod = indice.filmesDeclarados != null ||
                            indice.seriesDeclaradas != null
                        check(temCanais || temVod) { "lista sem canais nem filmes/séries" }
                        var contagens = mutableListOf<String>()
                        if (temCanais) {
                            val r = catalogo.importarCanais(lista.link)
                            withContext(Dispatchers.Main) { canais = r }
                            contagens += "${formatarNumero(r.canais.size)} canais"
                            lista.versao = r.versao
                        }
                        if (temVod) {
                            val r = catalogo.importarVod(
                                lista.link,
                                progresso = { texto ->
                                    escopo.launch(Dispatchers.Main) {
                                        progressoLista.value =
                                            progressoLista.value + (lista.id to texto)
                                    }
                                },
                                aoFilmesProntos = {
                                    escopo.launch(Dispatchers.Main) { vodVersao++ }
                                },
                            )
                            contagens += "${formatarNumero(r.filmes)} filmes · ${formatarNumero(r.series)} séries"
                            lista.versao = r.versao
                        }
                        lista.tipo = when {
                            temCanais && temVod -> "mista"
                            temCanais -> "canais"
                            else -> "vod"
                        }
                        lista.contagem = contagens.joinToString(" · ")
                        lista.importadoEm = System.currentTimeMillis()
                    }
                }
                progressoLista.value = progressoLista.value - lista.id
                resultado.onSuccess {
                    estado.salvar()
                    vodVersao++
                    refrescar()
                }.onFailure {
                    erroLista.value = erroLista.value +
                        (lista.id to "Não consegui importar. Toque em Atualizar para tentar de novo.")
                    refrescar()
                }
            }
        }

        LaunchedEffect(tentativa, modoSeguro) {
            // Primeira tela estavel antes de qualquer trabalho automatico.
            delay(600)
            runCatching {
                LogoLoader.iniciar(contexto)
                LogoLoader.tetoDiscoBytes =
                    estado.ajustes.cacheCapasMb.toLong() * 1024 * 1024
            }.onFailure { RegistroErro.registrar(contexto, "abertura (capas)", it) }
            val cache = runCatching {
                withContext(Dispatchers.IO) { catalogo.carregarCanaisCache() }
            }.onFailure {
                RegistroErro.registrar(contexto, "abertura (canais salvos)", it)
            }.getOrNull()
            if (cache != null) canais = cache
            if (modoSeguro) return@LaunchedEffect
            // Primeira abertura: importa as listas padrão (canais, depois
            // filmes/séries com filmes navegáveis primeiro).
            val listaCanais = estado.listas.firstOrNull { it.tipo == "canais" }
            val listaVod = estado.listas.firstOrNull { it.tipo == "vod" }
            if (cache == null && listaCanais != null) importarLista(listaCanais)
            val totalFilmes = runCatching {
                withContext(Dispatchers.IO) { catalogo.total("filme") }
            }.onFailure {
                RegistroErro.registrar(contexto, "abertura (catalogo salvo)", it)
            }.getOrDefault(-1)
            if (totalFilmes == 0 && listaVod != null) importarLista(listaVod)
            // Atualizar listas ao abrir (ajuste), respeitando o intervalo
            // mínimo desde a última importação de cada lista.
            val decisao = decisaoAbertura(
                modoSeguro = modoSeguro,
                atualizarAoAbrir = estado.ajustes.atualizarAoAbrir,
                retomarUltimo = estado.ajustes.retomarUltimo,
                temUltimoCanal = estado.ultimoCanalChave != null,
                crashAnterior = crashAnterior,
            )
            if (decisao.importarAutomatico) {
                estado.listas
                    .filter {
                        listaVencida(
                            it.importadoEm,
                            System.currentTimeMillis(),
                            estado.ajustes.intervaloAtualizacaoHoras,
                        )
                    }
                    .forEach { lista ->
                        runCatching { importarLista(lista) }.onFailure {
                            RegistroErro.registrar(contexto, "abertura (atualizar lista)", it)
                        }
                    }
            }
        }

        // Retomar último canal ao abrir (ajuste da base), uma vez só.
        LaunchedEffect(canais, modoSeguro) {
            val lista = canais ?: return@LaunchedEffect
            if (modoSeguro || crashAnterior || retomou ||
                !estado.ajustes.retomarUltimo
            ) {
                return@LaunchedEffect
            }
            val chave = estado.ultimoCanalChave ?: return@LaunchedEffect
            val canal = lista.canais.firstOrNull { itemDeCanal(it).chave == chave }
                ?: return@LaunchedEffect
            if (canal.fontes.isEmpty()) return@LaunchedEffect
            // So depois da primeira tela estavel, isolado: falha aqui
            // nao fecha o app, fica na lista de canais.
            delay(1200)
            // Se ele ja navegou/abriu algo, nao sequestra a tela.
            if (pedido != null || detalheCanal != null || detalheVod != null ||
                buscaAberta || aba != 0
            ) {
                retomou = true
                return@LaunchedEffect
            }
            retomou = true
            runCatching {
                detalheCanal = canal
                tocarCanal(
                canal,
                    br.night.proto.data.ordenarFontes(
                        canal.fontes, estado.fonteQueTocou[chave],
                    ),
                    0,
                )
            }.onFailure {
                pedido = null
                RegistroErro.registrar(contexto, "abertura (retomar canal)", it)
            }
        }

        fun sairPlayer() {
            runCatching { MarcadorSessao.limparPlayer(contexto) }
            playerTelaCheia = false
            runCatching {
                val act = contexto as? android.app.Activity
                act?.requestedOrientation =
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                // Barras do sistema voltam ao normal fora do player.
                if (act != null) {
                    aplicarBarrasSistema(act, imersivo = false, mostrar = true)
                }
            }
            pedido = null
        }

        val pedidoAtual = pedido
        if (pedidoAtual != null) {
            BackHandler { sairPlayer() }
            androidx.compose.runtime.key(pedidoAtual.item.chave + pedidoAtual.titulo) {
                PlayerScreen(
                    pedido = pedidoAtual,
                    receitas = receitas,
                    motorReceita = motorReceita,
                    ajustes = estado.ajustes,
                    favorito = estado.ehFavorito(
                        // Favorito de episódio vale para a série.
                        if (pedidoAtual.item.tipo == "episodio") {
                            chaveItem("serie", pedidoAtual.item.titulo, pedidoAtual.item.ano)
                        } else {
                            pedidoAtual.item.chave
                        },
                    ),
                    aoAlternarFavorito = {
                        val item = if (pedidoAtual.item.tipo == "episodio") {
                            pedidoAtual.item.copy(
                                chave = chaveItem(
                                    "serie", pedidoAtual.item.titulo, pedidoAtual.item.ano,
                                ),
                                tipo = "serie",
                                temporada = null, episodio = null,
                            )
                        } else {
                            pedidoAtual.item
                        }
                        estado.alternarFavorito(item)
                        refrescar()
                    },
                    aoRegistrarRecente = { estado.registrarRecente(it) },
                    aoProgresso = { chave, pos, dur ->
                        estado.atualizarProgresso(chave, pos, dur)
                    },
                    aoFonteTocou = { chave, astro ->
                        if (estado.fonteQueTocou[chave] != astro) {
                            estado.fonteQueTocou[chave] = astro
                            estado.salvar()
                        }
                    },
                    aoTrocarCanal = { canal ->
                        // Troca direto no player, mantendo tela
                        // cheia/orientação; sem passar pelo detalhe
                        // (voltar sai para a lista, não p/ detalhe velho).
                        detalheCanal = null
                        tocarCanal(
                            canal,
                            br.night.proto.data.ordenarFontes(
                                canal.fontes,
                                estado.fonteQueTocou[itemDeCanal(canal).chave],
                            ),
                            0,
                            telaCheiaInicial = playerTelaCheia,
                        )
                    },
                    aoTelaCheiaMudou = { playerTelaCheia = it },
                    aoVoltar = { sairPlayer() },
                )
            }
            return@MaterialTheme
        }

        val canalDetalhe = detalheCanal
        if (canalDetalhe != null) {
            BackHandler { detalheCanal = null }
            val item = itemDeCanal(canalDetalhe)
            DetalheCanal(
                canal = canalDetalhe,
                receitas = receitas,
                motorReceita = motorReceita,
                favorito = estado.ehFavorito(item.chave),
                astroLembrado = estado.fonteQueTocou[item.chave],
                aoFavoritar = { estado.alternarFavorito(item); refrescar() },
                aoAssistir = { fontes, indice ->
                    playerTelaCheia = false
                    tocarCanal(canalDetalhe, fontes, indice)
                },
                aoVoltar = { detalheCanal = null },
            )
            return@MaterialTheme
        }

        val vodDetalhe = detalheVod
        if (vodDetalhe != null) {
            BackHandler { detalheVod = null }
            val item = itemDeVod(vodDetalhe)
            val recente = estado.recentes.firstOrNull { it.chave == item.chave }
            DetalheVod(
                titulo = vodDetalhe,
                catalogo = catalogo,
                receitas = receitas,
                motorReceita = motorReceita,
                favorito = estado.ehFavorito(item.chave),
                astroLembrado = estado.fonteQueTocou[item.chave],
                posicaoRecenteMs = recente?.posicaoMs ?: 0,
                episodioInicial = episodioInicial,
                audioPadrao = estado.ajustes.audioPadrao,
                aoFavoritar = { estado.alternarFavorito(item); refrescar() },
                aoAssistir = { fontes, indice, episodio ->
                    playerTelaCheia = false
                    runCatching { MarcadorSessao.marcarPlayerAberto(contexto) }
                    val itemPlay = itemDeVod(vodDetalhe, episodio)
                    val recentePlay = estado.recentes
                        .firstOrNull { it.chave == itemPlay.chave }
                    val posicao = posicaoRetomarMs(
                        recentePlay?.posicaoMs ?: 0,
                        recentePlay?.duracaoMs ?: 0,
                    )
                    pedido = PedidoPlay(
                        titulo = if (episodio != null) {
                            "${vodDetalhe.titulo} · T${episodio.first} E${episodio.second}"
                        } else {
                            vodDetalhe.titulo
                        },
                        subtitulo = listOfNotNull(
                            vodDetalhe.ano?.toString(), vodDetalhe.categoria,
                            fontes.getOrNull(indice)?.audio?.let {
                                if (it == "dub") "Dublado" else "Legendado"
                            },
                        ).joinToString(" · "),
                        fontes = fontes,
                        indiceInicial = indice,
                        aoVivo = false,
                        item = itemPlay,
                        posicaoInicialMs = posicao,
                        rotuloExtra = "Detalhes",
                        astroLembrado = estado.fonteQueTocou[itemPlay.chave],
                    )
                },
                aoVoltar = { detalheVod = null },
            )
            return@MaterialTheme
        }

        if (buscaAberta) {
            BackHandler { buscaAberta = false }
            TelaBusca(
                secaoInicial = secao,
                canais = canais?.canais.orEmpty(),
                catalogo = catalogo,
                estado = estado,
                aoAbrirCanal = { buscaAberta = false; detalheCanal = it },
                aoAbrirVod = { buscaAberta = false; episodioInicial = null; detalheVod = it },
                aoVoltar = { buscaAberta = false },
            )
            return@MaterialTheme
        }

        // ---------- telas-raiz: barra inferior (portrait) / trilho (landscape) ----------
        val configuracao = LocalConfiguration.current
        val paisagem = configuracao.screenWidthDp > configuracao.screenHeightDp
        // Guia nasce escondida (padrão desligado); ligar o ajuste em
        // Configurações mostra a aba na hora, sem reiniciar.
        val abasVisiveis = indicesAbasVisiveis(estado.ajustes.mostrarGuia)
        if (aba !in abasVisiveis) aba = 0
        // bump lido para recompor após mutações do estado persistido
        @Suppress("UNUSED_EXPRESSION") bump

        @Composable
        fun ConteudoRaiz() {
            when (aba) {
                0 -> TelaInicio(
                    secao = secao,
                    aoSecao = { secao = it },
                    canais = canais,
                    catalogo = catalogo,
                    vodVersao = vodVersao,
                    categoriaTv = categoriaTv,
                    categoriaFilme = categoriaFilme,
                    categoriaSerie = categoriaSerie,
                    aoCategoria = { qual, valor ->
                        when (qual) {
                            0 -> categoriaTv = valor
                            1 -> categoriaFilme = valor
                            else -> categoriaSerie = valor
                        }
                    },
                    nomeListaCanais = estado.listas
                        .firstOrNull { it.tipo == "canais" || it.tipo == "mista" }?.nome,
                    nomeListaVod = estado.listas
                        .firstOrNull { it.tipo == "vod" || it.tipo == "mista" }?.nome,
                    importando = progressoLista.value.values.firstOrNull(),
                    ordenacao = estado.ajustes.ordenacao,
                    aoBuscar = { buscaAberta = true },
                    aoAbrirCanal = { detalheCanal = it },
                    aoAbrirVod = { episodioInicial = null; detalheVod = it },
                    aoIrListas = { aba = 3 },
                    continuar = itensContinuar(estado.recentes),
                    catalogoContinuar = catalogo,
                    aoAbrirContinuar = { titulo, episodio ->
                        episodioInicial = episodio
                        detalheVod = titulo
                    },
                    aoRemoverContinuar = {
                        estado.removerContinuar(it); refrescar()
                    },
                    aoMarcarAssistido = {
                        estado.marcarAssistido(it); refrescar()
                    },
                )
                1 -> TelaGuia(
                    canais = canais,
                    guia = guiaEpg,
                    carregandoEpg = carregandoEpg,
                    avisoEpg = avisoEpg,
                    aoAtualizarEpg = { versaoEpg++ },
                    aoTocarCanal = { canal ->
                        tocarCanal(
                            canal,
                            ordenarFontes(
                                canal.fontes,
                                estado.fonteQueTocou[itemDeCanal(canal).chave],
                            ),
                            0,
                        )
                    },
                    aoIrInicio = { aba = 0; secao = 0 },
                )
                2 -> TelaFavoritos(
                    estado = estado,
                    canais = canais?.canais.orEmpty(),
                    catalogo = catalogo,
                    aoAbrirCanal = { detalheCanal = it },
                    aoAbrirVod = { titulo, episodio ->
                        episodioInicial = episodio
                        detalheVod = titulo
                    },
                    aoMudar = { refrescar() },
                )
                3 -> TelaListas(
                    estado = estado,
                    progresso = progressoLista.value,
                    erros = erroLista.value,
                    aoImportar = { importarLista(it) },
                    aoMudar = { refrescar() },
                    aoVerConteudo = { lista ->
                        aba = 0
                        secao = if (lista.tipo == "vod") 1 else 0
                    },
                )
                else -> TelaAjustes(
                    estado = estado,
                    aoMudar = { refrescar() },
                )
            }
        }

        // Voltar previsível nas abas: de qualquer aba volta para o
        // Início; no Início, o voltar do sistema sai do app.
        BackHandler(enabled = aba != 0) { aba = 0 }

        if (paisagem) {
            Row(Modifier.fillMaxSize().background(NightCores.Fundo)) {
                Column(
                    Modifier
                        .width(if (configuracao.screenWidthDp >= 720) 88.dp else 68.dp)
                        .fillMaxHeight()
                        .background(NightCores.Painel)
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    abasVisiveis.forEach { indice ->
                        ItemNavegacao(
                            icone = ABAS[indice].first,
                            rotulo = ABAS[indice].second,
                            ativo = aba == indice,
                        ) { aba = indice }
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) { ConteudoRaiz() }
            }
        } else {
            Column(Modifier.fillMaxSize().background(NightCores.Fundo)) {
                Box(Modifier.weight(1f).fillMaxWidth()) { ConteudoRaiz() }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(NightCores.Painel)
                        .navigationBarsPadding()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    abasVisiveis.forEach { indice ->
                        ItemNavegacao(
                            icone = ABAS[indice].first,
                            rotulo = ABAS[indice].second,
                            ativo = aba == indice,
                        ) { aba = indice }
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemNavegacao(
    icone: androidx.compose.ui.graphics.vector.ImageVector,
    rotulo: String,
    ativo: Boolean,
    aoClicar: () -> Unit,
) {
    Column(
        Modifier
            .widthIn(min = 64.dp)
            .heightIn(min = 60.dp)
            .focoDpad(FormaCard)
            .clickable { aoClicar() }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        // Mesmo estado visual em todas as abas: amarelo = ativa,
        // cinza = inativa (Favoritos não fica "aceso" sozinho).
        Icon(
            icone,
            contentDescription = rotulo,
            tint = if (ativo) NightCores.Destaque else NightCores.TextoSecundario,
            modifier = Modifier.size(24.dp),
        )
        Text(
            rotulo,
            color = if (ativo) NightCores.Destaque else NightCores.TextoSecundario,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = if (ativo) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun TelaInicio(
    secao: Int,
    aoSecao: (Int) -> Unit,
    canais: ResultadoImportacao?,
    catalogo: Catalogo,
    vodVersao: Int,
    categoriaTv: String?,
    categoriaFilme: String?,
    categoriaSerie: String?,
    aoCategoria: (Int, String?) -> Unit,
    nomeListaCanais: String?,
    nomeListaVod: String?,
    importando: String?,
    ordenacao: String = "Nome",
    aoBuscar: () -> Unit,
    aoAbrirCanal: (Canal) -> Unit,
    aoAbrirVod: (TituloVod) -> Unit,
    aoIrListas: () -> Unit,
    continuar: List<ItemSalvo> = emptyList(),
    catalogoContinuar: Catalogo? = null,
    aoAbrirContinuar: (TituloVod, Pair<Int, Int>?) -> Unit = { _, _ -> },
    aoRemoverContinuar: (String) -> Unit = {},
    aoMarcarAssistido: (String) -> Unit = {},
) {
    val configuracao = LocalConfiguration.current
    val paisagem = configuracao.screenWidthDp > configuracao.screenHeightDp

    var categoriasVod by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var totalVod by remember { mutableIntStateOf(0) }
    LaunchedEffect(secao, vodVersao) {
        if (secao > 0) {
            val tipo = if (secao == 1) "filme" else "serie"
            // Catalogo quebrado nao fecha o app: secao abre vazia.
            val resultado = runCatching {
                withContext(Dispatchers.IO) {
                    catalogo.categorias(tipo) to catalogo.total(tipo)
                }
            }.getOrNull()
            if (resultado != null) {
                categoriasVod = resultado.first
                totalVod = resultado.second
            }
        }
    }

    val categoriasCanais = remember(canais) {
        canais?.canais.orEmpty()
            .groupingBy { it.categoria }.eachCount()
            .entries.sortedBy { it.key }.map { it.key to it.value }
    }
    val categoriaAtual = when (secao) {
        0 -> categoriaTv
        1 -> categoriaFilme
        else -> categoriaSerie
    }
    val categorias = if (secao == 0) categoriasCanais else categoriasVod
    val totalSecao = if (secao == 0) canais?.canais?.size ?: 0 else totalVod

    val subtitulo = when {
        secao == 0 && canais != null ->
            "TV ao vivo · ${formatarNumero(canais.canais.size)} canais" +
                " · ${formatarNumero(canais.totalFontes)} fontes" +
                " · ${formatarNumero(canais.comReserva)} com reserva" +
                (canais.versao?.let { " · lista de $it" } ?: "") +
                (nomeListaCanais?.let { " · $it" } ?: "")
        secao == 1 -> "Filmes · ${formatarNumero(totalVod)} títulos" +
            (nomeListaVod?.let { " · $it" } ?: "")
        secao == 2 -> "Séries · ${formatarNumero(totalVod)} títulos" +
            (nomeListaVod?.let { " · $it" } ?: "")
        else -> "Importe uma lista para começar"
    }
    // Deitado o subtítulo é curto (mockup Modelo C): a contagem da
    // seção cabe na coluna das categorias sem comer altura da grade.
    val subtituloCurto = when {
        secao == 0 && canais != null ->
            "TV ao vivo · ${formatarNumero(canais.canais.size)} canais"
        secao == 1 -> "Filmes · ${formatarNumero(totalVod)}"
        secao == 2 -> "Séries · ${formatarNumero(totalVod)}"
        else -> "Importe uma lista"
    }

    @Composable
    fun BannerImportando() {
        // Progresso da importação com contexto, sem apagar as contagens.
        if (importando != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp)
                    .background(NightCores.Painel, FormaCard)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icones.Atualizar, contentDescription = null,
                    tint = NightCores.Destaque, modifier = Modifier.size(20.dp))
                Text(
                    "Atualizando a lista — $importando",
                    color = NightCores.Texto,
                    fontSize = 14.sp,
                )
            }
        }
    }

    @Composable
    fun SegmentadoSecoes(modifier: Modifier = Modifier) {
        Segmentado(
            opcoes = listOf("TV ao vivo", "Filmes", "Séries"),
            selecionada = secao,
            modifier = modifier,
            icones = listOf(Icones.Tv, Icones.Filme, Icones.Serie),
            // Abrir a tela ou trocar de seção: foco visível na
            // seção atual; um OK na vizinha troca na hora.
            solicitarFocoEm = secao,
        ) { aoSecao(it) }
    }

    // Campo de busca contextual: abre a tela Busca já na seção.
    @Composable
    fun BarraBusca(modifier: Modifier = Modifier) {
        Row(
            modifier
                .height(52.dp)
                .background(NightCores.Painel, androidx.compose.foundation.shape.RoundedCornerShape(26.dp))
                .focoDpad(androidx.compose.foundation.shape.RoundedCornerShape(26.dp))
                .clickable { aoBuscar() }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icones.Busca, contentDescription = null, tint = NightCores.TextoSecundario, modifier = Modifier.size(21.dp))
            Text(
                when (secao) {
                    0 -> "Buscar canal"
                    1 -> "Buscar filme"
                    else -> "Buscar série"
                },
                color = NightCores.TextoSecundario,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    // Modelo C: coluna de categorias à esquerda, rolagem própria.
    // A posição da coluna só é reposicionada ao trocar de seção
    // (para a categoria escolhida daquela seção aparecer); trocar
    // de categoria não mexe na rolagem nem tira o foco do item.
    @Composable
    fun ColunaCategorias(modifier: Modifier = Modifier) {
        val estadoColuna = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(secao) {
            val indice = if (categoriaAtual == null) {
                0
            } else {
                categorias.indexOfFirst { it.first == categoriaAtual }
                    .let { if (it < 0) 0 else it + 1 }
            }
            if (indice > 0) estadoColuna.scrollToItem(indice)
        }
        LazyColumn(
            modifier.fillMaxHeight(),
            state = estadoColuna,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "§todos") {
                LinhaCategoria(
                    "Todos", totalSecao, categoriaAtual == null,
                    altura = if (configuracao.screenHeightDp < 480) 44 else 48,
                ) { aoCategoria(secao, null) }
            }
            items(categorias, key = { it.first }) { (nome, qtd) ->
                LinhaCategoria(
                    nome, qtd, categoriaAtual == nome,
                    altura = if (configuracao.screenHeightDp < 480) 44 else 48,
                ) { aoCategoria(secao, nome) }
            }
        }
    }

    @Composable
    fun ConteudoGrade() {
        if (secao == 0) {
            val filtrados = remember(canais, categoriaTv, ordenacao) {
                val base = canais?.canais.orEmpty().filter {
                    categoriaTv == null || it.categoria == categoriaTv
                }
                if (ordenacao == "Categoria") {
                    base.sortedWith(
                        compareBy({ it.categoria.lowercase() },
                            { it.nome.lowercase() }),
                    )
                } else {
                    base.sortedBy { it.nome.lowercase() }
                }
            }
            Column(Modifier.fillMaxSize()) {
                TextoSecundario(
                    "${formatarNumero(filtrados.size)} canais" +
                        (categoriaTv?.let { " em $it" } ?: ""),
                    Modifier.padding(bottom = 6.dp),
                )
                if (paisagem) {
                    // Deitado os canais também ocupam a largura toda:
                    // grade de cards em vez de uma coluna estreita.
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(260.dp),
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(
                            filtrados.withIndex().toList(),
                            key = { (i, c) -> "$i|" + c.nome + "|" + c.categoria },
                        ) { (_, canal) ->
                            CardCanal(canal) { aoAbrirCanal(canal) }
                        }
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(filtrados, key = { i, c -> "$i|" + c.nome + "|" + c.categoria }) { _, canal ->
                            CardCanal(canal) { aoAbrirCanal(canal) }
                        }
                    }
                }
            }
        } else {
            GradeVod(
                ordenacao = ordenacao,
                catalogo = catalogo,
                tipo = if (secao == 1) "filme" else "serie",
                categoria = categoriaAtual,
                termo = "",
                vodVersao = vodVersao,
                larguraMinimaCapa = if (paisagem) 118 else 104,
                aoAbrir = aoAbrirVod,
            )
        }
    }

    @Composable
    fun Corpo() {
        if (totalSecao == 0 && importando == null) {
            EstadoVazio(
                "Nada importado nesta seção ainda. Importe a lista em Minhas Listas.",
                botao = "Ir para Listas",
            ) { aoIrListas() }
        } else {
            ConteudoGrade()
        }
    }

    if (paisagem) {
        // Modelo C (escolhido por o usuário em 2026-12-24): menu
        // lateral + coluna de categorias + grade ocupando o resto.
        // Vale para celular deitado, TV e projetor — sem o corte
        // de altura que jogava o celular deitado na faixa apertada.
        Row(
            Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                Modifier
                    .width(
                        when {
                            configuracao.screenWidthDp >= 900 -> 232.dp
                            configuracao.screenWidthDp >= 720 -> 208.dp
                            else -> 176.dp
                        },
                    )
                    .fillMaxHeight(),
            ) {
                TituloTela("Night Air", tamanho = 26)
                TextoSecundario(
                    subtituloCurto,
                    Modifier.padding(top = 2.dp, bottom = 10.dp),
                )
                BannerImportando()
                if (totalSecao > 0) {
                    ColunaCategorias(Modifier.weight(1f))
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SegmentadoSecoes(Modifier.weight(1f))
                    BarraBusca(
                        Modifier.width(
                            if (configuracao.screenWidthDp >= 720) 190.dp else 152.dp,
                        ),
                    )
                }
                if (continuar.isNotEmpty()) {
                    FileiraContinuar(
                        itens = continuar,
                        catalogo = catalogoContinuar,
                        aoAbrir = aoAbrirContinuar,
                        aoRemover = aoRemoverContinuar,
                        aoMarcarAssistido = aoMarcarAssistido,
                        compacto = true,
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp)) {
                    Corpo()
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            TituloTela("Night Air")
            TextoSecundario(subtitulo)
            BannerImportando()
            SegmentadoSecoes(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
            BarraBusca(Modifier.fillMaxWidth())
            if (continuar.isNotEmpty()) {
                FileiraContinuar(
                    itens = continuar,
                    catalogo = catalogoContinuar,
                    aoAbrir = aoAbrirContinuar,
                    aoRemover = aoRemoverContinuar,
                    aoMarcarAssistido = aoMarcarAssistido,
                )
            }
            if (totalSecao == 0 && importando == null) {
                Corpo()
            } else {
                Column(Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp)) {
                    if (categorias.isNotEmpty()) {
                        LazyRow(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item {
                                Chip("Todos", totalSecao, categoriaAtual == null) {
                                    aoCategoria(secao, null)
                                }
                            }
                            items(categorias, key = { it.first }) { (nome, qtd) ->
                                Chip(nome, qtd, categoriaAtual == nome) {
                                    aoCategoria(secao, nome)
                                }
                            }
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) { ConteudoGrade() }
                }
            }
        }
    }
}
/** Grade de capas 2:3 paginada (60 por página, rolagem infinita). */
@Composable
private fun GradeVod(
    ordenacao: String = "Nome",
    catalogo: Catalogo,
    tipo: String,
    categoria: String?,
    termo: String,
    vodVersao: Int = 0,
    larguraMinimaCapa: Int = 104,
    aoAbrir: (TituloVod) -> Unit,
) {
    var itens by remember(tipo, categoria, termo, vodVersao, ordenacao) {
        mutableStateOf<List<TituloVod>>(emptyList())
    }
    var fim by remember(tipo, categoria, termo, vodVersao, ordenacao) { mutableStateOf(false) }
    var carregando by remember(tipo, categoria, termo, vodVersao, ordenacao) { mutableStateOf(false) }
    val escopo = rememberCoroutineScope()
    val estadoGrade = rememberLazyGridState()

    fun carregarMais() {
        if (carregando || fim) return
        carregando = true
        val deslocamento = itens.size
        escopo.launch {
            try {
                val pagina = withContext(Dispatchers.IO) {
                    catalogo.pagina(tipo, categoria, termo, 60, deslocamento, ordenacao)
                }
                itens = itens + pagina
                if (pagina.size < 60) fim = true
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                fim = true
            } finally {
                carregando = false
            }
        }
    }

    LaunchedEffect(tipo, categoria, termo, vodVersao, ordenacao) { carregarMais() }
    LaunchedEffect(estadoGrade, itens.size) {
        snapshotFlow {
            estadoGrade.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }.distinctUntilChanged().collect { ultimo ->
            if (itens.isNotEmpty() && ultimo >= itens.size - 12) carregarMais()
        }
    }

    Column {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(larguraMinimaCapa.dp),
            state = estadoGrade,
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(itens, key = { it.tipo + it.id }) { titulo ->
                CardCapa(titulo) { aoAbrir(titulo) }
            }
        }
        if (carregando) TextoSecundario("Carregando…")
        if (!carregando && itens.isEmpty()) {
            EstadoVazio("Nada encontrado aqui.")
        }
    }
}

/**
 * Fileira Continuar assistindo: capa, barra de progresso e o que
 * falta; OK/toque abre o detalhe já no episódio (retoma de onde
 * parou), e dá para remover ou marcar como assistido sem sair daqui.
 */
@Composable
private fun FileiraContinuar(
    itens: List<ItemSalvo>,
    catalogo: Catalogo?,
    aoAbrir: (TituloVod, Pair<Int, Int>?) -> Unit,
    aoRemover: (String) -> Unit,
    aoMarcarAssistido: (String) -> Unit,
    // Deitado a fileira vira faixa baixa (card deitado), senão ela
    // come a altura que o Modelo C devolveu para a grade.
    compacto: Boolean = false,
) {
    val escopo = rememberCoroutineScope()
    fun abrir(item: ItemSalvo) {
        val tipo = if (item.tipo == "episodio") "serie" else item.tipo
        escopo.launch {
            val titulo = withContext(Dispatchers.IO) {
                catalogo?.buscarPorIdentidade(tipo, item.titulo, item.ano)
            }
            if (titulo != null) {
                aoAbrir(
                    titulo,
                    if (item.temporada != null && item.episodio != null) {
                        item.temporada to item.episodio
                    } else {
                        null
                    },
                )
            }
        }
    }
    if (compacto) {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Text(
                "Continuar assistindo",
                color = NightCores.Texto,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            LazyRow(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(itens, key = { it.chave }) { item ->
                    Row(
                        Modifier
                            .width(252.dp)
                            .height(86.dp)
                            .background(NightCores.Painel, FormaCard)
                            .focoDpad(FormaCard)
                            .clickable { abrir(item) }
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QuadradoLogo(
                            item.titulo, item.imagem, tamanho = 64,
                            iconePlaceholder = if (item.tipo == "episodio") {
                                Icones.Serie
                            } else {
                                Icones.Filme
                            },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.titulo,
                                color = NightCores.Texto,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val detalhe = listOfNotNull(
                                if (item.temporada != null) {
                                    "T${item.temporada} · E${item.episodio}"
                                } else {
                                    null
                                },
                                textoFaltam(item.posicaoMs, item.duracaoMs),
                            ).joinToString(" · ")
                            if (detalhe.isNotEmpty()) {
                                Text(
                                    detalhe,
                                    color = NightCores.TextoSecundario,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp)
                                    .height(4.dp)
                                    .background(NightCores.Borda, FormaPilula),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(
                                            fracaoAssistida(
                                                item.posicaoMs, item.duracaoMs,
                                            ).coerceIn(0f, 1f),
                                        )
                                        .height(4.dp)
                                        .background(NightCores.Destaque, FormaPilula),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Remover",
                                    color = NightCores.TextoSecundario,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .focoDpad(FormaPilula)
                                        .clickable { aoRemover(item.chave) }
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                )
                                Text(
                                    "Assistido",
                                    color = NightCores.TextoSecundario,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .focoDpad(FormaPilula)
                                        .clickable { aoMarcarAssistido(item.chave) }
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(
            "Continuar assistindo",
            color = NightCores.Texto,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        LazyRow(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(itens, key = { it.chave }) { item ->
                Column(Modifier.width(132.dp)) {
                    val sintetico = TituloVod(
                        tipo = if (item.tipo == "episodio") "serie" else item.tipo,
                        titulo = item.titulo,
                        ano = item.ano,
                        categoria = item.categoria,
                        generos = null,
                        capa = item.imagem,
                        sinopse = null,
                    )
                    CardCapa(
                        sintetico,
                        progresso = fracaoAssistida(
                            item.posicaoMs, item.duracaoMs,
                        ),
                    ) {
                        val tipo = if (item.tipo == "episodio") {
                            "serie"
                        } else {
                            item.tipo
                        }
                        escopo.launch {
                            val titulo = withContext(Dispatchers.IO) {
                                catalogo?.buscarPorIdentidade(
                                    tipo, item.titulo, item.ano,
                                )
                            }
                            if (titulo != null) {
                                aoAbrir(
                                    titulo,
                                    if (item.temporada != null &&
                                        item.episodio != null
                                    ) {
                                        item.temporada to item.episodio
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                    if (item.temporada != null) {
                        TextoSecundario(
                            "Temporada ${item.temporada} · Episódio ${item.episodio}",
                        )
                    }
                    textoFaltam(item.posicaoMs, item.duracaoMs)?.let {
                        TextoSecundario(it)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Remover",
                            color = NightCores.TextoSecundario,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .focoDpad(FormaPilula)
                                .clickable { aoRemover(item.chave) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        Text(
                            "Assistido",
                            color = NightCores.TextoSecundario,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .focoDpad(FormaPilula)
                                .clickable { aoMarcarAssistido(item.chave) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelaGuia(
    canais: ResultadoImportacao?,
    guia: GuiaEpg?,
    carregandoEpg: Boolean,
    avisoEpg: String?,
    aoAtualizarEpg: () -> Unit = {},
    aoTocarCanal: (Canal) -> Unit,
    aoIrInicio: () -> Unit,
) {
    var categoria by remember { mutableStateOf<String?>(null) }
    var agoraMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            agoraMs = System.currentTimeMillis()
        }
    }
    val hoje = remember(agoraMs / 3_600_000) {
        SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR")).format(Date())
            .replaceFirstChar { it.uppercase() }
    }
    val categorias = remember(canais) {
        canais?.canais.orEmpty().groupingBy { it.categoria }.eachCount()
            .entries.sortedBy { it.key }.map { it.key to it.value }
    }
    val casados = remember(guia, canais) {
        guia?.contarCasados(canais?.canais.orEmpty()) ?: 0
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TituloTela("Guia")
                TextoSecundario(
                    "Hoje · $hoje" +
                        if (guia != null && canais != null) {
                            " · $casados de ${canais.canais.size} canais " +
                                "com programação"
                        } else {
                            ""
                        },
                )
            }
            BotaoSecundario(
                if (carregandoEpg) "Atualizando…" else "Atualizar programação",
            ) { aoAtualizarEpg() }
        }
        when {
            canais == null -> Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .background(NightCores.Painel, FormaCard)
                    .padding(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Importe a lista de canais para ver a programação.",
                        color = NightCores.TextoSecundario,
                        fontSize = 15.sp,
                    )
                    BotaoPrimario("Ir para TV ao vivo", focoInicial = true) {
                        aoIrInicio()
                    }
                }
            }
            carregandoEpg && guia == null -> TextoSecundario(
                "Baixando a programação (EPG)…",
                Modifier.padding(vertical = 12.dp),
            )
            guia == null -> Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .background(NightCores.Painel, FormaCard)
                    .padding(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        avisoEpg ?: "Sem programação no momento.",
                        color = NightCores.TextoSecundario,
                        fontSize = 15.sp,
                    )
                    BotaoPrimario("Tentar de novo", focoInicial = true) {
                        aoAtualizarEpg()
                    }
                    BotaoSecundario("Ir para TV ao vivo") { aoIrInicio() }
                }
            }
            avisoEpg != null -> TextoSecundario(
                avisoEpg,
                Modifier.padding(vertical = 8.dp),
            )
        }
        if (categorias.isNotEmpty()) {
            LazyRow(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Chip("Todos", canais?.canais?.size, categoria == null) {
                        categoria = null
                    }
                }
                items(categorias, key = { it.first }) { (nome, qtd) ->
                    Chip(nome, qtd, categoria == nome) { categoria = nome }
                }
            }
        }
        val filtrados = canais?.canais.orEmpty()
            .filter { categoria == null || it.categoria == categoria }
        LazyColumn(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(
                filtrados,
                key = { i, c -> "$i|" + c.nome + "|" + c.categoria },
            ) { indice, canal ->
                LinhaGuia(
                    canal = canal,
                    guia = guia,
                    agoraMs = agoraMs,
                    focoInicial = indice == 0,
                ) { aoTocarCanal(canal) }
            }
        }
    }
}

/** Linha do guia: canal + agora (com progresso) + próximo. OK toca. */
@Composable
private fun LinhaGuia(
    canal: Canal,
    guia: GuiaEpg?,
    agoraMs: Long,
    focoInicial: Boolean,
    aoTocar: () -> Unit,
) {
    val par = remember(guia, canal, agoraMs / 60_000) {
        guia?.agoraProximo(canal, agoraMs)
    }
    val formatoHora = remember { SimpleDateFormat("HH:mm", Locale("pt", "BR")) }
    Row(
        Modifier
            .fillMaxWidth()
            .background(NightCores.Painel, FormaCard)
            .focoDpad()
            .solicitarFocoSe(focoInicial)
            .clickable { aoTocar() }
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuadradoLogo(canal.nome, canal.logo, tamanho = 56)
        Column(Modifier.weight(1f)) {
            Text(
                canal.nome,
                color = NightCores.Texto,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val agora = par?.first
            val proximo = par?.second
            if (agora == null && proximo == null) {
                TextoSecundario("Sem programação")
            } else {
                if (agora != null) {
                    Text(
                        "Agora · ${formatoHora.format(Date(agora.inicioMs))}–" +
                            "${formatoHora.format(Date(agora.fimMs))} · " +
                            agora.titulo,
                        color = NightCores.Destaque,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .height(4.dp)
                            .background(NightCores.Borda, FormaPilula),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(agora.progresso(agoraMs))
                                .height(4.dp)
                                .background(NightCores.Destaque, FormaPilula),
                        )
                    }
                }
                if (proximo != null) {
                    TextoSecundario(
                        "Depois · ${formatoHora.format(Date(proximo.inicioMs))} · " +
                            proximo.titulo,
                    )
                }
            }
        }
        Icon(
            Icones.Play, contentDescription = "Assistir",
            tint = NightCores.Destaque, modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun TelaBusca(
    secaoInicial: Int,
    canais: List<Canal>,
    catalogo: Catalogo,
    estado: Estado,
    aoAbrirCanal: (Canal) -> Unit,
    aoAbrirVod: (TituloVod) -> Unit,
    aoVoltar: () -> Unit,
) {
    var termo by remember { mutableStateOf("") }
    var filtro by remember { mutableIntStateOf(secaoInicial + 1) } // 0 Todos,1 TV,2 Filmes,3 Séries
    var resultadosFilme by remember { mutableStateOf<List<TituloVod>>(emptyList()) }
    var resultadosSerie by remember { mutableStateOf<List<TituloVod>>(emptyList()) }
    var totalFilme by remember { mutableIntStateOf(0) }
    var totalSerie by remember { mutableIntStateOf(0) }

    val termoNorm = normalizarTexto(termo)
    val resultadosCanal = remember(canais, termoNorm) {
        if (termoNorm.isEmpty()) emptyList()
        else canais.filter { normalizarTexto(it.nome).contains(termoNorm) }.take(60)
    }

    LaunchedEffect(termo) {
        if (termo.trim().length < 2) {
            resultadosFilme = emptyList()
            resultadosSerie = emptyList()
            totalFilme = 0
            totalSerie = 0
            return@LaunchedEffect
        }
        delay(300)
        val busca = runCatching {
            withContext(Dispatchers.IO) {
            listOf<Any>(
                catalogo.pagina("filme", null, termo, 60, 0),
                catalogo.pagina("serie", null, termo, 60, 0),
                catalogo.contarBusca("filme", termo),
                catalogo.contarBusca("serie", termo),
            )
            }
        }.getOrNull() ?: return@LaunchedEffect
        val (filmes, series, tf, ts) = busca
        @Suppress("UNCHECKED_CAST")
        resultadosFilme = filmes as List<TituloVod>
        @Suppress("UNCHECKED_CAST")
        resultadosSerie = series as List<TituloVod>
        totalFilme = tf as Int
        totalSerie = ts as Int
    }
    LaunchedEffect(termo) {
        if (termo.trim().length >= 3) {
            delay(1500)
            estado.registrarBusca(termo)
        }
    }

    val mostrarCanais = filtro == 0 || filtro == 1
    val mostrarFilmes = filtro == 0 || filtro == 2
    val mostrarSeries = filtro == 0 || filtro == 3
    val totalResultados = (if (mostrarCanais) resultadosCanal.size else 0) +
        (if (mostrarFilmes) totalFilme else 0) +
        (if (mostrarSeries) totalSerie else 0)

    val focoCampoBusca = remember { FocusRequester() }
    val focoVoltarBusca = remember { FocusRequester() }
    val gerenciadorFoco = LocalFocusManager.current
    val tecladoAbertoBusca = lembrarTecladoAberto()
    val controladorTecladoBusca = LocalSoftwareKeyboardController.current
    EsconderTecladoAoSair()
    // Só chega aqui quem selecionou Buscar de propósito: aí sim o
    // campo recebe foco e o teclado abre.
    LaunchedEffect(Unit) {
        runCatching { focoCampoBusca.requestFocus() }
    }
    // Voltar em camadas: 1º fecha o teclado e devolve o foco pra
    // tela (botão voltar/filtros), 2º sai da busca. Registrado
    // depois do voltar do App, então este é chamado primeiro.
    BackHandler {
        if (acaoVoltar(tecladoAbertoBusca, painelAberto = false) ==
            AcaoVoltar.FECHAR_TECLADO
        ) {
            controladorTecladoBusca?.hide()
            gerenciadorFoco.clearFocus(force = true)
            runCatching { focoVoltarBusca.requestFocus() }
        } else {
            controladorTecladoBusca?.hide()
            aoVoltar()
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .focoDpad(FormaPilula)
                    .focusRequester(focoVoltarBusca)
                    .clickable {
                        controladorTecladoBusca?.hide()
                        aoVoltar()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icones.Voltar, contentDescription = "Voltar",
                    tint = NightCores.Texto, modifier = Modifier.size(26.dp))
            }
            TituloTela("Busca")
        }
        OutlinedTextField(
            value = termo,
            onValueChange = { termo = it },
            label = { Text("Buscar canal, filme ou série") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    gerenciadorFoco.moveFocus(FocusDirection.Down)
                },
            ),
            trailingIcon = {
                if (termo.isNotEmpty()) {
                    Box(
                        Modifier.size(48.dp).focoDpad(FormaPilula)
                            .clickable { termo = "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icones.Fechar, contentDescription = "Limpar busca",
                            tint = NightCores.TextoSecundario,
                            modifier = Modifier.size(22.dp))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                .esconderTecladoAoPerderFoco()
                .focusRequester(focoCampoBusca),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("Todos", "TV ao vivo", "Filmes", "Séries").withIndex().toList()) {
                Chip(it.value, null, filtro == it.index) { filtro = it.index }
            }
        }
        if (termoNorm.isEmpty()) {
            if (estado.buscasRecentes.isNotEmpty()) {
                Text(
                    "Buscas recentes",
                    color = NightCores.Texto,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(top = 20.dp, bottom = 10.dp),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(estado.buscasRecentes) { recente ->
                        Chip(recente, null, selecionado = false) { termo = recente }
                    }
                }
            } else {
                EstadoVazio("Digite para buscar nos canais, filmes e séries.")
            }
            return@Column
        }
        TextoSecundario(
            "${formatarNumero(totalResultados)} resultado${if (totalResultados == 1) "" else "s"}",
            Modifier.padding(vertical = 10.dp),
        )
        if (totalResultados == 0) {
            EstadoVazio("Nada encontrado para '${termo.trim()}'.")
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (mostrarCanais && resultadosCanal.isNotEmpty()) {
                item { TextoSecundario("Canais") }
                itemsIndexed(resultadosCanal, key = { i, c -> "c$i" + c.nome + c.categoria }) { _, canal ->
                    CardCanal(canal) {
                        estado.registrarBusca(termo)
                        aoAbrirCanal(canal)
                    }
                }
            }
            if (mostrarFilmes && resultadosFilme.isNotEmpty()) {
                item { TextoSecundario("Filmes") }
                item {
                    GradeCapasFixa(resultadosFilme) { titulo ->
                        estado.registrarBusca(termo)
                        aoAbrirVod(titulo)
                    }
                }
            }
            if (mostrarSeries && resultadosSerie.isNotEmpty()) {
                item { TextoSecundario("Séries") }
                item {
                    GradeCapasFixa(resultadosSerie) { titulo ->
                        estado.registrarBusca(termo)
                        aoAbrirVod(titulo)
                    }
                }
            }
        }
    }
}

@Composable
private fun GradeCapasFixa(itens: List<TituloVod>, aoAbrir: (TituloVod) -> Unit) {
    val colunas = 3
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        itens.chunked(colunas).forEach { linha ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                linha.forEach { titulo ->
                    Box(Modifier.weight(1f)) { CardCapa(titulo) { aoAbrir(titulo) } }
                }
                repeat(colunas - linha.size) { Box(Modifier.weight(1f)) {} }
            }
        }
    }
}

@Composable
private fun TelaFavoritos(
    estado: Estado,
    canais: List<Canal>,
    catalogo: Catalogo,
    aoAbrirCanal: (Canal) -> Unit,
    aoAbrirVod: (TituloVod, Pair<Int, Int>?) -> Unit,
    aoMudar: () -> Unit,
) {
    var abaFav by remember { mutableIntStateOf(0) } // 0 Favoritos, 1 Recentes
    var filtro by remember { mutableIntStateOf(0) } // 0 Todos,1 TV,2 Filmes,3 Séries
    val escopo = rememberCoroutineScope()
    var aviso by remember { mutableStateOf<String?>(null) }

    fun passa(item: ItemSalvo): Boolean = when (filtro) {
        1 -> item.tipo == "canal"
        2 -> item.tipo == "filme"
        3 -> item.tipo == "serie" || item.tipo == "episodio"
        else -> true
    }

    val itens = (if (abaFav == 0) estado.favoritos else estado.recentes).filter(::passa)

    fun abrir(item: ItemSalvo) {
        aviso = null
        when (item.tipo) {
            "canal" -> {
                val canal = canais.firstOrNull {
                    chaveItem("canal", it.nome, categoria = it.categoria) == item.chave
                }
                if (canal != null) aoAbrirCanal(canal)
                else aviso = "Este canal não está mais na lista importada."
            }
            else -> {
                val tipo = if (item.tipo == "episodio") "serie" else item.tipo
                escopo.launch {
                    val titulo = withContext(Dispatchers.IO) {
                        catalogo.buscarPorIdentidade(tipo, item.titulo, item.ano)
                    }
                    if (titulo != null) {
                        aoAbrirVod(
                            titulo,
                            if (item.temporada != null && item.episodio != null) {
                                item.temporada to item.episodio
                            } else {
                                null
                            },
                        )
                    } else {
                        aviso = "Este título não está mais na lista importada."
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TituloTela("Favoritos e recentes")
        Column(
            Modifier.padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Segmentado(
                opcoes = listOf("Favoritos", "Recentes"),
                selecionada = abaFav,
                modifier = Modifier.fillMaxWidth(),
                solicitarFocoEm = abaFav,
            ) { abaFav = it }
            if (abaFav == 1 && estado.recentes.isNotEmpty()) {
                BotaoSecundario("Limpar recentes") {
                    estado.recentes.clear()
                    estado.salvar()
                    aoMudar()
                }
            }
        }
        LazyRow(
            Modifier.padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(listOf("Todos", "TV ao vivo", "Filmes", "Séries").withIndex().toList()) {
                Chip(it.value, null, filtro == it.index) { filtro = it.index }
            }
        }
        aviso?.let { TextoSecundario(it, Modifier.padding(bottom = 8.dp)) }
        if (itens.isEmpty()) {
            EstadoVazio(
                if (abaFav == 0) {
                    "Nenhum favorito ainda. Toque no coração de um canal, filme ou série."
                } else {
                    "Nada assistido ainda. O que você tocar aparece aqui."
                },
            )
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(itens, key = { it.chave }) { item ->
                if (item.tipo == "canal") {
                    val canal = canais.firstOrNull {
                        chaveItem("canal", it.nome, categoria = it.categoria) == item.chave
                    }
                    if (canal != null) {
                        CardCanal(canal, favorito = abaFav == 0) { abrir(item) }
                    } else {
                        CardSalvoGenerico(item, abaFav == 0) { abrir(item) }
                    }
                } else {
                    val sintetico = TituloVod(
                        tipo = if (item.tipo == "episodio") "serie" else item.tipo,
                        titulo = item.titulo,
                        ano = item.ano,
                        categoria = item.categoria,
                        generos = null,
                        capa = item.imagem,
                        sinopse = null,
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(NightCores.Painel, FormaCard)
                            .focoDpad()
                            .clickable { abrir(item) }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(54.dp)) {
                            // Sem clique próprio: a linha inteira é
                            // o alvo (parada dupla no D-pad, não).
                            CardCapa(
                                sintetico, favorito = abaFav == 0,
                                clicavel = false,
                            ) { abrir(item) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.titulo +
                                    if (item.temporada != null) {
                                        " · T${item.temporada} E${item.episodio}"
                                    } else {
                                        ""
                                    },
                                color = NightCores.Texto,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextoSecundario(
                                listOfNotNull(
                                    item.ano?.toString(),
                                    item.categoria.takeIf { it.isNotBlank() },
                                    if (abaFav == 1) tempoRelativo(item.quando) else null,
                                    if (abaFav == 1 && item.duracaoMs > item.posicaoMs &&
                                        item.posicaoMs > 0
                                    ) {
                                        "faltam ${(item.duracaoMs - item.posicaoMs) / 60000} min"
                                    } else {
                                        null
                                    },
                                ).joinToString(" · "),
                            )
                            if (abaFav == 1 && item.duracaoMs > 0 && item.posicaoMs > 0) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp)
                                        .height(4.dp)
                                        .background(NightCores.Borda, FormaPilula),
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth(
                                                (item.posicaoMs.toFloat() / item.duracaoMs)
                                                    .coerceIn(0f, 1f),
                                            )
                                            .height(4.dp)
                                            .background(NightCores.Destaque, FormaPilula),
                                    )
                                }
                            }
                        }
                        if (abaFav == 0) {
                            Icon(Icones.CoracaoCheio, contentDescription = "Favorito",
                                tint = NightCores.Destaque, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardSalvoGenerico(item: ItemSalvo, favorito: Boolean, aoClicar: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(NightCores.Painel, FormaCard)
            .focoDpad()
            .clickable { aoClicar() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        QuadradoLogo(item.titulo, item.imagem)
        Column(Modifier.weight(1f)) {
            Text(
                item.titulo,
                color = NightCores.Texto,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TextoSecundario(item.categoria)
        }
        if (favorito) {
            Icon(Icones.CoracaoCheio, contentDescription = "Favorito",
                tint = NightCores.Destaque, modifier = Modifier.size(18.dp))
        }
    }
}

private fun tempoRelativo(quando: Long): String {
    val diff = System.currentTimeMillis() - quando
    val minutos = diff / 60000
    return when {
        minutos < 1 -> "agora"
        minutos < 60 -> "há $minutos min"
        minutos < 1440 -> "há ${minutos / 60} h"
        else -> "há ${minutos / 1440} d"
    }
}

@Composable
private fun TelaListas(
    estado: Estado,
    progresso: Map<String, String>,
    erros: Map<String, String>,
    aoImportar: (ListaInfo) -> Unit,
    aoMudar: () -> Unit,
    aoVerConteudo: (ListaInfo) -> Unit,
) {
    var novoNome by remember { mutableStateOf("") }
    var novoLink by remember { mutableStateOf("") }
    var editandoId by remember { mutableStateOf<String?>(null) }
    var nomeEditado by remember { mutableStateOf("") }
    var linkEditado by remember { mutableStateOf("") }
    var removendoId by remember { mutableStateOf<String?>(null) }
    var avisoImportar by remember { mutableStateOf<String?>(null) }
    // Ao fechar edição/confirmação, o foco volta para a lista em
    // vez de sumir junto com o botão que saiu da tela.
    var focoVoltarId by remember { mutableStateOf<String?>(null) }
    var versaoFocoVoltar by remember { mutableIntStateOf(0) }
    val tecladoAbertoListas = lembrarTecladoAberto()
    val controladorTecladoListas = LocalSoftwareKeyboardController.current
    val gerenciadorFocoListas = LocalFocusManager.current
    EsconderTecladoAoSair()
    // Voltar em camadas: teclado -> edição/confirmação -> tela.
    BackHandler(
        enabled = tecladoAbertoListas ||
            editandoId != null || removendoId != null,
    ) {
        when (acaoVoltar(
            tecladoAbertoListas,
            editandoId != null || removendoId != null,
        )) {
            AcaoVoltar.FECHAR_TECLADO -> {
                controladorTecladoListas?.hide()
                gerenciadorFocoListas.clearFocus(force = true)
            }
            AcaoVoltar.FECHAR_PAINEL -> {
                controladorTecladoListas?.hide()
                focoVoltarId = editandoId ?: removendoId
                versaoFocoVoltar++
                editandoId = null
                removendoId = null
            }
            AcaoVoltar.VOLTAR_TELA -> Unit
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TituloTela("Minhas listas")
        // Formulário empilhado em largura total: nada espremido na vertical.
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = novoNome,
                onValueChange = { novoNome = it },
                label = { Text("Nome da lista") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
                    .esconderTecladoAoPerderFoco(),
            )
            OutlinedTextField(
                value = novoLink,
                onValueChange = { novoLink = it; avisoImportar = null },
                label = { Text("Colar link da lista") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
                    .esconderTecladoAoPerderFoco(),
            )
            BotaoPrimario(
                "Importar lista", Modifier.fillMaxWidth(),
                icone = Icones.Importar, focoInicial = true,
            ) {
                if (novoLink.isBlank()) {
                    avisoImportar = "Cole o link da lista antes de importar."
                    return@BotaoPrimario
                }
                val lista = ListaInfo(
                    id = "lista-${System.currentTimeMillis()}",
                    nome = nomeDeLista(novoNome, "desconhecida"),
                    link = novoLink.trim(),
                    tipo = "desconhecida",
                )
                estado.listas += lista
                estado.salvar()
                novoNome = ""
                novoLink = ""
                avisoImportar = null
                aoMudar()
                aoImportar(lista)
            }
            avisoImportar?.let { TextoSecundario(it) }
        }
        TextoSecundario("Listas importadas", Modifier.padding(bottom = 10.dp))
        LazyColumn(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(estado.listas, key = { it.id }) { lista ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(NightCores.Painel, FormaCard)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier
                                .width(52.dp)
                                .height(52.dp)
                                .background(NightCores.LogoFundo, FormaLogo),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                when (lista.tipo) {
                                    "canais" -> Icones.Tv
                                    "vod" -> Icones.Filme
                                    "mista" -> Icones.Listas
                                    else -> Icones.Listas
                                },
                                contentDescription = null,
                                tint = NightCores.Destaque,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                lista.nome,
                                color = NightCores.Texto,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextoSecundario(
                                listOfNotNull(
                                    when (lista.tipo) {
                                        "canais" -> "Canais"
                                        "vod" -> "Filmes e séries"
                                        "mista" -> "Canais, filmes e séries"
                                        else -> null
                                    },
                                    lista.contagem.takeIf { it.isNotBlank() },
                                ).joinToString(" · ").ifBlank { "Ainda não importada" },
                            )
                            lista.importadoEm?.let { quando ->
                                TextoSecundario(
                                    "Atualizada em " + SimpleDateFormat(
                                        "dd/MM/yyyy 'às' HH:mm", Locale("pt", "BR"),
                                    ).format(Date(quando)),
                                )
                            }
                            progresso[lista.id]?.let {
                                Text(it, color = NightCores.Destaque, fontSize = 13.sp)
                            }
                            erros[lista.id]?.let {
                                Text(it, color = NightCores.TextoSecundario, fontSize = 13.sp)
                            }
                        }
                        BotaoSecundario(
                            if (progresso.containsKey(lista.id)) "Atualizando…" else "Atualizar",
                            habilitado = !progresso.containsKey(lista.id),
                            icone = Icones.Atualizar,
                        ) { aoImportar(lista) }
                    }
                    if (editandoId == lista.id) {
                        OutlinedTextField(
                            value = nomeEditado,
                            onValueChange = { nomeEditado = it },
                            label = { Text("Nome da lista") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                                .esconderTecladoAoPerderFoco(),
                        )
                        OutlinedTextField(
                            value = linkEditado,
                            onValueChange = { linkEditado = it },
                            label = { Text("Link da lista") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                                .esconderTecladoAoPerderFoco(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BotaoPrimario(
                                "Salvar", Modifier.weight(1f),
                                focoInicial = true,
                            ) {
                                lista.nome = nomeDeLista(nomeEditado, lista.tipo)
                                if (linkEditado.isNotBlank()) lista.link = linkEditado.trim()
                                estado.salvar()
                                editandoId = null
                                focoVoltarId = lista.id
                                versaoFocoVoltar++
                                aoMudar()
                            }
                            BotaoSecundario("Cancelar", Modifier.weight(1f)) {
                                editandoId = null
                                focoVoltarId = lista.id
                                versaoFocoVoltar++
                            }
                        }
                    } else if (removendoId == lista.id) {
                        TextoSecundario(
                            "Remover \"${lista.nome}\"? Favoritos e recentes dela " +
                                "continuam guardados.",
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BotaoPrimario(
                                "Remover lista", Modifier.weight(1f),
                                icone = Icones.Lixeira, focoInicial = true,
                            ) {
                                estado.listas.remove(lista)
                                estado.salvar()
                                removendoId = null
                                aoMudar()
                            }
                            BotaoSecundario("Cancelar", Modifier.weight(1f)) {
                                removendoId = null
                                focoVoltarId = lista.id
                                versaoFocoVoltar++
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BotaoSecundario(
                                    "Renomear", Modifier.weight(1f),
                                    icone = Icones.Editar,
                                    focoInicial = focoVoltarId == lista.id,
                                    chaveFoco = versaoFocoVoltar,
                                ) {
                                    editandoId = lista.id
                                    nomeEditado = lista.nome
                                    linkEditado = lista.link
                                }
                                BotaoSecundario(
                                    "Ver conteúdo", Modifier.weight(1.15f),
                                    icone = Icones.Inicio,
                                ) {
                                    aoVerConteudo(lista)
                                }
                            }
                            BotaoSecundario(
                                "Remover lista", Modifier.fillMaxWidth(),
                                icone = Icones.Lixeira,
                            ) {
                                // Ajuste "Confirmar antes de remover lista":
                                // desligado remove direto, ligado pede confirmação.
                                if (estado.ajustes.confirmarRemoverLista) {
                                    removendoId = lista.id
                                } else {
                                    estado.listas.remove(lista)
                                    estado.salvar()
                                    aoMudar()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelaAjustes(estado: Estado, aoMudar: () -> Unit) {
    var confirmarLimparCache by remember { mutableStateOf(false) }
    var confirmarLimparHistorico by remember { mutableStateOf(false) }
    val tecladoAbertoAjustes = lembrarTecladoAberto()
    val controladorTecladoAjustes = LocalSoftwareKeyboardController.current
    val gerenciadorFocoAjustes = LocalFocusManager.current
    EsconderTecladoAoSair()
    // Voltar em camadas: teclado (campo EPG) -> confirmação -> tela.
    BackHandler(
        enabled = tecladoAbertoAjustes ||
            confirmarLimparCache || confirmarLimparHistorico,
    ) {
        when (acaoVoltar(
            tecladoAbertoAjustes,
            confirmarLimparCache || confirmarLimparHistorico,
        )) {
            AcaoVoltar.FECHAR_TECLADO -> {
                controladorTecladoAjustes?.hide()
                gerenciadorFocoAjustes.clearFocus(force = true)
            }
            AcaoVoltar.FECHAR_PAINEL -> {
                confirmarLimparCache = false
                confirmarLimparHistorico = false
            }
            AcaoVoltar.VOLTAR_TELA -> Unit
        }
    }
    var aviso by remember { mutableStateOf<String?>(null) }
    val ajustes = estado.ajustes
    val contexto = LocalContext.current
    val pipSuportado = android.os.Build.VERSION.SDK_INT >= 26 &&
        contexto.packageManager.hasSystemFeature(
            android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE,
        )

    fun salvar() {
        estado.salvar()
        aoMudar()
    }

    @Composable
    fun TituloSecao(texto: String) {
        Text(
            texto,
            color = NightCores.Destaque,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
        )
    }

    @Composable
    fun Cartao(conteudo: @Composable () -> Unit) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(NightCores.Painel, FormaCard),
        ) { conteudo() }
    }

    @Composable
    fun LinhaInterruptor(
        icone: androidx.compose.ui.graphics.vector.ImageVector,
        rotulo: String,
        ligado: Boolean,
        subtitulo: String? = null,
        habilitado: Boolean = true,
        focoInicial: Boolean = false,
        aoMudarValor: (Boolean) -> Unit,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .focoDpad()
                .solicitarFocoSe(focoInicial && habilitado)
                .clickable(enabled = habilitado) { aoMudarValor(!ligado) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                icone, contentDescription = null,
                tint = if (habilitado) NightCores.Destaque
                else NightCores.TextoSecundario,
                modifier = Modifier.size(24.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    rotulo,
                    color = if (habilitado) NightCores.Texto
                    else NightCores.TextoSecundario,
                    fontSize = 16.sp,
                )
                if (subtitulo != null) {
                    Text(
                        subtitulo,
                        color = NightCores.TextoSecundario,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
            Switch(
                // A linha inteira é o alvo do D-pad; o Switch é só
                // desenho/toque, sem parada de foco própria.
                modifier = Modifier.focusProperties { canFocus = false },
                checked = ligado,
                onCheckedChange = if (habilitado) aoMudarValor else null,
                enabled = habilitado,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = NightCores.Destaque,
                    checkedThumbColor = NightCores.SobreDestaque,
                    uncheckedTrackColor = NightCores.SwitchOff,
                    uncheckedThumbColor = NightCores.Texto,
                ),
            )
        }
    }

    /** Linha de escolha: tocar alterna para a próxima opção da lista. */
    @Composable
    fun LinhaEscolha(
        icone: androidx.compose.ui.graphics.vector.ImageVector,
        rotulo: String,
        valor: String,
        subtitulo: String? = null,
        focoInicial: Boolean = false,
        aoAlternar: () -> Unit,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .focoDpad()
                .solicitarFocoSe(focoInicial)
                .clickable { aoAlternar() }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icone, contentDescription = null, tint = NightCores.Destaque,
                modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(rotulo, color = NightCores.Texto, fontSize = 16.sp)
                if (subtitulo != null) {
                    Text(
                        subtitulo,
                        color = NightCores.TextoSecundario,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
            Text(
                valor,
                color = NightCores.Destaque,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                softWrap = false,
            )
            Icon(Icones.AvancarUm, contentDescription = null,
                tint = NightCores.TextoSecundario,
                modifier = Modifier.size(18.dp))
        }
    }

    fun proxima(atual: String, opcoes: List<String>): String =
        opcoes[(opcoes.indexOf(atual) + 1).mod(opcoes.size)]

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp),
    ) {
        item {
            TituloTela("Configurações")
            TextoSecundario("Toque numa opção para trocar o valor.")
        }

        item { TituloSecao("Reprodução") }
        item {
            Cartao {
                LinhaEscolha(
                    Icones.Play, "Motor preferido", ajustes.motorPreferido,
                    subtitulo = "Automático abre no Media3 e cai para o mpv se falhar",
                    focoInicial = true,
                ) {
                    ajustes.motorPreferido = proxima(
                        ajustes.motorPreferido, listOf("Automático", "Media3", "mpv"),
                    )
                    salvar()
                }
                Divisor()
                LinhaEscolha(
                    Icones.Tv, "Qualidade máxima", ajustes.qualidadeMaxima,
                    subtitulo = "Teto da resolução do vídeo (Automática: até 1080p)",
                ) {
                    ajustes.qualidadeMaxima = proxima(
                        ajustes.qualidadeMaxima,
                        listOf("Automática", "1080p", "720p", "480p"),
                    )
                    salvar()
                }
                Divisor()
                LinhaEscolha(
                    Icones.Fonte, "Áudio padrão", ajustes.audioPadrao,
                    subtitulo = "Aba que abre primeiro no detalhe do filme ou série",
                ) {
                    ajustes.audioPadrao = proxima(
                        ajustes.audioPadrao, listOf("Dublado", "Legendado", "Outras"),
                    )
                    salvar()
                }
                Divisor()
                LinhaEscolha(
                    Icones.Proporcao, "Proporção do vídeo", ajustes.proporcao,
                ) {
                    ajustes.proporcao = proxima(
                        ajustes.proporcao, listOf("Automática", "Preencher", "Esticar"),
                    )
                    salvar()
                }
                Divisor()
                LinhaInterruptor(
                    Icones.Atualizar, "Trocar para reserva automaticamente",
                    ajustes.trocaAutomatica,
                    subtitulo = "Se uma fonte falhar, tenta as outras do mesmo áudio em ciclo",
                ) {
                    ajustes.trocaAutomatica = it
                    salvar()
                }
                Divisor()
                LinhaInterruptor(
                    Icones.Detalhes, "Mostrar fonte no player",
                    ajustes.mostrarIndicadorFonte,
                    subtitulo = "Faixa com fonte, áudio e motor durante a reprodução",
                ) {
                    ajustes.mostrarIndicadorFonte = it
                    salvar()
                }
                Divisor()
                LinhaInterruptor(
                    Icones.JanelaFlutuante, "Janela flutuante ao sair",
                    ajustes.janelaFlutuante && pipSuportado,
                    subtitulo = if (pipSuportado) {
                        "Continua tocando numa janelinha ao voltar para a tela inicial"
                    } else {
                        "Este aparelho não tem janela flutuante (exige Android 8+)"
                    },
                    habilitado = pipSuportado,
                ) {
                    ajustes.janelaFlutuante = it
                    salvar()
                }
            }
        }

        item { TituloSecao("Listas e catálogo") }
        item {
            Cartao {
                LinhaInterruptor(
                    Icones.Atualizar, "Atualizar listas ao abrir",
                    ajustes.atualizarAoAbrir,
                    subtitulo = "Reimporta as listas vencidas quando o app abre",
                ) {
                    ajustes.atualizarAoAbrir = it
                    salvar()
                }
                Divisor()
                LinhaEscolha(
                    Icones.Relogio, "Intervalo mínimo de atualização",
                    "${ajustes.intervaloAtualizacaoHoras} horas",
                    subtitulo = "Tempo mínimo entre atualizações automáticas",
                ) {
                    ajustes.intervaloAtualizacaoHoras = when (
                        ajustes.intervaloAtualizacaoHoras
                    ) {
                        6 -> 12
                        12 -> 24
                        else -> 6
                    }
                    salvar()
                }
                Divisor()
                LinhaEscolha(
                    Icones.Listas, "Ordenação", ajustes.ordenacao,
                    subtitulo = "Ordem dos canais, filmes e séries nas listas",
                ) {
                    ajustes.ordenacao = proxima(ajustes.ordenacao, listOf("Nome", "Categoria"))
                    salvar()
                }
                Divisor()
                LinhaInterruptor(
                    Icones.Lixeira, "Confirmar antes de remover lista",
                    ajustes.confirmarRemoverLista,
                ) {
                    ajustes.confirmarRemoverLista = it
                    salvar()
                }
                Divisor()
                LinhaInterruptor(
                    Icones.Relogio, "Retomar último canal ao abrir",
                    ajustes.retomarUltimo,
                ) {
                    ajustes.retomarUltimo = it
                    salvar()
                }
            }
        }

        item { TituloSecao("Aparência") }
        item {
            Cartao {
                LinhaInterruptor(
                    Icones.Guia, "Mostrar guia de programação",
                    ajustes.mostrarGuia,
                    subtitulo = "Mostra ou esconde a aba Guia (nasce desligado)",
                ) {
                    ajustes.mostrarGuia = it
                    salvar()
                }
                Divisor()
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Fontes de programação (EPG)",
                        color = NightCores.Texto,
                        fontSize = 16.sp,
                    )
                    TextoSecundario(
                        "Uma fonte XMLTV por linha. O padrão já traz as " +
                            "fontes das suas listas.",
                    )
                    var fontesTexto by remember(ajustes.fontesEpg) {
                        mutableStateOf(ajustes.fontesEpg)
                    }
                    OutlinedTextField(
                        value = fontesTexto,
                        onValueChange = { fontesTexto = it },
                        label = { Text("Fontes de EPG") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                            .esconderTecladoAoPerderFoco(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotaoPrimario("Salvar fontes", Modifier.weight(1f)) {
                            ajustes.fontesEpg = fontesTexto.trim()
                            salvar()
                            aviso = "Fontes de EPG salvas."
                            aoMudar()
                        }
                        BotaoSecundario("Padrão", Modifier.weight(1f)) {
                            fontesTexto =
                                br.night.proto.data.FONTES_EPG_PADRAO
                                    .joinToString("\n")
                        }
                    }
                }
            }
        }

        item { TituloSecao("Armazenamento") }
        item {
            Cartao {
                LinhaEscolha(
                    Icones.Filme, "Cache de capas e logos",
                    "${ajustes.cacheCapasMb} MB",
                    subtitulo = "Espaço máximo das capas guardadas no aparelho",
                ) {
                    ajustes.cacheCapasMb = when (ajustes.cacheCapasMb) {
                        16 -> 32
                        32 -> 64
                        64 -> 128
                        else -> 16
                    }
                    LogoLoader.tetoDiscoBytes =
                        ajustes.cacheCapasMb.toLong() * 1024 * 1024
                    salvar()
                }
                Divisor()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp)
                        .focoDpad()
                        .clickable { confirmarLimparCache = true }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(Icones.Lixeira, contentDescription = null,
                        tint = NightCores.Destaque, modifier = Modifier.size(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Limpar cache de capas", color = NightCores.Texto, fontSize = 16.sp)
                        Text(
                            "Apaga capas e logos guardados; eles baixam de novo ao usar",
                            color = NightCores.TextoSecundario, fontSize = 13.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
                Divisor()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp)
                        .focoDpad()
                        .clickable { confirmarLimparHistorico = true }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(Icones.Relogio, contentDescription = null,
                        tint = NightCores.Destaque, modifier = Modifier.size(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Limpar histórico", color = NightCores.Texto, fontSize = 16.sp)
                        Text(
                            "Apaga recentes e buscas; favoritos e listas continuam",
                            color = NightCores.TextoSecundario, fontSize = 13.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }
        }

        if (confirmarLimparCache) {
            item {
                Column(
                    Modifier.padding(top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextoSecundario("Limpar as capas e logos em cache?")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotaoPrimario("Limpar cache", Modifier.weight(1f), icone = Icones.Lixeira) {
                            LogoLoader.limparCache()
                            confirmarLimparCache = false
                            aviso = "Cache de capas limpo."
                            aoMudar()
                        }
                        BotaoSecundario("Cancelar", Modifier.weight(1f)) {
                            confirmarLimparCache = false
                        }
                    }
                }
            }
        }
        if (confirmarLimparHistorico) {
            item {
                Column(
                    Modifier.padding(top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextoSecundario(
                        "Limpar recentes e buscas? Favoritos e listas continuam.",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotaoPrimario("Limpar histórico", Modifier.weight(1f), icone = Icones.Lixeira) {
                            estado.recentes.clear()
                            estado.buscasRecentes.clear()
                            estado.salvar()
                            confirmarLimparHistorico = false
                            aviso = "Histórico limpo."
                            aoMudar()
                        }
                        BotaoSecundario("Cancelar", Modifier.weight(1f)) {
                            confirmarLimparHistorico = false
                        }
                    }
                }
            }
        }
        aviso?.let { texto ->
            item {
                TextoSecundario(texto, Modifier.padding(top = 12.dp))
            }
        }
        item {
            val contextoAjustes = LocalContext.current
            var ultimoErro by remember { mutableStateOf(RegistroErro.ler(contextoAjustes)) }
            Column(
                Modifier.padding(top = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextoSecundario(
                    "Night Air · versão 0.2.12-prototipo · Media3 principal, mpv de reserva",
                )
                if (ultimoErro != null) {
                    Text(
                        "Último erro registrado",
                        color = NightCores.Texto,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    TextoSecundario(ultimoErro.orEmpty())
                    BotaoSecundario("Limpar registro de erro") {
                        RegistroErro.limpar(contextoAjustes)
                        ultimoErro = null
                    }
                }
            }
        }
    }
}

@Composable
private fun Divisor() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(NightCores.Borda.copy(alpha = 0.5f)),
    )
}

/**
 * Abertura que falhou nao fecha o app: motivo legivel para print,
 * tentar de novo e modo seguro (sem importacao automatica, sem
 * retomar canal, dados antigos preservados).
 */
@Composable
private fun TelaRecuperacao(
    erro: String,
    aoTentarDeNovo: () -> Unit,
    aoModoSeguro: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(NightCores.Fundo)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TituloTela("Algo falhou ao abrir")
        TextoSecundario(
            "Suas listas, favoritos e recentes continuam guardados. " +
                "Tente de novo ou abra em modo seguro, sem importação " +
                "automática e sem retomar o último canal.",
        )
        Box(
            Modifier
                .fillMaxWidth()
                .background(NightCores.Painel)
                .padding(16.dp),
        ) {
            Text(erro, color = NightCores.Texto, fontSize = 15.sp)
        }
        BotaoPrimario(
            "Tentar de novo", Modifier.fillMaxWidth(), focoInicial = true,
        ) { aoTentarDeNovo() }
        BotaoSecundario("Abrir em modo seguro", Modifier.fillMaxWidth()) { aoModoSeguro() }
        TextoSecundario("Se continuar, mande um print desta tela.")
    }
}

private fun carregarReceitas(contexto: android.content.Context): Map<String, Receita> {
    val arquivos = runCatching { contexto.assets.list("receitas") }.getOrNull().orEmpty()
    val mapa = mutableMapOf<String, Receita>()
    for (arquivo in arquivos) {
        runCatching {
            val texto = contexto.assets.open("receitas/$arquivo")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            val receita = Receita.parse(texto)
            mapa[receita.esquema] = receita
        }
    }
    return mapa
}
