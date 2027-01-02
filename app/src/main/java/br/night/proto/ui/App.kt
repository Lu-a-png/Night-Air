package br.night.proto.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.night.proto.data.Canal
import br.night.proto.data.fraseErroAtualizacao
import br.night.proto.data.CarregadorEpg
import br.night.proto.data.GuiaEpg
import br.night.proto.data.CancelamentoLista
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
import br.night.proto.data.ArmazemResolvedores
import br.night.proto.data.Importador
import br.night.proto.data.DetectorFormato
import br.night.proto.data.FalhaDetectorException
import br.night.proto.data.FormatoLista
import br.night.proto.data.TiposLista
import br.night.proto.data.ResultadoDetector
import br.night.proto.data.resolverEnderecoResolvedores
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Escopo da atualização de lista fora da composição (v0.2.30):
 * sair da tela ou recriar a Activity não cancela a sincronização;
 * se o processo morrer, o checkpoint retoma ao reabrir. Sem
 * serviço em primeiro plano nem permissão nova — o projetor de
 * 1 GB não paga esse custo.
 */
private val escopoAtualizacaoLista =
    CoroutineScope(SupervisorJob() + Dispatchers.Main)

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
        // Receitas embutidas são o piso; as baixadas (Pages de
        // resolvedores) só substituem com versão maior. O mapa em
        // vigor é estado: sync/abertura/play sob demanda trocam
        // sem reiniciar o aplicativo.
        val receitasEmbutidas = remember(tentativa) {
            runCatching { carregarReceitas(contexto) }.getOrElse { emptyMap() }
        }
        val armazemResolvedores = remember {
            ArmazemResolvedores(
                java.io.File(contexto.filesDir, "resolvedores"),
            )
        }
        var receitas by remember(tentativa) {
            mutableStateOf(
                runCatching { armazemResolvedores.mesclar(receitasEmbutidas) }
                    .getOrElse { receitasEmbutidas },
            )
        }
        fun recarregarReceitas() {
            receitas = runCatching {
                armazemResolvedores.mesclar(receitasEmbutidas)
            }.getOrElse { receitasEmbutidas }
        }
        // Play sob demanda: esquema sem receita busca nos endereços
        // conhecidos, baixa, instala e devolve o mapa novo; falhar
        // devolve o mapa como estava (cai para a próxima fonte).
        suspend fun garantirReceita(esquema: String): Map<String, Receita> {
            val novo = withContext(Dispatchers.IO) {
                runCatching {
                    armazemResolvedores.garantirReceita(esquema, receitasEmbutidas)
                }.getOrElse { receitas }
            }
            receitas = novo
            return novo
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
        // Tela acesa (v0.2.30): aplicativo aberto segura em
        // qualquer aparelho pelo ajuste (a detecção de TV não
        // pegou a Aiwa); player, lista e programação sempre.
        SegurarTelaAcesa(
            "aplicativo", estado.ajustes.manterTelaAcesa,
        )
        SegurarTelaAcesa("player", pedido != null)
        SegurarTelaAcesa("lista", progressoLista.value.isNotEmpty())
        SegurarTelaAcesa("programacao", carregandoEpg)

        var fontesEpgEstado by remember {
            mutableStateOf<List<CarregadorEpg.EstadoFonteEpg>>(emptyList())
        }
        // Gatilho explicito de carga do EPG: a subpagina Guia dos
        // Ajustes pede o estado das fontes mesmo com a aba Guia
        // desligada (sem isso ela mostraria fonte sem estado).
        // forcar = ignora o cache de 6 h (tentar de novo/atualizar).
        var gatilhoEpg by remember { mutableIntStateOf(0) }
        var forcarProximoEpg by remember { mutableStateOf(false) }
        fun pedirEpg(forcar: Boolean) {
            if (forcar) forcarProximoEpg = true
            gatilhoEpg++
        }

        // EPG só baixa com a Guia ligada e canais importados; roda em
        // segundo plano junto das listas, sem travar a abertura, e o
        // cache em disco (6 h) evita baixar tudo a cada vez.
        LaunchedEffect(
            estado.ajustes.mostrarGuia,
            canais?.canais?.size,
            estado.ajustes.fontesEpg,
            gatilhoEpg,
        ) {
            // Automatico so com a Guia ligada e canais importados;
            // pedido explicito (Ajustes > Guia, tentar de novo)
            // carrega mesmo com a aba desligada/sem canais ainda.
            val pedidoExplicito = gatilhoEpg > 0
            if (!pedidoExplicito &&
                (!estado.ajustes.mostrarGuia || canais == null)
            ) {
                return@LaunchedEffect
            }
            val forcar = forcarProximoEpg
            forcarProximoEpg = false
            carregandoEpg = true
            val resultado = withContext(Dispatchers.IO) {
                runCatching {
                    CarregadorEpg.carregar(
                        (fontesEpgDoAjuste(estado.ajustes.fontesEpg) +
                            estado.listas.mapNotNull { it.epgUrl })
                            .distinct().take(8),
                        java.io.File(contexto.filesDir, "epg-cache"),
                        forcar = forcar,
                    )
                }.getOrNull()
            }
            carregandoEpg = false
            if (resultado != null) {
                guiaEpg = resultado.guia ?: guiaEpg
                avisoEpg = resultado.aviso
                if (resultado.fontes.isNotEmpty()) {
                    fontesEpgEstado = resultado.fontes
                }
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

        // Próximo episódio do pedido em tela: rótulo + fontes
        // (pré-resolução antes do fim, v0.2.28). Vale para abrir
        // episódio e para a virada automática — sem isso a cadeia
        // parava no segundo episódio. Só aplica se o pedido ainda
        // é o mesmo quando a leitura do catálogo volta.
        fun preencherProximo(
            serie: TituloVod,
            episodioAtual: Pair<Int, Int>,
            chaveAtual: String,
        ) {
            escopo.launch {
                val proximo = withContext(Dispatchers.IO) {
                    val eps = catalogo.episodios(serie)
                    val ordenados = eps
                        .map { it.temporada to it.episodio }
                        .distinct().sortedWith(
                            compareBy({ it.first }, { it.second }),
                        )
                    val indice = ordenados.indexOf(episodioAtual)
                    ordenados.getOrNull(indice + 1)?.let { ep ->
                        val fontesEp = eps.filter {
                            it.temporada == ep.first &&
                                it.episodio == ep.second
                        }.map { it.fonte }
                        Triple(
                            "Episódio ${ep.second} · Temporada ${ep.first}",
                            fontesEp,
                            itemDeVod(serie, ep).chave,
                        )
                    }
                }
                if (proximo != null && pedido?.item?.chave == chaveAtual) {
                    pedido = pedido?.copy(
                        proximoRotulo = proximo.first,
                        proximoFontes = br.night.proto.data.ordenarFontes(
                            proximo.second,
                            estado.fonteQueTocou[proximo.third],
                        ),
                    )
                }
            }
        }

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

        fun cancelarAtualizacaoLista(lista: ListaInfo) {
            if (!progressoLista.value.containsKey(lista.id)) return
            catalogo.pedirCancelamento(lista.id)
            progressoLista.value =
                progressoLista.value + (lista.id to "Cancelando…")
        }

        fun importarLista(
            lista: ListaInfo,
            retomandoAutomatico: Boolean = false,
        ) {
            if (progressoLista.value.containsKey(lista.id)) return
            catalogo.limparCancelamento(lista.id)
            erroLista.value = erroLista.value - lista.id
            progressoLista.value = progressoLista.value + (lista.id to
                if (retomandoAutomatico) {
                    "Retomando atualização…"
                } else {
                    "Importando…"
                })
            escopoAtualizacaoLista.launch {
                val resultado = withContext(Dispatchers.IO) {
                    runCatching {
                        // Detector de formato (passo 1 da
                        // compatibilidade): confere o conteúdo
                        // antes de importar. Formato reconhecido
                        // sem importação ainda avisa e para, sem
                        // apagar nada; Night1 segue igual.
                        val formatoDetectado =
                            DetectorFormato.detectar(lista.link)
                        if (formatoDetectado != lista.formato) {
                            val anterior = lista.formato
                            lista.formato = formatoDetectado
                            withContext(Dispatchers.Main) {
                                estado.salvar()
                                if (anterior !=
                                    FormatoLista.DESCONHECIDO
                                ) {
                                    progressoLista.value =
                                        progressoLista.value +
                                            (lista.id to
                                                "O formato mudou para " +
                                                FormatoLista.rotulo(
                                                    formatoDetectado,
                                                ) + "…")
                                }
                            }
                        }
                        FormatoLista.avisoNaoSuportado(
                            formatoDetectado,
                        )?.let { aviso ->
                            throw FalhaDetectorException(aviso)
                        }
                        if (formatoDetectado == FormatoLista.M3U ||
                            formatoDetectado == FormatoLista.XTREAM
                        ) {
                            val r = catalogo.importarExterna(lista) { texto ->
                                escopoAtualizacaoLista.launch {
                                    progressoLista.value =
                                        progressoLista.value +
                                            (lista.id to texto)
                                }
                            }
                            lista.epgUrl = r.epgUrl ?: lista.epgUrl
                            lista.contaInfo = r.contaFrase
                            val partes = mutableListOf<String>()
                            if (TiposLista.CANAIS in lista.tipos) {
                                partes += "${formatarNumero(r.canais)} canais"
                            }
                            if (TiposLista.FILMES in lista.tipos) {
                                partes += "${formatarNumero(r.filmes)} filmes"
                            }
                            if (TiposLista.SERIES in lista.tipos) {
                                partes += "${formatarNumero(r.series)} séries"
                            }
                            lista.contagem = partes.joinToString(" · ")
                            lista.tipo = when {
                                r.canais > 0 && (r.filmes > 0 || r.series > 0) ->
                                    "mista"
                                r.canais > 0 -> "canais"
                                else -> "vod"
                            }
                            lista.importadoEm = System.currentTimeMillis()
                            withContext(Dispatchers.Main) {
                                canais = withContext(Dispatchers.IO) {
                                    catalogo.carregarCanaisCache()
                                } ?: canais
                                estado.salvar()
                            }
                            return@runCatching
                        }
                        val indice = catalogo.lerIndice(lista.link)
                        // Tipos marcáveis: só etapa ligada E
                        // declarada baixa/importa (2027-01-02).
                        val etapas = TiposLista.etapas(
                            lista.tipos,
                            temCanais = indice.canaisDeclarados != null,
                            temFilmes = indice.filmesDeclarados != null,
                            temSeries = indice.seriesDeclaradas != null,
                        )
                        check(
                            indice.canaisDeclarados != null ||
                                indice.filmesDeclarados != null ||
                                indice.seriesDeclaradas != null,
                        ) { "lista sem canais nem filmes/séries" }
                        if (!etapas.alguma) {
                            throw FalhaDetectorException(
                                "Os tipos escolhidos (" +
                                    TiposLista.rotuloCombinacao(lista.tipos) +
                                    ") não estão nesta lista. Ligue outro " +
                                    "tipo nas opções da lista; nada foi apagado.",
                            )
                        }
                        val temCanais = etapas.canais
                        val temVod = etapas.temVod
                        val (checkpoint, retomando) =
                            catalogo.prepararAtualizacao(
                                lista.id, lista.link, indice,
                                tipos = lista.tipos,
                            ) { texto ->
                                escopoAtualizacaoLista.launch {
                                    progressoLista.value =
                                        progressoLista.value +
                                            (lista.id to texto)
                                }
                            }
                        if (retomando) {
                            withContext(Dispatchers.Main) {
                                progressoLista.value =
                                    progressoLista.value +
                                        (lista.id to
                                            "Retomando atualização…")
                            }
                        }
                        var contagens = mutableListOf<String>()
                        if (temCanais) {
                            val r = catalogo.importarCanais(
                                lista.link, lista.id, checkpoint,
                            )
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
                                listaId = lista.id,
                                checkpoint = checkpoint,
                                retomando = retomando,
                                importarFilmes = etapas.filmes,
                                importarSeries = etapas.series,
                            )
                            if (etapas.filmes) {
                                contagens += "${formatarNumero(r.filmes)} filmes"
                            }
                            if (etapas.series) {
                                contagens += "${formatarNumero(r.series)} séries"
                            }
                            lista.versao = r.versao
                        }
                        lista.tipo = when {
                            temCanais && temVod -> "mista"
                            temCanais -> "canais"
                            else -> "vod"
                        }
                        lista.contagem = contagens.joinToString(" · ")
                        lista.importadoEm = System.currentTimeMillis()
                        // Lista trocou: checkpoint cumprido, limpa
                        // antes dos resolvedores (falha deles não
                        // ressuscita a atualização).
                        catalogo.concluirAtualizacao(lista.id)
                        // Resolvedores desacoplados da lista: a linha
                        // `resolvedores:` dela sobrescreve o padrão
                        // dos Ajustes só para esta lista; sem linha,
                        // confere o padrão. Falhar aqui nunca derruba
                        // a importação que já deu certo.
                        runCatching {
                            val endereco = resolverEnderecoResolvedores(
                                declaradoNaLista = indice.resolvedores,
                                baseLista = Importador.normalizarBase(lista.link),
                                padraoConfigurado =
                                    estado.ajustes.enderecoResolvedores,
                            )
                            if (endereco != null) {
                                armazemResolvedores.atualizar(
                                    origem = if (indice.resolvedores != null) {
                                        lista.id
                                    } else {
                                        "padrao"
                                    },
                                    enderecoIndice = endereco,
                                )
                            }
                        }
                        withContext(Dispatchers.Main) { recarregarReceitas() }
                    }
                }
                try {
                resultado.onSuccess {
                    estado.salvar()
                    vodVersao++
                    refrescar()
                }.onFailure { falha ->
                    if (falha is kotlinx.coroutines.CancellationException) {
                        // Escopo morreu: checkpoint fica p/ retomar,
                        // sem erro genérico e sem travar o toque.
                    } else if (falha is CancelamentoLista) {
                        // Cancelar pela pessoa limpa o checkpoint;
                        // a lista vigente continua como estava.
                        withContext(Dispatchers.IO) {
                            catalogo.cancelarRetomada(lista.id)
                        }
                    } else {
                        RegistroErro.registrar(
                            contexto, "atualizar lista", falha,
                        )
                        erroLista.value = erroLista.value +
                            (lista.id to
                                if (falha is FalhaDetectorException) {
                                    falha.frase
                                } else {
                                    fraseErroAtualizacao(falha)
                                })
                    }
                    refrescar()
                }
                } finally {
                    // Guarda de clique sempre limpa, mesmo se o
                    // escopo morrer: erro anterior não trava o
                    // próximo toque (v0.2.31).
                    progressoLista.value =
                        progressoLista.value - lista.id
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
            // Resolvedores na abertura, desacoplado do sync das
            // listas: confere o endereço padrão e os já conhecidos
            // (listas que declararam o seu) em segundo plano, baixa
            // só o mudado e nunca trava a abertura se falhar.
            escopo.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val padrao = resolverEnderecoResolvedores(
                            declaradoNaLista = null,
                            baseLista = "",
                            padraoConfigurado =
                                estado.ajustes.enderecoResolvedores,
                        )
                        if (padrao != null) {
                            armazemResolvedores.atualizar("padrao", padrao)
                        }
                        for ((origem, endereco) in
                            armazemResolvedores.enderecosConhecidos()) {
                            if (origem != "padrao") {
                                armazemResolvedores.atualizar(origem, endereco)
                            }
                        }
                    }
                }
                recarregarReceitas()
            }
            // Atualização interrompida (saiu do aplicativo no
            // meio): retoma sozinha de onde parou, antes de
            // qualquer importação automática nova.
            val pendente = runCatching {
                withContext(Dispatchers.IO) {
                    catalogo.checkpointPendente()
                }
            }.getOrNull()
            if (pendente != null) {
                val listaPendente = estado.listas
                    .firstOrNull { it.id == pendente.listaId }
                if (listaPendente != null) {
                    importarLista(listaPendente, retomandoAutomatico = true)
                    return@LaunchedEffect
                }
                runCatching {
                    withContext(Dispatchers.IO) {
                        catalogo.cancelarRetomada(pendente.listaId)
                    }
                }
            }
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
                // Sensor na hora: UNSPECIFIED prendia na horizontal
                // ao sair da tela cheia com o celular em pé.
                act?.requestedOrientation =
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
                // Barras do sistema voltam ao normal fora do player.
                if (act != null) {
                    aplicarBarrasSistema(act, imersivo = false, mostrar = true)
                }
            }
            pedido = null
        }

        val pedidoAtual = pedido
        if (pedidoAtual != null) {
            // Sem BackHandler aqui: o voltar do player é um só,
            // registrado dentro do PlayerScreen em camadas
            // (teclado -> painel -> controles -> sair). Dois
            // handlers disputando faziam o voltar parecer morto
            // (v0.2.23, relato dele).
            androidx.compose.runtime.key(pedidoAtual.item.chave + pedidoAtual.titulo) {
                PlayerScreen(
                    pedido = pedidoAtual,
                    receitas = receitas,
                    aoBuscarReceita = { esquema -> garantirReceita(esquema) },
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
                    aoSalvarAjustes = { estado.salvar() },
                    aoProximoEpisodio = if (
                        pedidoAtual.item.tipo == "episodio" &&
                        detalheVod != null
                    ) {
                        {
                            val serie = detalheVod!!
                            val atual = pedidoAtual.item
                            escopo.launch {
                                val proximo = withContext(
                                    kotlinx.coroutines.Dispatchers.IO,
                                ) {
                                    val eps = catalogo.episodios(serie)
                                    val ordenados = eps
                                        .map { it.temporada to it.episodio }
                                        .distinct().sortedWith(
                                            compareBy({ it.first }, { it.second }),
                                        )
                                    val indice = ordenados.indexOf(
                                        (atual.temporada ?: 0) to
                                            (atual.episodio ?: 0),
                                    )
                                    val alvo = ordenados.getOrNull(indice + 1)
                                    alvo?.let { ep ->
                                        ep to eps.filter {
                                            it.temporada == ep.first &&
                                                it.episodio == ep.second
                                        }.map { it.fonte }
                                    }
                                }
                                if (proximo != null) {
                                    val (ep, fontesEp) = proximo
                                    val itemPlay = itemDeVod(serie, ep)
                                    val recentePlay = estado.recentes
                                        .firstOrNull { it.chave == itemPlay.chave }
                                    pedido = PedidoPlay(
                                        titulo = "${serie.titulo} · " +
                                            "T${ep.first} E${ep.second}",
                                        subtitulo = listOfNotNull(
                                            serie.ano?.toString(),
                                            serie.categoria,
                                        ).joinToString(" · "),
                                        fontes = br.night.proto.data
                                            .ordenarFontes(
                                                fontesEp,
                                                estado.fonteQueTocou[itemPlay.chave],
                                            ),
                                        indiceInicial = 0,
                                        aoVivo = false,
                                        item = itemPlay,
                                        posicaoInicialMs = posicaoRetomarMs(
                                            recentePlay?.posicaoMs ?: 0,
                                            recentePlay?.duracaoMs ?: 0,
                                        ),
                                        rotuloExtra = "Detalhes",
                                        astroLembrado =
                                            estado.fonteQueTocou[itemPlay.chave],
                                    )
                                    preencherProximo(serie, ep, itemPlay.chave)
                                }
                            }
                        }
                    } else {
                        null
                    },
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
                guia = guiaEpg,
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
                progressoEpisodios = estado.recentes
                    .filter {
                        it.tipo == "episodio" &&
                            it.titulo == vodDetalhe.titulo &&
                            it.ano == vodDetalhe.ano &&
                            it.temporada != null && it.episodio != null
                    }
                    .associate {
                        "${it.temporada}:${it.episodio}" to
                            (it.posicaoMs to it.duracaoMs)
                    },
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
                    if (episodio != null) {
                        preencherProximo(vodDetalhe, episodio, itemPlay.chave)
                    }
                },
                aoVoltar = { detalheVod = null },
            )
            return@MaterialTheme
        }

        if (buscaAberta) {
            BackHandler { buscaAberta = false }
            TelaBusca(
                tiposVisiveis = estado.listas
                    .fold(emptySet<String>()) { a, l -> a + l.tipos }
                    .ifEmpty { TiposLista.TODOS },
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
        // Tipo desligado em todas as listas some da seção,
        // sem apagar catálogo/favorito/histórico.
        val secoesVisiveis = TiposLista.secoesVisiveis(
            estado.listas.map { it.tipos },
        )
        if (secao !in secoesVisiveis) secao = secoesVisiveis.first()
        // bump lido para recompor após mutações do estado persistido
        @Suppress("UNUSED_EXPRESSION") bump

        @Composable
        fun ConteudoRaiz() {
            when (aba) {
                0 -> TelaInicio(
                    secoesVisiveis = secoesVisiveis,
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
                    aoAtualizarEpg = { pedirEpg(forcar = true) },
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
                    aoCancelar = { cancelarAtualizacaoLista(it) },
                    aoMudar = { refrescar() },
                    aoVerConteudo = { lista ->
                        aba = 0
                        secao = if (lista.tipo == "vod") 1 else 0
                    },
                )
                else -> TelaAjustes(
                    estado = estado,
                    armazemResolvedores = armazemResolvedores,
                    receitasEmbutidas = receitasEmbutidas,
                    aoReceitasMudaram = { recarregarReceitas() },
                    progressoLista = progressoLista.value,
                    erroLista = erroLista.value,
                    fontesEpgEstado = fontesEpgEstado,
                    avisoEpg = avisoEpg,
                    carregandoEpg = carregandoEpg,
                    aoImportarLista = { importarLista(it) },
                    aoCancelarLista = { cancelarAtualizacaoLista(it) },
                    aoVerConteudo = { lista ->
                        aba = 0
                        secao = if (lista.tipo == "vod") 1 else 0
                    },
                    aoPedirEpg = { forcar -> pedirEpg(forcar) },
                    aoMudar = { refrescar() },
                )
            }
        }

        // Voltar previsível nas abas: de qualquer aba volta para o
        // Início; no Início, o voltar do sistema sai do app.
        // Teclado aberto fecha primeiro; só depois volta pra aba.
        BackHandler(enabled = aba != 0 && !tecladoAberto) { aba = 0 }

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
                    horizontalArrangement = Arrangement.Center,
                ) {
                    // Abas agrupadas no centro com largura fixa:
                    // sem buraco onde a Guia desligada estaria
                    // nem abas espalhadas (v0.2.21).
                    abasVisiveis.forEach { indice ->
                        ItemNavegacao(
                            icone = ABAS[indice].first,
                            rotulo = ABAS[indice].second,
                            ativo = aba == indice,
                            modifier = Modifier.width(84.dp),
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
    modifier: Modifier = Modifier,
    aoClicar: () -> Unit,
) {
    Column(
        modifier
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
    secoesVisiveis: List<Int> = listOf(0, 1, 2),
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

    // Subtítulo só com o essencial (pedido dele): seção e
    // contagem. Fontes/reserva/data/nome da lista seguem em
    // Minhas listas e Ajustes, onde já aparecem.
    val subtitulo = when {
        secao == 0 && canais != null ->
            "TV ao vivo · ${formatarNumero(canais.canais.size)} canais"
        secao == 1 -> "Filmes · ${formatarNumero(totalVod)} títulos"
        secao == 2 -> "Séries · ${formatarNumero(totalVod)} títulos"
        else -> "Importe uma lista para começar"
    }
    // Deitado o subtítulo é curto (mockup Modelo C): a contagem da
    // seção cabe na coluna das categorias sem comer altura da grade.
    val subtituloCurto = when {
        secao == 0 && canais != null ->
            "TV ao vivo · ${formatarNumero(canais.canais.size)} canais"
        secao == 1 -> "Filmes · ${formatarNumero(totalVod)} títulos"
        secao == 2 -> "Séries · ${formatarNumero(totalVod)} títulos"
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
    fun SegmentadoSecoes(
        modifier: Modifier = Modifier,
        compacto: Boolean = false,
    ) {
        val rotulos = listOf("TV ao vivo", "Filmes", "Séries")
        val iconesSecao = listOf(Icones.Tv, Icones.Filme, Icones.Serie)
        Segmentado(
            opcoes = secoesVisiveis.map { rotulos[it] },
            selecionada = secoesVisiveis.indexOf(secao).coerceAtLeast(0),
            modifier = modifier,
            compacto = compacto,
            icones = secoesVisiveis.map { iconesSecao[it] },
            solicitarFocoEm = secoesVisiveis.indexOf(secao)
                .coerceAtLeast(0),
        ) { aoSecao(secoesVisiveis[it]) }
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
        // Modelo C (escolhido pelo usuário em 2026-12-24): menu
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
                    SegmentadoSecoes(Modifier.weight(1.4f), compacto = true)
                    BarraBusca(
                        Modifier.width(
                            if (configuracao.screenWidthDp >= 720) 170.dp else 140.dp,
                        ),
                    )
                }
                val continuarSecao = continuar.filter { item ->
                    when (secao) {
                        1 -> item.tipo == "filme"
                        2 -> item.tipo == "serie" ||
                            item.tipo == "episodio"
                        else -> false
                    }
                }
                if (continuarSecao.isNotEmpty()) {
                    FileiraContinuar(
                        itens = continuarSecao,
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
            // Continuar só na seção dele (série em Séries, filme
            // em Filmes; TV ao vivo não mostra) e compacto em pé
            // também: cartão alto comia a área de rolagem e o
            // Início parecia travado.
            val continuarSecao = continuar.filter { item ->
                when (secao) {
                    1 -> item.tipo == "filme"
                    2 -> item.tipo == "serie" || item.tipo == "episodio"
                    else -> false
                }
            }
            if (continuarSecao.isNotEmpty()) {
                FileiraContinuar(
                    itens = continuarSecao,
                    catalogo = catalogoContinuar,
                    aoAbrir = aoAbrirContinuar,
                    aoRemover = aoRemoverContinuar,
                    aoMarcarAssistido = aoMarcarAssistido,
                    compacto = true,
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
                            .width(288.dp)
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
                // Largura certa: 132dp quebrava "Assistido" e
                // "Temporada 1 · Episódio 4" (print do usuário).
                Column(Modifier.width(176.dp)) {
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
                        Text(
                            "Temporada ${item.temporada} · " +
                                "Episódio ${item.episodio}",
                            color = NightCores.TextoSecundario,
                            fontSize = 13.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    textoFaltam(item.posicaoMs, item.duracaoMs)?.let {
                        TextoSecundario(it)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Remover",
                            color = NightCores.TextoSecundario,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .focoDpad(FormaPilula)
                                .clickable { aoRemover(item.chave) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        Text(
                            "Assistido",
                            color = NightCores.TextoSecundario,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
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
    tiposVisiveis: Set<String> = TiposLista.TODOS,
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

    val mostrarCanais = (filtro == 0 || filtro == 1) &&
        TiposLista.CANAIS in tiposVisiveis
    val mostrarFilmes = (filtro == 0 || filtro == 2) &&
        TiposLista.FILMES in tiposVisiveis
    val mostrarSeries = (filtro == 0 || filtro == 3) &&
        TiposLista.SERIES in tiposVisiveis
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

    // Tela inteira rolável: deitado, o cabeçalho fixo espremia a
    // lista numa faixa menor que o cartão e cortava o item.
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      item {
        Column {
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
        }
      }
        if (itens.isEmpty()) {
            item {
            EstadoVazio(
                if (abaFav == 0) {
                    "Nenhum favorito ainda. Toque no coração de um canal, filme ou série."
                } else {
                    "Nada assistido ainda. O que você tocar aparece aqui."
                },
            )
            }
        }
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
                                clicavel = false, somenteCapa = true,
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
internal fun TelaListas(
    estado: Estado,
    progresso: Map<String, String>,
    erros: Map<String, String>,
    aoImportar: (ListaInfo) -> Unit,
    aoCancelar: (ListaInfo) -> Unit,
    aoMudar: () -> Unit,
    aoVerConteudo: (ListaInfo) -> Unit,
) {
    // Estilo aprovado por ele (2026-12-26): cartões compactos,
    // "+ Nova lista" flutuante e painéis de baixo para importar,
    // opções, renomear e confirmar remoção. A tela rola inteira
    // como uma coisa só — nada de rolagem aninhada cortando cartão.
    var novoNome by remember { mutableStateOf("") }
    var novoLink by remember { mutableStateOf("") }
    var avisoImportar by remember { mutableStateOf<String?>(null) }
    var deteccaoNova by remember {
        mutableStateOf<ResultadoDetector?>(null)
    }
    var tiposNova by remember { mutableStateOf(TiposLista.TODOS) }
    var conferindoNova by remember { mutableStateOf(false) }
    var tiposTocadosNova by remember { mutableStateOf(false) }
    var modoXtreamNova by remember { mutableStateOf(false) }
    var novoServidor by remember { mutableStateOf("") }
    var novoUsuario by remember { mutableStateOf("") }
    var novaSenha by remember { mutableStateOf("") }
    val escopoListas = rememberCoroutineScope()
    // Painel aberto: "nova", "opcoes:<id>", "renomear:<id>",
    // "remover:<id>" ou null.
    var painel by remember { mutableStateOf<String?>(null) }
    var nomeEditado by remember { mutableStateOf("") }
    var linkEditado by remember { mutableStateOf("") }
    val tecladoAbertoListas = lembrarTecladoAberto()
    val controladorTecladoListas = LocalSoftwareKeyboardController.current
    val gerenciadorFocoListas = LocalFocusManager.current
    val areaTransferencia = LocalClipboardManager.current
    EsconderTecladoAoSair()
    // Voltar em camadas: teclado -> painel -> tela.
    BackHandler(enabled = tecladoAbertoListas || painel != null) {
        when (acaoVoltar(tecladoAbertoListas, painel != null)) {
            AcaoVoltar.FECHAR_TECLADO -> {
                controladorTecladoListas?.hide()
                gerenciadorFocoListas.clearFocus(force = true)
            }
            AcaoVoltar.FECHAR_PAINEL -> {
                controladorTecladoListas?.hide()
                painel = null
            }
            AcaoVoltar.VOLTAR_TELA -> Unit
        }
    }

    fun listaDoPainel(): ListaInfo? =
        painel?.substringAfter(':', "")?.takeIf { it.isNotEmpty() }
            ?.let { id -> estado.listas.firstOrNull { it.id == id } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = 16.dp, bottom = 104.dp,
            ),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TituloTela("Listas")
                    TextoSecundario(
                        when {
                            estado.listas.isEmpty() ->
                                "Nenhuma lista ainda · toque em + Nova lista"
                            progresso.isNotEmpty() ->
                                "${estado.listas.size} " +
                                    (if (estado.listas.size == 1) "lista" else "listas") +
                                    " · atualizando…"
                            erros.isNotEmpty() ->
                                "${estado.listas.size} " +
                                    (if (estado.listas.size == 1) "lista" else "listas") +
                                    " · com erro ao atualizar"
                            else ->
                                "${estado.listas.size} " +
                                    (if (estado.listas.size == 1) "lista" else "listas") +
                                    " · tudo atualizado"
                        },
                    )
                }
            }
            items(estado.listas, key = { it.id }) { lista ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(NightCores.Painel, FormaCard)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(52.dp)
                            .background(NightCores.LogoFundo, FormaLogo),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            when (lista.tipo) {
                                "canais" -> Icones.Tv
                                "vod" -> Icones.Filme
                                else -> Icones.Listas
                            },
                            contentDescription = null,
                            tint = NightCores.Destaque,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            lista.nome,
                            color = NightCores.Texto,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // Formato + tipos + contagens.
                        TextoSecundario(
                            FormatoLista.rotulo(lista.formato) + " · " +
                                TiposLista.rotuloCombinacao(lista.tipos) +
                                " · " + lista.contagem.ifBlank {
                                    "Ainda não importada"
                                },
                        )
                        lista.contaInfo?.let { conta ->
                            Text(
                                conta,
                                color = NightCores.TextoSecundario,
                                fontSize = 13.sp,
                            )
                        }
                        lista.importadoEm?.let { quando ->
                            Text(
                                "● " + dataRelativaLista(quando),
                                color = NightCores.TextoSecundario,
                                fontSize = 13.sp,
                            )
                        }
                        progresso[lista.id]?.let {
                            Text(it, color = NightCores.Destaque, fontSize = 13.sp)
                            Text(
                                "Cancelar atualização",
                                color = NightCores.TextoSecundario,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .focoDpad(FormaPilula)
                                    .clickable { aoCancelar(lista) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                        erros[lista.id]?.let {
                            Text(
                                it, color = NightCores.TextoSecundario,
                                fontSize = 13.sp,
                            )
                        }
                    }
                    BotaoCircularLista(
                        Icones.Atualizar, "Atualizar ${lista.nome}",
                        habilitado = !progresso.containsKey(lista.id),
                        girando = progresso.containsKey(lista.id),
                    ) { aoImportar(lista) }
                    BotaoCircularLista(
                        Icones.Opcoes, "Opções de ${lista.nome}",
                    ) { painel = "opcoes:${lista.id}" }
                }
            }
        }
        BotaoPrimario(
            "Nova lista",
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 16.dp),
            icone = Icones.Adicionar,
            focoInicial = estado.listas.isEmpty() && painel == null,
        ) {
            avisoImportar = null
            painel = "nova"
        }

        // ---------- painéis de baixo ----------
        val listaPainel = listaDoPainel()
        when {
            painel == "nova" -> PainelInferiorLista(
                titulo = "Importar lista",
                aoFechar = { painel = null },
            ) {
                // Tipo no topo, igual ao Night TV: primeira
                // coisa visível, foco do controle começa aqui.
                SeletorTiposLista(tiposNova, focoInicial = true) {
                    tiposNova = it
                    tiposTocadosNova = true
                }
                Segmentado(
                    opcoes = listOf("Colar link", "Xtream"),
                    selecionada = if (modoXtreamNova) 1 else 0,
                    modifier = Modifier.fillMaxWidth(),
                ) { modoXtreamNova = it == 1 }
                OutlinedTextField(
                    value = novoNome,
                    onValueChange = { novoNome = it },
                    label = { Text("Nome da lista") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                        .esconderTecladoAoPerderFoco(),
                )
                if (modoXtreamNova) {
                    OutlinedTextField(
                        value = novoServidor,
                        onValueChange = { novoServidor = it },
                        label = { Text("Servidor") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                            .esconderTecladoAoPerderFoco(),
                    )
                    OutlinedTextField(
                        value = novoUsuario,
                        onValueChange = { novoUsuario = it },
                        label = { Text("Usuário") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                            .esconderTecladoAoPerderFoco(),
                    )
                    OutlinedTextField(
                        value = novaSenha,
                        onValueChange = { novaSenha = it },
                        label = { Text("Senha") },
                        singleLine = true,
                        visualTransformation =
                            androidx.compose.ui.text.input
                                .PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                            .esconderTecladoAoPerderFoco(),
                    )
                } else OutlinedTextField(
                    value = novoLink,
                    onValueChange = {
                        novoLink = it; avisoImportar = null
                        deteccaoNova = null
                    },
                    label = { Text("Colar link") },
                    singleLine = true,
                    trailingIcon = {
                        Box(
                            Modifier.size(48.dp)
                                .focoDpad(FormaPilula)
                                .clickable {
                                    areaTransferencia.getText()?.text
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let {
                                            novoLink = it.trim()
                                            avisoImportar = null
                                            deteccaoNova = null
                                        }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icones.Colar,
                                contentDescription = "Colar da área de transferência",
                                tint = NightCores.Destaque,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                        .esconderTecladoAoPerderFoco(),
                )
                avisoImportar?.let { TextoSecundario(it) }
                deteccaoNova?.let { deteccao ->
                    TextoSecundario(
                        "Formato: " + FormatoLista.rotulo(deteccao.formato),
                    )
                }
                BotaoPrimario(
                    when {
                        conferindoNova -> "Conferindo…"
                        !modoXtreamNova && deteccaoNova == null ->
                            "Conferir formato"
                        else -> "Importar"
                    },
                    Modifier.fillMaxWidth(),
                    icone = Icones.Importar, focoInicial = true,
                ) {
                    if (modoXtreamNova) {
                        if (novoServidor.isBlank() ||
                            novoUsuario.isBlank() || novaSenha.isBlank()
                        ) {
                            avisoImportar =
                                "Preencha servidor, usuário e senha."
                            return@BotaoPrimario
                        }
                    } else if (novoLink.isBlank()) {
                        avisoImportar = "Cole o link da lista antes de importar."
                        return@BotaoPrimario
                    }
                    if (!modoXtreamNova && deteccaoNova == null) {
                        if (conferindoNova) return@BotaoPrimario
                        conferindoNova = true
                        avisoImportar = null
                        val linkConferir = novoLink.trim()
                        escopoListas.launch {
                            val resultado = withContext(Dispatchers.IO) {
                                runCatching {
                                    DetectorFormato.detectarCompleto(
                                        linkConferir,
                                    )
                                }
                            }
                            conferindoNova = false
                            resultado.onSuccess { deteccao ->
                                deteccaoNova = deteccao
                                if (!tiposTocadosNova) {
                                    tiposNova = deteccao.tiposSugeridos
                                }
                            }.onFailure { falha ->
                                // Sem detecção: tipos todos e a
                                // importação tenta de novo nomeando.
                                deteccaoNova = ResultadoDetector(
                                    FormatoLista.DESCONHECIDO,
                                    TiposLista.TODOS,
                                )
                                if (!tiposTocadosNova) {
                                    tiposNova = TiposLista.TODOS
                                }
                                avisoImportar =
                                    (falha as? FalhaDetectorException)
                                        ?.frase
                                        ?: "Não consegui conferir o link."
                            }
                        }
                        return@BotaoPrimario
                    }
                    val lista = ListaInfo(
                        id = "lista-${System.currentTimeMillis()}",
                        nome = nomeDeLista(novoNome, "desconhecida"),
                        link = if (modoXtreamNova) {
                            br.night.proto.data.montarLinkXtream(
                                novoServidor, novoUsuario, novaSenha,
                            )
                        } else {
                            novoLink.trim()
                        },
                        tipo = "desconhecida",
                        formato = if (modoXtreamNova) {
                            FormatoLista.XTREAM
                        } else {
                            deteccaoNova?.formato
                                ?: FormatoLista.DESCONHECIDO
                        },
                        tipos = tiposNova,
                    )
                    estado.listas += lista
                    estado.salvar()
                    novoNome = ""
                    novoLink = ""
                    avisoImportar = null
                    deteccaoNova = null
                    tiposNova = TiposLista.TODOS
                    tiposTocadosNova = false
                    modoXtreamNova = false
                    novoServidor = ""; novoUsuario = ""; novaSenha = ""
                    painel = null
                    aoMudar()
                    aoImportar(lista)
                }
            }
            painel?.startsWith("opcoes:") == true && listaPainel != null ->
                PainelInferiorLista(
                    titulo = null,
                    aoFechar = { painel = null },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier
                                .size(52.dp)
                                .background(NightCores.LogoFundo, FormaLogo),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                when (listaPainel.tipo) {
                                    "canais" -> Icones.Tv
                                    "vod" -> Icones.Filme
                                    else -> Icones.Listas
                                },
                                contentDescription = null,
                                tint = NightCores.Destaque,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                listaPainel.nome,
                                color = NightCores.Texto,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            listaPainel.importadoEm?.let {
                                TextoSecundario(dataRelativaLista(it))
                            }
                        }
                    }
                    LinhaOpcaoLista(
                        Icones.Atualizar, "Atualizar agora",
                        focoInicial = true,
                        habilitado = !progresso.containsKey(listaPainel.id),
                    ) {
                        painel = null
                        aoImportar(listaPainel)
                    }
                    LinhaOpcaoLista(Icones.Olho, "Ver conteúdo") {
                        painel = null
                        aoVerConteudo(listaPainel)
                    }
                    LinhaOpcaoLista(Icones.Listas, "Tipos da lista") {
                        painel = "tipos:${listaPainel.id}"
                    }
                    LinhaOpcaoLista(Icones.Editar, "Renomear") {
                        nomeEditado = listaPainel.nome
                        linkEditado = listaPainel.link
                        painel = "renomear:${listaPainel.id}"
                    }
                    LinhaOpcaoLista(
                        Icones.Lixeira, "Remover lista", vermelho = true,
                    ) {
                        if (estado.ajustes.confirmarRemoverLista) {
                            painel = "remover:${listaPainel.id}"
                        } else {
                            estado.listas.remove(listaPainel)
                            estado.salvar()
                            painel = null
                            aoMudar()
                        }
                    }
                }
            painel?.startsWith("tipos:") == true && listaPainel != null ->
                PainelInferiorLista(
                    titulo = "Tipos da lista",
                    aoFechar = { painel = null },
                ) {
                    SeletorTiposLista(
                        listaPainel.tipos, focoInicial = true,
                    ) { novos ->
                        listaPainel.tipos = novos
                        estado.salvar()
                        aoMudar()
                    }
                    TextoSecundario(
                        "Vale na próxima atualização; desligar não " +
                            "apaga favorito nem histórico.",
                    )
                    BotaoPrimario(
                        "Atualizar agora", Modifier.fillMaxWidth(),
                        icone = Icones.Atualizar, focoInicial = true,
                        habilitado = !progresso.containsKey(listaPainel.id),
                    ) {
                        painel = null
                        aoImportar(listaPainel)
                    }
                }
            painel?.startsWith("renomear:") == true && listaPainel != null ->
                PainelInferiorLista(
                    titulo = "Renomear lista",
                    aoFechar = { painel = null },
                ) {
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
                            "Salvar", Modifier.weight(1f), focoInicial = true,
                        ) {
                            listaPainel.nome =
                                nomeDeLista(nomeEditado, listaPainel.tipo)
                            if (linkEditado.isNotBlank() &&
                                linkEditado.trim() != listaPainel.link
                            ) {
                                listaPainel.link = linkEditado.trim()
                                // Link novo: formato volta a ser
                                // detectado na próxima atualização.
                                listaPainel.formato =
                                    FormatoLista.DESCONHECIDO
                            }
                            estado.salvar()
                            painel = null
                            aoMudar()
                        }
                        BotaoSecundario("Cancelar", Modifier.weight(1f)) {
                            painel = null
                        }
                    }
                }
            painel?.startsWith("remover:") == true && listaPainel != null -> {
                // Diálogo de confirmação sobre a tela escurecida.
                Box(
                    Modifier.fillMaxSize()
                        .background(
                            androidx.compose.ui.graphics.Color.Black
                                .copy(alpha = 0.55f),
                        )
                        .clickable { painel = null },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .padding(horizontal = 20.dp)
                            .background(
                                NightCores.Painel,
                                androidx.compose.foundation.shape
                                    .RoundedCornerShape(24.dp),
                            )
                            .clickable(enabled = false) {}
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        TituloTela("Remover lista?", tamanho = 24)
                        Text(
                            "\"${listaPainel.nome}\" será apagada deste " +
                                "aparelho. Você pode importar de novo depois. " +
                                "Favoritos e recentes dela continuam guardados.",
                            color = NightCores.TextoSecundario,
                            fontSize = 15.sp,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            BotaoSecundario("Cancelar", Modifier.weight(1f)) {
                                painel = null
                            }
                            BotaoPrimario(
                                "Remover", Modifier.weight(1f),
                                focoInicial = true,
                            ) {
                                estado.listas.remove(listaPainel)
                                estado.salvar()
                                painel = null
                                aoMudar()
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Botão circular de ação do cartão de lista (atualizar/⋮). */
@Composable
private fun BotaoCircularLista(
    icone: androidx.compose.ui.graphics.vector.ImageVector,
    descricao: String,
    habilitado: Boolean = true,
    girando: Boolean = false,
    aoClicar: () -> Unit,
) {
    Box(
        Modifier
            .size(48.dp)
            .background(NightCores.PainelInterno, FormaPilula)
            .border(1.dp, NightCores.Borda, FormaPilula)
            .focoDpad(FormaPilula)
            .clickable(enabled = habilitado) { aoClicar() },
        contentAlignment = Alignment.Center,
    ) {
        if (girando) {
            CircularProgressIndicator(
                color = NightCores.Destaque,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(22.dp),
            )
        } else {
        Icon(
            icone, contentDescription = descricao,
            tint = if (habilitado) NightCores.Texto
            else NightCores.TextoSecundario,
            modifier = Modifier.size(22.dp),
        )
        }
    }
}

/** Painel de baixo das listas: fundo escurecido, alça e título. */
@Composable
private fun PainelInferiorLista(
    titulo: String?,
    aoFechar: () -> Unit,
    conteudo: @Composable () -> Unit,
) {
    Box(
        Modifier.fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f),
            )
            .clickable { aoFechar() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .background(
                    NightCores.Painel,
                    androidx.compose.foundation.shape.RoundedCornerShape(
                        topStart = 24.dp, topEnd = 24.dp,
                    ),
                )
                .clickable(enabled = false) {}
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 44.dp, height = 5.dp)
                    .background(NightCores.Borda, FormaPilula),
            )
            titulo?.let { TituloTela(it, tamanho = 24) }
            conteudo()
        }
    }
}

/**
 * Tipo da lista igual ao Night TV: preset no topo (Geral, Só
 * canais, Só filmes, Só séries, Personalizado) e as linhas
 * Canais/Filmes/Séries editáveis abaixo, em combinação.
 */
@Composable
private fun SeletorTiposLista(
    tipos: Set<String>,
    focoInicial: Boolean = false,
    aoMudar: (Set<String>) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TextoSecundario("O que esta lista contém?")
        val preset = when (tipos) {
            TiposLista.TODOS -> 0
            setOf(TiposLista.CANAIS) -> 1
            setOf(TiposLista.FILMES) -> 2
            setOf(TiposLista.SERIES) -> 3
            else -> 4
        }
        Segmentado(
            opcoes = listOf(
                "Geral", "Só canais", "Só filmes", "Só séries",
                "Personalizado",
            ),
            selecionada = preset,
            modifier = Modifier.fillMaxWidth(),
            compacto = true,
            solicitarFocoEm = if (focoInicial) preset else null,
        ) { indice ->
            when (indice) {
                0 -> aoMudar(TiposLista.TODOS)
                1 -> aoMudar(setOf(TiposLista.CANAIS))
                2 -> aoMudar(setOf(TiposLista.FILMES))
                3 -> aoMudar(setOf(TiposLista.SERIES))
                else -> Unit // Personalizado: linhas abaixo.
            }
        }
        TiposLista.ORDEM.forEach { tipo ->
            val ligado = tipo in tipos
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .focoDpad(FormaCard)
                    .clickable {
                        aoMudar(TiposLista.alternar(tipos, tipo, !ligado))
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    when (tipo) {
                        TiposLista.CANAIS -> Icones.Tv
                        TiposLista.FILMES -> Icones.Filme
                        else -> Icones.Serie
                    },
                    contentDescription = null,
                    tint = NightCores.Destaque,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    TiposLista.rotulo(tipo),
                    color = NightCores.Texto,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = ligado,
                    onCheckedChange = { ligar ->
                        aoMudar(TiposLista.alternar(tipos, tipo, ligar))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = NightCores.Fundo,
                        checkedTrackColor = NightCores.Destaque,
                    ),
                )
            }
        }
        TextoSecundario(
            "Selecionado: " + TiposLista.rotuloCombinacao(tipos),
        )
    }
}

/** Linha de opção do painel da lista. */
@Composable
private fun LinhaOpcaoLista(
    icone: androidx.compose.ui.graphics.vector.ImageVector,
    texto: String,
    vermelho: Boolean = false,
    focoInicial: Boolean = false,
    habilitado: Boolean = true,
    aoClicar: () -> Unit,
) {
    val cor = when {
        !habilitado -> NightCores.TextoSecundario
        vermelho -> androidx.compose.ui.graphics.Color(0xFFFF7A7A)
        else -> NightCores.Texto
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .focoDpad(FormaCard)
            .solicitarFocoSe(focoInicial, texto)
            .clickable(enabled = habilitado) { aoClicar() }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            icone, contentDescription = null,
            tint = if (vermelho) cor else NightCores.Destaque,
            modifier = Modifier.size(22.dp),
        )
        Text(texto, color = cor, fontSize = 16.sp)
    }
}

/** "Hoje às 12:18" / "Ontem às 12:18" / "24/12 às 12:18". */
private fun dataRelativaLista(quando: Long): String {
    val hora = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(quando))
    val cal = java.util.Calendar.getInstance()
    val hoje = cal.get(java.util.Calendar.DAY_OF_YEAR) to
        cal.get(java.util.Calendar.YEAR)
    cal.timeInMillis = quando
    val dia = cal.get(java.util.Calendar.DAY_OF_YEAR) to
        cal.get(java.util.Calendar.YEAR)
    val ontemCal = java.util.Calendar.getInstance()
    ontemCal.add(java.util.Calendar.DAY_OF_YEAR, -1)
    val ontem = ontemCal.get(java.util.Calendar.DAY_OF_YEAR) to
        ontemCal.get(java.util.Calendar.YEAR)
    return when (dia) {
        hoje -> "Hoje às $hora"
        ontem -> "Ontem às $hora"
        else -> SimpleDateFormat("dd/MM 'às' HH:mm", Locale("pt", "BR"))
            .format(Date(quando))
    }
}

@Composable
internal fun Divisor() {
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
