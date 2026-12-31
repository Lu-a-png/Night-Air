package br.night.proto.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as itensGrade
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.night.proto.R
import br.night.proto.data.CarregadorEpg
import br.night.proto.data.Estado
import br.night.proto.data.FONTES_EPG_PADRAO
import br.night.proto.data.AssetAtualizacao
import br.night.proto.data.AtualizacaoApp
import br.night.proto.data.Http
import br.night.proto.data.ListaInfo
import br.night.proto.data.LogoLoader
import br.night.proto.data.OPCOES_AUDIO
import br.night.proto.data.OPCOES_ESTILO_PLAYER
import br.night.proto.data.OPCOES_MOTOR
import br.night.proto.data.OPCOES_ORDENACAO
import br.night.proto.data.OPCOES_PROPORCAO
import br.night.proto.data.OPCOES_QUALIDADE
import br.night.proto.data.RegistroErro
import br.night.proto.data.ResultadoAtualizacao
import br.night.proto.data.avaliarAtualizacao
import br.night.proto.data.escolherAssetAtualizacao
import br.night.proto.data.filtrarAjustes
import br.night.proto.data.fontesEpgDoAjuste
import br.night.proto.data.formatarMb
import br.night.proto.data.formatarNumero
import br.night.proto.data.fracaoCache
import br.night.proto.data.indiceOpcao
import br.night.proto.data.linhasSegmentado
import br.night.proto.data.nomeAmigavelFonteEpg
import br.night.proto.data.opcoesComAtual
import br.night.proto.data.resumoArmazenamento
import br.night.proto.data.resumoGuia
import br.night.proto.data.resumoListas
import br.night.proto.data.resumoReproducao
import br.night.proto.data.ArmazemResolvedores
import br.night.proto.data.EstadoFonteResolvedor
import br.night.proto.data.Receita
import br.night.proto.data.resolverEnderecoResolvedores
import br.night.proto.data.resumoResolvedores
import br.night.proto.data.tempoRelativo
import br.night.proto.data.textoAtualizacao
import br.night.proto.data.urlFonteEpgValida
import br.night.proto.data.versaoCurta
import br.night.proto.player.MpvEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Ajustes no layout que o usuário mandou (2026-12-25): início com
 * busca e cartões de grupo com resumo real, e uma subpágina por
 * grupo (Reprodução, Listas, Guia (EPG), Armazenamento, Sobre).
 * Todo botão funciona e persiste; nenhum ajuste da tela antiga
 * sumiu. D-pad: foco visível ao abrir (nunca no campo de busca),
 * um OK ativa, voltar em camadas (teclado -> confirmação/formulário
 * -> subpágina -> início dos Ajustes -> aba).
 */
@Composable
internal fun TelaAjustes(
    estado: Estado,
    /** Guarda das receitas baixadas (tela Resolvedores). */
    armazemResolvedores: ArmazemResolvedores,
    receitasEmbutidas: Map<String, Receita>,
    /** Receita baixada/restaurada mudou: pai remescla o mapa. */
    aoReceitasMudaram: () -> Unit,
    progressoLista: Map<String, String>,
    erroLista: Map<String, String>,
    fontesEpgEstado: List<CarregadorEpg.EstadoFonteEpg>,
    avisoEpg: String?,
    carregandoEpg: Boolean,
    aoImportarLista: (ListaInfo) -> Unit,
    aoCancelarLista: (ListaInfo) -> Unit,
    aoVerConteudo: (ListaInfo) -> Unit,
    /** Pede carga do EPG ao pai; forcar ignora o cache de 6 h. */
    aoPedirEpg: (Boolean) -> Unit,
    aoMudar: () -> Unit,
) {
    val ajustes = estado.ajustes
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val configuracao = LocalConfiguration.current
    val paisagem = configuracao.screenWidthDp > configuracao.screenHeightDp

    // null = início; grupo = subpágina; "Licenças" é
    // sub-subpágina (voltar cai no grupo pai). Gestão de
    // listas fica só na aba Listas, sem duplicar aqui.
    var subpagina by remember { mutableStateOf<String?>(null) }
    var busca by remember { mutableStateOf("") }
    // Confirmação/formulário aberto (camada do voltar):
    // limparCapas | limparHistorico | restaurarEpg | adicionarFonte
    // | removerFonte:<endereço>
    var confirmacao by remember { mutableStateOf<String?>(null) }
    var aviso by remember { mutableStateOf<String?>(null) }
    // Foco ao voltar para o início: cartão do grupo de onde veio.
    var grupoFoco by remember { mutableStateOf("Reprodução") }
    var versaoFocoInicio by remember { mutableIntStateOf(0) }

    val tecladoAberto = lembrarTecladoAberto()
    val controladorTeclado = LocalSoftwareKeyboardController.current
    val gerenciadorFoco = LocalFocusManager.current
    EsconderTecladoAoSair()

    fun salvar() {
        estado.salvar()
        aoMudar()
    }

    fun abrirSubpagina(grupo: String) {
        controladorTeclado?.hide()
        confirmacao = null
        aviso = null
        // Veio da busca: limpa o termo para o voltar cair no
        // inicio com os grupos e o foco no cartao do grupo
        // (resultado que some da tela levaria o foco junto).
        if (subpagina == null) busca = ""
        if (grupo in listOf(
                "Reprodução", "Listas", "Guia (EPG)",
                "Armazenamento", "Resolvedores", "Sobre",
            )
        ) {
            grupoFoco = grupo
        }
        subpagina = grupo
    }

    fun voltarSubpagina() {
        controladorTeclado?.hide()
        confirmacao = null
        aviso = null
        subpagina = when (subpagina) {
            "Licenças" -> "Sobre"
            else -> null
        }
        if (subpagina == null) versaoFocoInicio++
    }

    // Voltar em camadas: teclado -> confirmação/formulário ->
    // subpágina -> limpar busca -> aba (pai). Esconder o teclado é
    // explícito: mover o foco sozinho não esconde no projetor.
    BackHandler(
        enabled = tecladoAberto || confirmacao != null ||
            subpagina != null || busca.isNotEmpty(),
    ) {
        when {
            tecladoAberto -> {
                controladorTeclado?.hide()
                gerenciadorFoco.clearFocus(force = true)
            }
            confirmacao != null -> confirmacao = null
            subpagina != null -> voltarSubpagina()
            busca.isNotEmpty() -> busca = ""
        }
    }

    // Versão real do pacote (a antiga era texto fixo e errado).
    val versaoReal = remember(contexto) {
        runCatching {
            @Suppress("DEPRECATION")
            contexto.packageManager
                .getPackageInfo(contexto.packageName, 0).versionName
        }.getOrNull() ?: "desconhecida"
    }
    val pipSuportado = remember(contexto) {
        android.os.Build.VERSION.SDK_INT >= 26 &&
            contexto.packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE,
            )
    }

    // Cache real de capas/logos (resumo do início + barra).
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var versaoCache by remember { mutableIntStateOf(0) }
    LaunchedEffect(versaoCache, subpagina) {
        cacheBytes = withContext(Dispatchers.IO) {
            runCatching {
                LogoLoader.iniciar(contexto)
                LogoLoader.tamanhoCacheDisco()
            }.getOrDefault(0L)
        }
    }
    val agoraMs = remember(subpagina) { System.currentTimeMillis() }
    // Resumo real do grupo Resolvedores (total x baixadas em
    // vigor), relido ao voltar para o início dos Ajustes.
    var totalFontesResolvedores by remember { mutableIntStateOf(0) }
    var baixadasResolvedores by remember { mutableIntStateOf(0) }
    LaunchedEffect(versaoFocoInicio, subpagina) {
        val fontes = withContext(Dispatchers.IO) {
            runCatching {
                armazemResolvedores.estadoFontes(receitasEmbutidas)
            }.getOrDefault(emptyList())
        }
        totalFontesResolvedores = fontes.size
        baixadasResolvedores = fontes.count { it.baixada }
    }
    val fontesEpg = fontesEpgDoAjuste(ajustes.fontesEpg)

    // Abrir a subpágina Guia sem estado das fontes: pede a carga
    // (cache de 6 h vale; só "tentar de novo" força baixar).
    LaunchedEffect(subpagina) {
        if (subpagina == "Guia (EPG)" && fontesEpgEstado.isEmpty() &&
            !carregandoEpg
        ) {
            aoPedirEpg(false)
        }
    }

    @Composable
    fun CabecalhoSubpagina(titulo: String) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .focoDpad(FormaPilula)
                    .clickable { voltarSubpagina() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icones.VoltarSeta, contentDescription = "Voltar",
                    tint = NightCores.Texto, modifier = Modifier.size(26.dp),
                )
            }
            TituloTela(titulo)
        }
    }

    @Composable
    fun Rotulo(texto: String) {
        Text(
            texto,
            color = NightCores.TextoSecundario,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }

    @Composable
    fun Ajuda(texto: String) {
        Text(
            texto,
            color = NightCores.TextoSecundario,
            fontSize = 13.sp,
            lineHeight = 17.sp,
        )
    }

    /** Interruptor em cartão próprio, como na imagem. */
    @Composable
    fun CartaoInterruptor(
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
                .heightIn(min = 64.dp)
                .background(NightCores.Painel, FormaCard)
                .focoDpad()
                .solicitarFocoSe(focoInicial && habilitado)
                .clickable(enabled = habilitado) { aoMudarValor(!ligado) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    rotulo,
                    color = if (habilitado) {
                        NightCores.Texto
                    } else {
                        NightCores.TextoSecundario
                    },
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

    /** Segmentado de valores gravados com rótulo curto da imagem. */
    @Composable
    fun SegmentadoValores(
        opcoes: List<Pair<String, String>>,
        valorAtual: String,
        focoInicial: Boolean = false,
        aoEscolher: (String) -> Unit,
    ) {
        val selecionada = indiceOpcao(valorAtual, opcoes)
        // 4+ opções em grade (2x2 nos estilos do player): numa
        // linha só os rótulos truncavam com reticências.
        val linhas = linhasSegmentado(opcoes.size)
        if (linhas.size == 1) {
            Segmentado(
                opcoes = opcoes.map { it.second },
                selecionada = selecionada,
                modifier = Modifier.fillMaxWidth(),
                solicitarFocoEm = if (focoInicial) selecionada else null,
            ) { indice -> aoEscolher(opcoes[indice].first) }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                var inicio = 0
                linhas.forEach { quantas ->
                    val fatia = opcoes.subList(inicio, inicio + quantas)
                    val baseFatia = inicio
                    Segmentado(
                        opcoes = fatia.map { it.second },
                        selecionada = selecionada - baseFatia,
                        modifier = Modifier.fillMaxWidth(),
                        solicitarFocoEm = if (
                            focoInicial &&
                            selecionada in baseFatia until baseFatia + quantas
                        ) {
                            selecionada - baseFatia
                        } else {
                            null
                        },
                    ) { indice ->
                        aoEscolher(opcoes[baseFatia + indice].first)
                    }
                    inicio += quantas
                }
            }
        }
    }

    @Composable
    fun ConfirmacaoInline(
        pergunta: String,
        rotuloConfirmar: String,
        aoConfirmar: () -> Unit,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(NightCores.PainelInterno, FormaCard)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(pergunta, color = NightCores.Texto, fontSize = 15.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotaoPrimario(
                    rotuloConfirmar, Modifier.weight(1f),
                    focoInicial = true,
                ) { aoConfirmar() }
                BotaoSecundario("Cancelar", Modifier.weight(1f)) {
                    confirmacao = null
                }
            }
        }
    }

    // ---------- conteúdo por subpágina ----------
    @Composable
    fun CartaoGrupo(
        grupo: Triple<String, ImageVector, String>,
        grupoFoco: String,
        versaoFoco: Int,
        aoClicar: () -> Unit,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .background(NightCores.Painel, FormaCard)
                .focoDpad()
                .solicitarFocoSe(grupo.first == grupoFoco, versaoFoco)
                .clickable { aoClicar() }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(46.dp)
                    .background(NightCores.LogoFundo, FormaLogo),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    grupo.second, contentDescription = null,
                    tint = NightCores.Destaque,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    grupo.first,
                    color = NightCores.Texto,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    grupo.third,
                    color = NightCores.TextoSecundario,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                )
            }
            Icon(
                Icones.AvancarUm, contentDescription = null,
                tint = NightCores.TextoSecundario,
                modifier = Modifier.size(20.dp),
            )
        }
    }


    @Composable
    fun ConteudoInicio() {
        val grupos: List<Triple<String, ImageVector, String>> = listOf(
            Triple(
                "Reprodução", Icones.Play,
                resumoReproducao(ajustes.motorPreferido, ajustes.qualidadeMaxima),
            ),
            Triple(
                "Listas", Icones.Atualizar,
                resumoListas(
                    ajustes.atualizarAoAbrir,
                    ajustes.intervaloAtualizacaoHoras,
                    estado.listas.size,
                ),
            ),
            Triple(
                "Guia (EPG)", Icones.Guia,
                resumoGuia(ajustes.mostrarGuia, fontesEpg.size),
            ),
            Triple(
                "Armazenamento", Icones.Armazenamento,
                resumoArmazenamento(cacheBytes),
            ),
            Triple(
                "Resolvedores", Icones.Fonte,
                resumoResolvedores(
                    totalFontesResolvedores, baixadasResolvedores,
                ),
            ),
            Triple("Sobre", Icones.Detalhes, versaoCurta(versaoReal)),
        )
        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TituloTela("Ajustes")
            OutlinedTextField(
                value = busca,
                onValueChange = { busca = it },
                placeholder = { Text("Buscar ajuste") },
                leadingIcon = {
                    Icon(
                        Icones.Busca, contentDescription = null,
                        tint = NightCores.TextoSecundario,
                        modifier = Modifier.size(22.dp),
                    )
                },
                trailingIcon = if (busca.isNotEmpty()) {
                    {
                        Box(
                            Modifier.size(48.dp).focoDpad(FormaPilula)
                                .clickable { busca = "" },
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
                } else {
                    null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        controladorTeclado?.hide()
                        gerenciadorFoco.moveFocus(FocusDirection.Down)
                    },
                ),
                // Sem foco inicial: abrir Ajustes nunca abre o
                // teclado sozinho (projetor); só selecionar o campo.
                modifier = Modifier.fillMaxWidth()
                    .esconderTecladoAoPerderFoco(),
            )
            val resultados = filtrarAjustes(busca)
            when {
                busca.isNotBlank() && resultados.isEmpty() -> {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Nenhum ajuste encontrado para \"${busca.trim()}\".",
                            color = NightCores.Texto, fontSize = 16.sp,
                        )
                        Ajuda(
                            "Tente outra palavra, como motor, guia, " +
                                "cache ou listas.",
                        )
                    }
                }
                busca.isNotBlank() -> {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 96.dp),
                    ) {
                        items(resultados, key = { it.grupo + "|" + it.nome }) { item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 64.dp)
                                    .background(NightCores.Painel, FormaCard)
                                    .focoDpad()
                                    .clickable { abrirSubpagina(item.grupo) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.nome,
                                        color = NightCores.Texto,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        item.grupo,
                                        color = NightCores.TextoSecundario,
                                        fontSize = 13.sp,
                                    )
                                }
                                Icon(
                                    Icones.AvancarUm, contentDescription = null,
                                    tint = NightCores.TextoSecundario,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
                configuracao.screenWidthDp >= 720 -> {
                    // Deitado/largo: cartões em duas colunas,
                    // aproveitando a largura sem apertar.
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 96.dp),
                    ) {
                        itensGrade(grupos, key = { it.first }) { grupo ->
                            CartaoGrupo(grupo, grupoFoco, versaoFocoInicio) {
                                abrirSubpagina(grupo.first)
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 96.dp),
                    ) {
                        items(grupos, key = { it.first }) { grupo ->
                            CartaoGrupo(grupo, grupoFoco, versaoFocoInicio) {
                                abrirSubpagina(grupo.first)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun ConteudoReproducao() {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item { CabecalhoSubpagina("Reprodução") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rotulo("Motor")
                    SegmentadoValores(
                        OPCOES_MOTOR, ajustes.motorPreferido,
                        focoInicial = true,
                    ) {
                        ajustes.motorPreferido = it
                        salvar()
                    }
                    Ajuda(
                        "Auto abre no Media3 e cai para o mpv se falhar" +
                            if (!MpvEngine.disponivel) {
                                " (mpv exige Android 8+; neste aparelho " +
                                    "só o Media3 toca)."
                            } else {
                                "."
                            },
                    )
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rotulo("Estilo do player")
                    SegmentadoValores(OPCOES_ESTILO_PLAYER, ajustes.estiloPlayer) {
                        ajustes.estiloPlayer = it
                        salvar()
                    }
                    Ajuda(
                        "A Imersivo: controles translúcidos que somem. " +
                            "B Lateral: ferramentas em coluna à direita. " +
                            "C Gestos: deslizar muda brilho/volume, " +
                            "toque duplo avança/volta. " +
                            "D Dividido: painel de fontes/áudio/info " +
                            "à direita sem cobrir o vídeo.",
                    )
                }
            }
            item {
                CartaoInterruptor(
                    "Gestos no player",
                    ajustes.gestosPlayer,
                    subtitulo = "Estilo C: esquerda brilho, direita " +
                        "volume, toque duplo avança/volta",
                ) {
                    ajustes.gestosPlayer = it
                    salvar()
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rotulo("Qualidade máxima")
                    SegmentadoValores(OPCOES_QUALIDADE, ajustes.qualidadeMaxima) {
                        ajustes.qualidadeMaxima = it
                        salvar()
                    }
                    Ajuda("Teto da resolução do vídeo. Auto: até 1080p.")
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rotulo("Áudio padrão")
                    SegmentadoValores(OPCOES_AUDIO, ajustes.audioPadrao) {
                        ajustes.audioPadrao = it
                        salvar()
                    }
                    Ajuda("Aba que abre primeiro no detalhe do filme ou série.")
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rotulo("Proporção")
                    SegmentadoValores(OPCOES_PROPORCAO, ajustes.proporcao) {
                        ajustes.proporcao = it
                        salvar()
                    }
                    Ajuda(
                        "Auto mantém a proporção original do vídeo; " +
                            "Zoom preenche a tela cortando as bordas; " +
                            "Esticar força até as bordas.",
                    )
                }
            }
            item {
                CartaoInterruptor(
                    "Próximo episódio automático",
                    ajustes.proximoAutomatico,
                    subtitulo = "Pré-resolve a fonte antes de acabar " +
                        "e segue sozinho; voltar cancela",
                ) {
                    ajustes.proximoAutomatico = it
                    salvar()
                }
            }
            item {
                CartaoInterruptor(
                    "Manter tela acesa",
                    ajustes.manterTelaAcesa,
                    subtitulo = "Com o aplicativo aberto, a proteção " +
                        "de tela não entra",
                ) {
                    ajustes.manterTelaAcesa = it
                    salvar()
                }
            }
            item {
                CartaoInterruptor(
                    "Preencher tela no vertical",
                    ajustes.preencherVertical,
                    subtitulo = "Vídeo 9:16 preenche a tela cortando " +
                        "as bordas; desligado mantém o vídeo inteiro",
                ) {
                    ajustes.preencherVertical = it
                    salvar()
                }
            }
            item {
                CartaoInterruptor(
                    "Reserva automática",
                    ajustes.trocaAutomatica,
                    subtitulo = "Se uma fonte falhar, tenta as outras " +
                        "do mesmo áudio em ciclo",
                ) {
                    ajustes.trocaAutomatica = it
                    salvar()
                }
            }
            item {
                CartaoInterruptor(
                    "Mostrar fonte no player",
                    ajustes.mostrarIndicadorFonte,
                    subtitulo = "Faixa com fonte, áudio e motor " +
                        "durante a reprodução",
                ) {
                    ajustes.mostrarIndicadorFonte = it
                    salvar()
                }
            }
            item {
                CartaoInterruptor(
                    "Janela flutuante (PiP)",
                    ajustes.janelaFlutuante && pipSuportado,
                    subtitulo = if (pipSuportado) {
                        "Continua tocando numa janelinha ao voltar " +
                            "para a tela inicial"
                    } else {
                        "Este aparelho não tem janela flutuante " +
                            "(exige Android 8+)"
                    },
                    habilitado = pipSuportado,
                ) {
                    ajustes.janelaFlutuante = it
                    salvar()
                }
            }
        }
    }

    @Composable
    fun ConteudoListas() {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item { CabecalhoSubpagina("Listas") }
            if (estado.listas.isEmpty()) {
                item {
                    Ajuda(
                        "Nenhuma lista cadastrada. Use Gerenciar " +
                            "listas para adicionar uma.",
                    )
                }
            }
            items(estado.listas, key = { it.id }) { lista ->
                val atualizando = progressoLista.containsKey(lista.id)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(NightCores.Painel, FormaCard)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        lista.nome,
                        color = NightCores.Texto,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val relativo = tempoRelativo(lista.importadoEm, agoraMs)
                    Text(
                        listOfNotNull(
                            lista.contagem.takeIf { it.isNotBlank() },
                            relativo?.let { "atualizada $it" }
                                ?: "ainda não atualizada",
                        ).joinToString(" · "),
                        color = NightCores.TextoSecundario,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                    )
                    progressoLista[lista.id]?.let { texto ->
                        Text(texto, color = NightCores.Destaque, fontSize = 13.sp)
                    }
                    erroLista[lista.id]?.let { texto ->
                        Text(texto, color = CorErro, fontSize = 13.sp)
                    }
                    if (atualizando) {
                        Text(
                            "Cancelar atualização",
                            color = NightCores.TextoSecundario,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .focoDpad(FormaPilula)
                                .clickable { aoCancelarLista(lista) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                    Text(
                        if (atualizando) "Atualizando…" else "Atualizar agora",
                        color = if (atualizando) {
                            NightCores.TextoSecundario
                        } else {
                            NightCores.Destaque
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .focoDpad(FormaPilula)
                            .solicitarFocoSe(
                                estado.listas.firstOrNull()?.id == lista.id,
                            )
                            .clickable(enabled = !atualizando) {
                                aoImportarLista(lista)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            item {
                CartaoInterruptor(
                    "Atualizar ao abrir",
                    ajustes.atualizarAoAbrir,
                    subtitulo = "Reimporta as listas vencidas quando " +
                        "o app abre",
                    focoInicial = estado.listas.isEmpty(),
                ) {
                    ajustes.atualizarAoAbrir = it
                    salvar()
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rotulo("Intervalo mínimo")
                    val opcoes = opcoesComAtual(
                        listOf(6, 12, 24), ajustes.intervaloAtualizacaoHoras,
                    )
                    Segmentado(
                        opcoes = opcoes.map { "$it h" },
                        selecionada = opcoes
                            .indexOf(ajustes.intervaloAtualizacaoHoras)
                            .coerceAtLeast(0),
                        modifier = Modifier.fillMaxWidth(),
                    ) { indice ->
                        ajustes.intervaloAtualizacaoHoras = opcoes[indice]
                        salvar()
                    }
                    Ajuda("Tempo mínimo entre atualizações automáticas.")
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rotulo("Ordenação")
                    SegmentadoValores(OPCOES_ORDENACAO, ajustes.ordenacao) {
                        ajustes.ordenacao = it
                        salvar()
                    }
                    Ajuda("Ordem dos canais, filmes e séries nas listas.")
                }
            }
            item {
                CartaoInterruptor(
                    "Confirmar ao remover lista",
                    ajustes.confirmarRemoverLista,
                ) {
                    ajustes.confirmarRemoverLista = it
                    salvar()
                }
            }
            item {
                CartaoInterruptor(
                    "Retomar último canal",
                    ajustes.retomarUltimo,
                    subtitulo = "Ao abrir, volta para o canal que " +
                        "estava tocando",
                ) {
                    ajustes.retomarUltimo = it
                    salvar()
                }
            }
        }
    }

    @Composable
    fun ConteudoGuia() {
        var novaFonte by remember { mutableStateOf("") }
        var erroNovaFonte by remember { mutableStateOf<String?>(null) }
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item { CabecalhoSubpagina("Guia (EPG)") }
            item {
                CartaoInterruptor(
                    "Mostrar aba Guia",
                    ajustes.mostrarGuia,
                    subtitulo = "Aba com a programação dos canais " +
                        "(nasce desligada)",
                    focoInicial = true,
                ) {
                    ajustes.mostrarGuia = it
                    salvar()
                }
            }
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.weight(1f)) { Rotulo("Fontes") }
                    if (carregandoEpg) {
                        Text(
                            "Verificando fontes…",
                            color = NightCores.Destaque, fontSize = 13.sp,
                        )
                    }
                }
            }
            if (fontesEpg.isEmpty()) {
                item {
                    Ajuda(
                        "Nenhuma fonte de programação cadastrada. " +
                            "Adicione uma fonte ou restaure o padrão.",
                    )
                }
            }
            items(fontesEpg, key = { it }) { fonte ->
                val estadoFonte = fontesEpgEstado
                    .firstOrNull { it.fonte == fonte }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(NightCores.Painel, FormaCard)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            estadoFonte?.nome ?: nomeAmigavelFonteEpg(fonte),
                            color = NightCores.Texto,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier
                                .size(44.dp)
                                .focoDpad(FormaPilula)
                                .clickable {
                                    confirmacao = "removerFonte:$fonte"
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icones.Lixeira,
                                contentDescription = "Remover fonte",
                                tint = NightCores.TextoSecundario,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    when {
                        estadoFonte == null -> {
                            Text(
                                if (carregandoEpg) {
                                    "Verificando…"
                                } else {
                                    "Ainda não verificada"
                                },
                                color = NightCores.TextoSecundario,
                                fontSize = 14.sp,
                            )
                            if (!carregandoEpg) {
                                Text(
                                    "Verificar agora",
                                    color = NightCores.Destaque,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .focoDpad(FormaPilula)
                                        .clickable { aoPedirEpg(false) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                )
                            }
                        }
                        estadoFonte.ok -> {
                            val relativo = tempoRelativo(
                                estadoFonte.quandoMs, agoraMs,
                            )
                            Text(
                                listOfNotNull(
                                    "${formatarNumero(estadoFonte.canais)} canais",
                                    "${formatarNumero(estadoFonte.programas)} programas",
                                    relativo,
                                ).joinToString(" · "),
                                color = NightCores.TextoSecundario,
                                fontSize = 14.sp,
                                lineHeight = 18.sp,
                            )
                            Text(
                                "Ativa",
                                color = NightCores.Destaque,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        else -> {
                            Text(
                                estadoFonte.erro ?: "Sem resposta",
                                color = NightCores.TextoSecundario,
                                fontSize = 14.sp,
                            )
                            Text(
                                if (carregandoEpg) {
                                    "Tentando de novo…"
                                } else {
                                    "Falhou · tentar de novo"
                                },
                                color = if (carregandoEpg) {
                                    NightCores.TextoSecundario
                                } else {
                                    CorErro
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .focoDpad(FormaPilula)
                                    .clickable(enabled = !carregandoEpg) {
                                        // Re-baixa ignorando o cache:
                                        // a fonte que falhou tenta de
                                        // verdade, não lê o cache velho.
                                        aoPedirEpg(true)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }
                    if (confirmacao == "removerFonte:$fonte") {
                        ConfirmacaoInline(
                            pergunta = "Remover esta fonte de " +
                                "programação?",
                            rotuloConfirmar = "Remover fonte",
                        ) {
                            ajustes.fontesEpg = (fontesEpg - fonte)
                                .joinToString("\n")
                            confirmacao = null
                            salvar()
                            aviso = "Fonte removida."
                            aoPedirEpg(false)
                        }
                    }
                }
            }
            if (confirmacao == "adicionarFonte") {
                item {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(NightCores.Painel, FormaCard)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Rotulo("Nova fonte de EPG (XMLTV)")
                        OutlinedTextField(
                            value = novaFonte,
                            onValueChange = {
                                novaFonte = it
                                erroNovaFonte = null
                            },
                            label = { Text("Endereço da fonte") },
                            placeholder = { Text("https://…/guia.xml") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth()
                                .solicitarFocoSe(true)
                                .esconderTecladoAoPerderFoco(),
                        )
                        erroNovaFonte?.let { texto ->
                            Text(texto, color = CorErro, fontSize = 13.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BotaoPrimario("Salvar fonte", Modifier.weight(1f)) {
                                val limpa = novaFonte.trim()
                                when {
                                    !urlFonteEpgValida(limpa) -> erroNovaFonte =
                                        "Endereço inválido. Cole o link " +
                                            "completo da fonte (começa " +
                                            "com https://)."
                                    limpa in fontesEpg -> erroNovaFonte =
                                        "Esta fonte já está na lista."
                                    fontesEpg.size >= 8 -> erroNovaFonte =
                                        "Limite de 8 fontes atingido. " +
                                            "Remova uma antes de adicionar."
                                    else -> {
                                        ajustes.fontesEpg =
                                            (fontesEpg + limpa)
                                                .joinToString("\n")
                                        novaFonte = ""
                                        erroNovaFonte = null
                                        confirmacao = null
                                        controladorTeclado?.hide()
                                        salvar()
                                        aviso = "Fonte adicionada."
                                        aoPedirEpg(false)
                                    }
                                }
                            }
                            BotaoSecundario("Cancelar", Modifier.weight(1f)) {
                                confirmacao = null
                                erroNovaFonte = null
                                controladorTeclado?.hide()
                            }
                        }
                    }
                }
            } else {
                item {
                    BotaoPrimario(
                        "Adicionar fonte", Modifier.fillMaxWidth(),
                        icone = Icones.Adicionar,
                    ) { confirmacao = "adicionarFonte" }
                }
            }
            item {
                if (confirmacao == "restaurarEpg") {
                    ConfirmacaoInline(
                        pergunta = "Restaurar as fontes padrão? As " +
                            "fontes que você adicionou saem da lista.",
                        rotuloConfirmar = "Restaurar padrão",
                    ) {
                        ajustes.fontesEpg =
                            FONTES_EPG_PADRAO.joinToString("\n")
                        confirmacao = null
                        salvar()
                        aviso = "Fontes padrão restauradas."
                        aoPedirEpg(false)
                    }
                } else {
                    BotaoSecundario(
                        "Restaurar padrão", Modifier.fillMaxWidth(),
                    ) { confirmacao = "restaurarEpg" }
                }
            }
            avisoEpg?.let { texto ->
                item { Ajuda(texto) }
            }
            aviso?.let { texto ->
                item {
                    Text(texto, color = NightCores.Destaque, fontSize = 14.sp)
                }
            }
        }
    }

    @Composable
    fun ConteudoArmazenamento() {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item { CabecalhoSubpagina("Armazenamento") }
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(NightCores.Painel, FormaCard)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Cache de capas e logos",
                        color = NightCores.Texto,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .background(NightCores.SwitchOff, FormaPilula),
                    ) {
                        val fracao = fracaoCache(
                            cacheBytes, ajustes.cacheCapasMb,
                        )
                        if (fracao > 0f) {
                            Box(
                                Modifier
                                    .fillMaxWidth(fracao)
                                    .fillMaxHeight()
                                    .background(
                                        NightCores.Destaque, FormaPilula,
                                    ),
                            )
                        }
                    }
                    Text(
                        "${formatarMb(cacheBytes)} de " +
                            "${ajustes.cacheCapasMb} MB",
                        color = NightCores.TextoSecundario,
                        fontSize = 14.sp,
                    )
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rotulo("Limite do cache")
                    // 32 MB (valor atual de quem já usa) continua
                    // no conjunto: nenhum limite some no layout novo.
                    val opcoes = opcoesComAtual(
                        listOf(16, 32, 64, 128), ajustes.cacheCapasMb,
                    )
                    Segmentado(
                        opcoes = opcoes.map { "$it MB" },
                        selecionada = opcoes
                            .indexOf(ajustes.cacheCapasMb)
                            .coerceAtLeast(0),
                        modifier = Modifier.fillMaxWidth(),
                        solicitarFocoEm = opcoes
                            .indexOf(ajustes.cacheCapasMb)
                            .coerceAtLeast(0),
                    ) { indice ->
                        ajustes.cacheCapasMb = opcoes[indice]
                        LogoLoader.tetoDiscoBytes =
                            ajustes.cacheCapasMb.toLong() * 1024 * 1024
                        salvar()
                        // Baixou o limite: poda agora, não só no
                        // próximo download de capa.
                        escopo.launch(Dispatchers.IO) {
                            runCatching {
                                LogoLoader.iniciar(contexto)
                                LogoLoader.podarCache()
                            }
                            versaoCache++
                        }
                    }
                    Ajuda("Espaço máximo das capas guardadas no aparelho.")
                }
            }
            item {
                if (confirmacao == "limparCapas") {
                    ConfirmacaoInline(
                        pergunta = "Limpar as capas e logos em cache? " +
                            "Eles baixam de novo ao usar.",
                        rotuloConfirmar = "Limpar capas",
                    ) {
                        confirmacao = null
                        escopo.launch(Dispatchers.IO) {
                            runCatching {
                                LogoLoader.iniciar(contexto)
                                LogoLoader.limparCache()
                            }
                            versaoCache++
                        }
                        aviso = "Cache de capas limpo."
                    }
                } else {
                    BotaoSecundario(
                        "Limpar capas", Modifier.fillMaxWidth(),
                        icone = Icones.Lixeira,
                    ) { confirmacao = "limparCapas" }
                }
            }
            item {
                if (confirmacao == "limparHistorico") {
                    ConfirmacaoInline(
                        pergunta = "Limpar recentes e buscas? " +
                            "Favoritos e listas continuam.",
                        rotuloConfirmar = "Limpar histórico",
                    ) {
                        estado.recentes.clear()
                        estado.buscasRecentes.clear()
                        estado.salvar()
                        confirmacao = null
                        aviso = "Histórico limpo."
                        aoMudar()
                    }
                } else {
                    BotaoSecundario(
                        "Limpar histórico", Modifier.fillMaxWidth(),
                        icone = Icones.Relogio,
                    ) { confirmacao = "limparHistorico" }
                }
            }
            item {
                Ajuda("Favoritos e listas não são apagados.")
            }
            aviso?.let { texto ->
                item {
                    Text(texto, color = NightCores.Destaque, fontSize = 14.sp)
                }
            }
        }
    }

    @Composable
    fun LinhaSobre(rotulo: String, valor: String) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .background(NightCores.Painel, FormaCard)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                rotulo,
                color = NightCores.Texto,
                fontSize = 16.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                valor,
                color = NightCores.Destaque,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }


    /**
     * Resolvedores baixáveis, no mockup aprovado (2026-12-27):
     * subtítulo, cartão do endereço com "Atualizar agora" /
     * "Restaurar do app" lado a lado e linha de status, seção
     * com a contagem real das fontes, cartão por astro (ícone
     * próprio, versão + origem, estado à direita; recém-baixado
     * com selo NOVO e borda amarela; motor maior com aviso
     * laranja) e rodapé da rede de segurança. Foco do controle
     * nasce no "Atualizar agora"; em pé (393×873), deitado
     * (873×393) e no projetor (640×360) a lista rola e a ação
     * principal fica no topo, sem apertar os cartões.
     */
    @Composable
    fun ConteudoResolvedores() {
        var fontes by remember {
            mutableStateOf<List<EstadoFonteResolvedor>>(emptyList())
        }
        var atualizando by remember { mutableStateOf(false) }
        SegurarTelaAcesa("fontes", atualizando)
        var resultado by remember { mutableStateOf<String?>(null) }
        var resultadoErro by remember { mutableStateOf(false) }
        var textoEndereco by remember(subpagina) {
            mutableStateOf(ajustes.enderecoResolvedores)
        }

        fun recarregarFontes() {
            escopo.launch {
                fontes = withContext(Dispatchers.IO) {
                    runCatching {
                        armazemResolvedores.estadoFontes(receitasEmbutidas)
                    }.getOrDefault(emptyList())
                }
            }
        }

        LaunchedEffect(subpagina) {
            val (lista, ultimo) = withContext(Dispatchers.IO) {
                val lista = runCatching {
                    armazemResolvedores.estadoFontes(receitasEmbutidas)
                }.getOrDefault(emptyList())
                val ultimo = runCatching {
                    armazemResolvedores.ultimoResultado()
                }.getOrNull()
                // Visto nesta abertura: selo NOVO some na próxima,
                // a lista já carregada mantém o selo agora.
                runCatching { armazemResolvedores.marcarVistos() }
                lista to ultimo
            }
            fontes = lista
            resultado = ultimo
            resultadoErro = ultimo?.contains("Não consegui") == true
        }

        fun atualizarAgora() {
            if (atualizando) return
            // Campo editado vale já nesta atualização (e fica salvo).
            val digitado = textoEndereco.trim()
            if (digitado != ajustes.enderecoResolvedores) {
                ajustes.enderecoResolvedores = digitado
                salvar()
            }
            atualizando = true
            resultado = null
            resultadoErro = false
            escopo.launch {
                val (resumo, erro) = withContext(Dispatchers.IO) {
                    runCatching {
                        val padrao = resolverEnderecoResolvedores(
                            declaradoNaLista = null,
                            baseLista = "",
                            padraoConfigurado = digitado,
                        )
                        val resultados = mutableListOf<String>()
                        var houveErro = false
                        if (padrao != null) {
                            val r = armazemResolvedores
                                .atualizar("padrao", padrao)
                            resultados += r.resumo()
                            if (r.erro != null) houveErro = true
                        }
                        // Listas que declararam endereço próprio
                        // também conferem aqui, sem sync de lista.
                        for ((origem, endereco) in
                            armazemResolvedores.enderecosConhecidos()) {
                            if (origem != "padrao") {
                                val r = armazemResolvedores
                                    .atualizar(origem, endereco)
                                resultados += r.resumo()
                                if (r.erro != null) houveErro = true
                            }
                        }
                        if (resultados.isEmpty()) {
                            ("Nenhum endereço de resolvedores configurado. " +
                                "As fontes do aplicativo continuam valendo.") to false
                        } else {
                            resultados.distinct()
                                .joinToString(" ") to houveErro
                        }
                    }.getOrElse {
                        ("Não consegui conferir os resolvedores agora. " +
                            "As fontes atuais continuam valendo.") to true
                    }
                }
                resultado = resumo
                resultadoErro = erro
                atualizando = false
                aoReceitasMudaram()
                recarregarFontes()
            }
        }

        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CabecalhoSubpagina("Resolvedores")
                    Ajuda(
                        "Atualizam sem compilar o aplicativo. " +
                            "Baixa só o que mudou.",
                    )
                }
            }
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(NightCores.Painel, FormaCard)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "ENDEREÇO DOS RESOLVEDORES",
                        color = NightCores.TextoSecundario,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedTextField(
                        value = textoEndereco,
                        onValueChange = { textoEndereco = it },
                        label = { Text("Endereço do índice") },
                        placeholder = { Text("https://…") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { controladorTeclado?.hide() },
                        ),
                        // Sem foco inicial: abrir a tela nunca abre
                        // o teclado sozinho no projetor.
                        modifier = Modifier.fillMaxWidth()
                            .esconderTecladoAoPerderFoco(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotaoPrimario(
                            if (atualizando) {
                                "Atualizando…"
                            } else {
                                "Atualizar agora"
                            },
                            Modifier.weight(1f),
                            habilitado = !atualizando,
                            icone = Icones.Atualizar,
                            focoInicial = true,
                        ) { atualizarAgora() }
                        BotaoSecundario(
                            "Restaurar do app",
                            Modifier.weight(1f),
                            habilitado = !atualizando,
                        ) { confirmacao = "restaurarResolvedores" }
                    }
                    resultado?.let { texto ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                if (resultadoErro) {
                                    Icones.Fechar
                                } else {
                                    Icones.Confirmar
                                },
                                contentDescription = null,
                                tint = if (resultadoErro) CorErro else CorOk,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                texto,
                                color = if (resultadoErro) CorErro else CorOk,
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                            )
                        }
                    }
                    Ajuda(
                        "Endereço próprio, separado das listas. Vazio = " +
                            "só as receitas do aplicativo. Uma lista " +
                            "pode declarar o endereço dela e ele vale " +
                            "só para ela.",
                    )
                }
            }
            if (confirmacao == "restaurarResolvedores") {
                item {
                    ConfirmacaoInline(
                        pergunta = "Voltar para os resolvedores do " +
                            "aplicativo? As receitas baixadas saem e " +
                            "as embutidas voltam a valer.",
                        rotuloConfirmar = "Restaurar",
                    ) {
                        confirmacao = null
                        escopo.launch {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    armazemResolvedores
                                        .restaurar(receitasEmbutidas)
                                }
                            }
                            resultado =
                                "Resolvedores restaurados para os do aplicativo."
                            resultadoErro = false
                            aoReceitasMudaram()
                            recarregarFontes()
                        }
                    }
                }
            }
            item {
                Text(
                    "${fontes.size} FONTES · VERSÃO DE CADA UMA",
                    color = NightCores.TextoSecundario,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(fontes, key = { it.esquema }) { fonte ->
                val comAviso = fonte.aviso != null
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .background(NightCores.Painel, FormaCard)
                        .then(
                            if (fonte.novo) {
                                Modifier.border(
                                    1.dp, NightCores.Destaque, FormaCard,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        Icones.doAstro(fonte.astro) ?: Icones.Fonte,
                        contentDescription = null,
                        tint = NightCores.Destaque,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                fonte.astro,
                                color = NightCores.Texto,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (fonte.novo) {
                                Box(
                                    Modifier
                                        .background(
                                            NightCores.Destaque, FormaPilula,
                                        )
                                        .padding(
                                            horizontal = 8.dp, vertical = 2.dp,
                                        ),
                                ) {
                                    Text(
                                        "NOVO",
                                        color = NightCores.SobreDestaque,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        if (comAviso) {
                            Text(
                                fonte.aviso!!,
                                color = CorAviso,
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                            )
                        } else {
                            Text(
                                if (fonte.baixada) {
                                    "versão ${fonte.versaoAtual} · baixado"
                                } else {
                                    "versão ${fonte.versaoAtual} · do aplicativo"
                                },
                                color = NightCores.TextoSecundario,
                                fontSize = 13.sp,
                            )
                        }
                    }
                    Text(
                        when {
                            comAviso -> "aviso"
                            fonte.baixada -> "OK"
                            else -> "embutido"
                        },
                        color = when {
                            comAviso -> CorAviso
                            fonte.baixada -> CorOk
                            else -> NightCores.TextoSecundario
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            item {
                Ajuda(
                    "Rede de segurança: receita baixada só substitui " +
                        "a do aplicativo com versão maior, depois de " +
                        "conferir o arquivo inteiro. A anterior fica " +
                        "guardada em reserva e \"Restaurar do app\" " +
                        "volta aos resolvedores do aplicativo na hora.",
                )
            }
        }
    }

    @Composable
    fun ConteudoSobre() {
        var verificando by remember { mutableStateOf(false) }
        var resultadoAtualizacao by remember { mutableStateOf<String?>(null) }
        // Versão nova com APK desta arquitetura: botão de baixar.
        var assetNovo by remember {
            mutableStateOf<AssetAtualizacao?>(null)
        }
        var baixando by remember { mutableStateOf(false) }
        SegurarTelaAcesa("atualizacao", baixando)
        var progressoDownload by remember { mutableIntStateOf(0) }
        var erroDownload by remember { mutableStateOf<String?>(null) }
        var faltaPermissao by remember { mutableStateOf(false) }

        fun baixarEInstalar() {
            val asset = assetNovo ?: return
            if (!AtualizacaoApp.podeInstalar(contexto)) {
                // Explica e oferece o caminho; não trava a tela.
                faltaPermissao = true
                return
            }
            faltaPermissao = false
            erroDownload = null
            baixando = true
            progressoDownload = 0
            escopo.launch {
                val arquivo = withContext(Dispatchers.IO) {
                    runCatching {
                        AtualizacaoApp.baixar(contexto, asset) { pct ->
                            escopo.launch { progressoDownload = pct }
                        }
                    }
                }
                baixando = false
                arquivo.onSuccess { apk ->
                    if (!AtualizacaoApp.abrirInstalador(contexto, apk)) {
                        erroDownload = "Baixei, mas não consegui " +
                            "abrir o instalador. Tente de novo."
                    }
                }.onFailure {
                    erroDownload = "Não consegui baixar: " +
                        (it.message ?: "falha de rede") +
                        ". Confira a internet e tente de novo."
                }
            }
        }
        var ultimoErro by remember {
            mutableStateOf(RegistroErro.ler(contexto))
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item { CabecalhoSubpagina("Sobre") }
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Logo dele (lua + estrela), a mesma do ícone.
                    Image(
                        painter = painterResource(
                            R.drawable.ic_launcher_foreground,
                        ),
                        contentDescription = "Logo do Night Air",
                        modifier = Modifier.size(104.dp).clip(CircleShape),
                    )
                    Text(
                        "Night Air",
                        color = NightCores.Texto,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "versão $versaoReal",
                        color = NightCores.TextoSecundario,
                        fontSize = 15.sp,
                    )
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinhaSobre("Motor principal", "Media3")
                    LinhaSobre(
                        "Motor de reserva",
                        if (MpvEngine.disponivel) {
                            "mpv"
                        } else {
                            "mpv (exige Android 8+)"
                        },
                    )
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .background(NightCores.Painel, FormaCard)
                            .focoDpad()
                            .solicitarFocoSe(true)
                            .clickable(enabled = !verificando) {
                                verificando = true
                                resultadoAtualizacao = null
                                assetNovo = null
                                escopo.launch {
                                    val resultado = withContext(
                                        Dispatchers.IO,
                                    ) {
                                        runCatching {
                                            val resposta = Http.pedido(
                                                "https://api.github.com/repos/" +
                                                    "Lu-a-png/Night-Air/" +
                                                    "releases/latest",
                                                "GET",
                                                cabecalhos = mapOf(
                                                    "Accept" to
                                                        "application/vnd." +
                                                        "github+json",
                                                    "User-Agent" to
                                                        "Night-Air",
                                                ),
                                                timeoutMs = 15_000,
                                            )
                                            val json = runCatching {
                                                JSONObject(resposta.corpo)
                                            }.getOrNull()
                                            val tag = json
                                                ?.optString("tag_name")
                                                ?.takeIf { it.isNotBlank() }
                                            val assets = buildList {
                                                val lista = json
                                                    ?.optJSONArray("assets")
                                                if (lista != null) {
                                                    for (i in 0 until
                                                        lista.length()) {
                                                        val item = lista
                                                            .optJSONObject(i)
                                                            ?: continue
                                                        add(
                                                            AssetAtualizacao(
                                                                nome = item
                                                                    .optString(
                                                                        "name",
                                                                    ),
                                                                endereco = item
                                                                    .optString(
                                                                        "browser_download_url",
                                                                    ),
                                                                tamanhoBytes =
                                                                    item.optLong(
                                                                        "size",
                                                                    ),
                                                            ),
                                                        )
                                                    }
                                                }
                                            }
                                            avaliarAtualizacao(
                                                versaoReal,
                                                resposta.status,
                                                tag,
                                                escolherAssetAtualizacao(
                                                    assets,
                                                    AtualizacaoApp
                                                        .abisAparelho(),
                                                ),
                                            )
                                        }.getOrElse {
                                            // Falha de rede vira aviso,
                                            // nunca fecha o app.
                                            ResultadoAtualizacao.Falha(
                                                "Não consegui verificar " +
                                                    "agora. Confira a " +
                                                    "internet e tente " +
                                                    "de novo.",
                                            )
                                        }
                                    }
                                    verificando = false
                                    resultadoAtualizacao = textoAtualizacao(
                                        resultado, versaoReal,
                                    )
                                    assetNovo =
                                        (resultado as?
                                            ResultadoAtualizacao.NovaVersao)
                                            ?.asset
                                    erroDownload = null
                                    faltaPermissao = false
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            if (verificando) {
                                "Verificando atualização…"
                            } else {
                                "Verificar atualização"
                            },
                            color = NightCores.Texto,
                            fontSize = 16.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            Icones.AvancarUm, contentDescription = null,
                            tint = NightCores.TextoSecundario,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    resultadoAtualizacao?.let { texto ->
                        Text(
                            texto,
                            color = NightCores.Destaque,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                        )
                    }
                    if (assetNovo != null && !baixando) {
                        BotaoPrimario(
                            if (erroDownload != null) {
                                "Tentar baixar de novo"
                            } else {
                                "Baixar e atualizar"
                            },
                            modifier = Modifier.fillMaxWidth(),
                            focoInicial = true,
                            chaveFoco = assetNovo?.nome,
                        ) { baixarEInstalar() }
                    }
                    if (baixando) {
                        Column(
                            verticalArrangement =
                                Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                if (progressoDownload >= 0) {
                                    "Baixando atualização… " +
                                        "$progressoDownload%"
                                } else {
                                    "Baixando atualização…"
                                },
                                color = NightCores.Texto,
                                fontSize = 15.sp,
                            )
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(FormaPilula)
                                    .background(NightCores.Painel),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(
                                            if (progressoDownload >= 0) {
                                                progressoDownload / 100f
                                            } else {
                                                0.15f
                                            },
                                        )
                                        .fillMaxHeight()
                                        .background(NightCores.Destaque),
                                )
                            }
                        }
                    }
                    if (faltaPermissao) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(NightCores.Painel, FormaCard)
                                .padding(16.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                "Para atualizar pelo próprio app, o " +
                                    "Android pede permitir que o " +
                                    "Night Air instale aplicativos. " +
                                    "É uma vez só; depois toque em " +
                                    "Baixar e atualizar de novo.",
                                color = NightCores.Texto,
                                fontSize = 14.sp,
                                lineHeight = 19.sp,
                            )
                            BotaoPrimario(
                                "Permitir instalar",
                                modifier = Modifier.fillMaxWidth(),
                                focoInicial = true,
                                chaveFoco = "permissao-instalar",
                            ) {
                                if (!AtualizacaoApp
                                        .abrirPermissaoInstalar(contexto)
                                ) {
                                    erroDownload = "Não consegui " +
                                        "abrir o ajuste. Vá em " +
                                        "Ajustes do aparelho, " +
                                        "Aplicativos, Night Air, " +
                                        "Instalar apps desconhecidos."
                                }
                            }
                        }
                    }
                    erroDownload?.let { erro ->
                        Text(
                            erro,
                            color = NightCores.Erro,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                        )
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .background(NightCores.Painel, FormaCard)
                            .focoDpad()
                            .clickable { abrirSubpagina("Licenças") }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "Licenças",
                            color = NightCores.Texto,
                            fontSize = 16.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            Icones.AvancarUm, contentDescription = null,
                            tint = NightCores.TextoSecundario,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(NightCores.Painel, FormaCard)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Último erro registrado",
                        color = NightCores.Texto,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (ultimoErro != null) {
                        Text(
                            ultimoErro.orEmpty(),
                            color = NightCores.TextoSecundario,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                        BotaoSecundario("Limpar registro de erro") {
                            RegistroErro.limpar(contexto)
                            ultimoErro = null
                        }
                    } else {
                        Text(
                            "Nenhum erro registrado.",
                            color = NightCores.TextoSecundario,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun ConteudoLicencas() {
        val licencas = listOf(
            "Night Air" to "AGPL-3.0 — código aberto; quem recebe " +
                "o aplicativo pode pedir o código-fonte na mesma " +
                "licença.",
            "Media3 / ExoPlayer (AndroidX)" to "Apache-2.0.",
            "mpv / libmpv" to "GPL-2.0+ / LGPL-2.1+, conforme a " +
                "compilação da biblioteca.",
            "Jetpack Compose e AndroidX" to "Apache-2.0.",
            "Kotlin e corrotinas" to "Apache-2.0.",
            "Extensão FFmpeg de áudio (Jellyfin)" to "LGPL/GPL, " +
                "conforme os componentes do FFmpeg incluídos.",
        )
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item { CabecalhoSubpagina("Licenças") }
            items(licencas, key = { it.first }) { (nome, texto) ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(NightCores.Painel, FormaCard)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        nome,
                        color = NightCores.Texto,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        texto,
                        color = NightCores.TextoSecundario,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                    )
                }
            }
            item {
                Ajuda(
                    "Os textos completos das licenças ficam nos " +
                        "repositórios de cada biblioteca.",
                )
            }
        }
    }

    // ---------- despacho ----------
    // Deitado aproveita a largura com teto legível (não estica a
    // linha de ponta a ponta num projetor); em pé, largura toda.
    Box(
        Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .widthIn(max = if (paisagem) 860.dp else 10_000.dp)
                .fillMaxWidth(),
        ) {
            when (subpagina) {
                null -> ConteudoInicio()
                "Reprodução" -> ConteudoReproducao()
                "Listas" -> ConteudoListas()
                "Guia (EPG)" -> ConteudoGuia()
                "Armazenamento" -> ConteudoArmazenamento()
                "Resolvedores" -> ConteudoResolvedores()
                "Sobre" -> ConteudoSobre()
                "Licenças" -> ConteudoLicencas()
                else -> ConteudoInicio()
            }
        }
    }
}

/** Vermelho de falha (fonte EPG, erro de lista) no tema escuro. */
private val CorErro = Color(0xFFFF7A7A)

/** Verde de estado OK (resolvedor baixado em vigor). */
private val CorOk = Color(0xFF7BE495)

/** Laranja de aviso (receita pede aplicativo mais novo). */
private val CorAviso = Color(0xFFFFB74D)
