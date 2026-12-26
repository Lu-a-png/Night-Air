package br.night.proto.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Blindagem de abertura: a abertura nunca pode fechar o app.
 * O último erro fica num arquivo interno (sem endereço de stream,
 * sem nome real de fonte) para mostrar na tela de recuperação e
 * em Ajustes — o o usuário manda print, ninguém apaga dados.
 */
object RegistroErro {
    private const val ARQUIVO = "ultimo-erro.txt"

    fun registrar(contexto: Context, onde: String, erro: Throwable) {
        runCatching {
            File(contexto.filesDir, ARQUIVO).writeText(formatar(onde, erro))
        }
    }

    fun ler(contexto: Context): String? = runCatching {
        File(contexto.filesDir, ARQUIVO)
            .takeIf { it.isFile }
            ?.readText()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun limpar(contexto: Context) {
        runCatching { File(contexto.filesDir, ARQUIVO).delete() }
    }

    /** Quando o erro guardado foi registrado (mtime do arquivo). */
    fun registradoEmMs(contexto: Context): Long? = runCatching {
        File(contexto.filesDir, ARQUIVO)
            .takeIf { it.isFile }
            ?.lastModified()
            ?.takeIf { it > 0 }
    }.getOrNull()

    fun formatar(onde: String, erro: Throwable): String {
        val quando = SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Locale("pt", "BR"))
            .format(Date())
        val tipo = erro.javaClass.simpleName.ifEmpty { "Erro" }
        val mensagem = sanitizar(erro.message.orEmpty())
        return buildString {
            append("Onde: ").append(onde).append('\n')
            append("Quando: ").append(quando).append('\n')
            append("Tipo: ").append(tipo)
            if (mensagem.isNotEmpty()) append('\n').append("Motivo: ").append(mensagem)
        }
    }

    /** Tira endereços e sequências longas: nada de link/token no registro. */
    fun sanitizar(texto: String): String = texto
        .replace(Regex("(?i)\\b[a-z][a-z0-9+.-]*://\\S+"), "[endereço removido]")
        .replace(Regex("\\S{48,}"), "[trecho removido]")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(240)
}

/** Erro guardado vale por no máximo 7 dias para a recuperação. */
const val VALIDADE_ERRO_MS = 7L * 24 * 3_600_000L

/**
 * O erro guardado só pode ser mostrado na recuperação se foi
 * registrado na sessão anterior que morreu (depois do início dela)
 * e dentro da validade. Erro velho de outra sessão/versão nunca é
 * reciclado como se fosse o motivo atual (print de 24/12: erro de
 * 21/12 já corrigido aparecendo na recuperação).
 */
fun erroValidoParaRecuperacao(
    registradoEmMs: Long?,
    inicioSessaoAnteriorMs: Long,
    agoraMs: Long,
): Boolean {
    val registrado = registradoEmMs ?: return false
    if (registrado <= 0) return false
    if (agoraMs - registrado > VALIDADE_ERRO_MS) return false
    if (registrado > agoraMs + 60_000L) return false
    if (inicioSessaoAnteriorMs > 0 &&
        registrado < inicioSessaoAnteriorMs - 60_000L
    ) {
        return false
    }
    return true
}

/** Erro recente (janela curta), para o estado herdado sem marcador. */
fun erroRecente(
    registradoEmMs: Long?,
    agoraMs: Long,
    janelaMs: Long = 24L * 3_600_000L,
): Boolean {
    val registrado = registradoEmMs ?: return false
    return registrado in (agoraMs - janelaMs)..(agoraMs + 60_000L)
}

/**
 * Texto da tela de recuperação: erro desta abertura, senão erro
 * guardado VÁLIDO da sessão que morreu, senão a verdade — fechou
 * sem registrar o motivo (crash nativo/OOM não roda handler),
 * com a data/hora da sessão anterior. Nunca recicla erro antigo.
 */
fun textoRecuperacao(
    erroAtual: String?,
    erroGuardado: String?,
    erroGuardadoValido: Boolean,
    playerEstavaAberto: Boolean,
    inicioSessaoAnteriorMs: Long,
): String {
    if (!erroAtual.isNullOrBlank()) return erroAtual
    if (erroGuardadoValido && !erroGuardado.isNullOrBlank()) {
        return erroGuardado
    }
    return buildString {
        append("O aplicativo fechou sem registrar o motivo.")
        if (playerEstavaAberto) {
            append(" Estava tocando quando fechou.")
        }
        if (inicioSessaoAnteriorMs > 0) {
            val quando = SimpleDateFormat(
                "dd/MM/yyyy 'às' HH:mm", Locale("pt", "BR"),
            ).format(Date(inicioSessaoAnteriorMs))
            append("\nSessão anterior começou em ").append(quando).append('.')
        }
    }
}

/**
 * Decisão pura do que a abertura pode disparar sozinha.
 * Modo seguro: nada automático — sem importação, sem retomar canal.
 */
data class DecisaoAbertura(
    val importarAutomatico: Boolean,
    val retomarCanal: Boolean,
)

fun decisaoAbertura(
    modoSeguro: Boolean,
    atualizarAoAbrir: Boolean,
    retomarUltimo: Boolean,
    temUltimoCanal: Boolean,
    /** Sessão anterior morreu (crash): nada de reabrir o player sozinho. */
    crashAnterior: Boolean = false,
): DecisaoAbertura = DecisaoAbertura(
    importarAutomatico = !modoSeguro && !crashAnterior && atualizarAoAbrir,
    retomarCanal = !modoSeguro && !crashAnterior && retomarUltimo && temUltimoCanal,
)

/**
 * O que a abertura sabe da sessão anterior. É o quebra-ciclo da
 * v0.2.4 ("crashou no play e agora nem abre"): se a sessão anterior
 * morreu com o player aberto, ou se o app abriu várias vezes seguidas
 * sem estabilizar, a abertura mostra a tela de recuperação e NÃO
 * retoma canal/player sozinha.
 */
data class SessaoAnterior(
    val aberturasSemEstabilizar: Int = 0,
    val crashRegistrado: Boolean = false,
    val playerEstavaAberto: Boolean = false,
    /**
     * Primeira abertura com marcador (estado herdado de versão que
     * não marcava sessão, ex.: v0.2.4 quebrada): não dá para saber se
     * a sessão anterior morreu, então nada de retomar player nesta
     * abertura. O app abre na lista, por cima do estado herdado.
     */
    val estadoHerdadoSemMarcador: Boolean = false,
    /** Início da sessão anterior (epoch ms); 0 = desconhecido. */
    val inicioSessaoAnteriorMs: Long = 0,
) {
    val crashou: Boolean
        get() = crashRegistrado || playerEstavaAberto ||
            aberturasSemEstabilizar >= 2

    /** Recuperação aparece mesmo com estado quebrado/crash nativo. */
    val mostrarRecuperacao: Boolean get() = crashou

    /** Retomar player sozinho: nunca após crash nem no estado herdado. */
    val bloquearRetomada: Boolean
        get() = crashou || estadoHerdadoSemMarcador
}

/** Decisão pura do ciclo crash -> reabrir (testável sem aparelho). */
fun avaliarSessaoAnterior(
    aberturasSemEstabilizar: Int,
    crashRegistrado: Boolean,
    playerEstavaAberto: Boolean,
    estadoHerdadoSemMarcador: Boolean = false,
    inicioSessaoAnteriorMs: Long = 0,
): SessaoAnterior = SessaoAnterior(
    aberturasSemEstabilizar = aberturasSemEstabilizar.coerceAtLeast(0),
    crashRegistrado = crashRegistrado,
    playerEstavaAberto = playerEstavaAberto,
    estadoHerdadoSemMarcador = estadoHerdadoSemMarcador,
    inicioSessaoAnteriorMs = inicioSessaoAnteriorMs.coerceAtLeast(0),
)

/**
 * Marcadores de sessão em arquivos internos pequenos, gravados de
 * forma síncrona (crash nativo não roda handler nenhum):
 * - contador de aberturas sem estabilizar: sobe a cada abertura fria
 *   e zera quando a tela fica estável alguns segundos (ou ao sair
 *   normalmente). Crash emendado faz o contador subir.
 * - crash registrado: o handler global marca antes de deixar cair.
 * - player aberto: marcado ao entrar no player, limpo ao sair dele
 *   ou ao sair do app normalmente. Se sobrou marcado, a sessão
 *   anterior morreu tocando.
 * Nenhum marcador guarda endereço, título ou nome de fonte.
 */
object MarcadorSessao {
    private const val CONTADOR = "aberturas-sem-estabilizar.txt"
    private const val CRASH = "crash-anterior.txt"
    private const val PLAYER = "player-aberto.txt"
    private const val INICIO = "sessao-inicio.txt"
    @Volatile private var anteriorNesteProcesso: SessaoAnterior? = null

    /**
     * Chamar na abertura. Devolve a sessão anterior (lida uma vez
     * por processo: recriar a Activity não relê o marcador que esta
     * própria sessão acabou de gravar) e marca o início desta
     * sessão, para a próxima saber o que é erro dela e o que é
     * erro velho reciclado.
     */
    fun registrarAbertura(contexto: Context): SessaoAnterior {
        anteriorNesteProcesso?.let { return it }
        val anterior = ler(contexto)
        anteriorNesteProcesso = anterior
        gravar(
            contexto, CONTADOR,
            (anterior.aberturasSemEstabilizar + 1).toString(),
        )
        gravar(contexto, INICIO, System.currentTimeMillis().toString())
        return anterior
    }

    fun ler(contexto: Context): SessaoAnterior = avaliarSessaoAnterior(
        aberturasSemEstabilizar = runCatching {
            File(contexto.filesDir, CONTADOR).readText().trim().toInt()
        }.getOrDefault(0),
        crashRegistrado = File(contexto.filesDir, CRASH).isFile,
        playerEstavaAberto = File(contexto.filesDir, PLAYER).isFile,
        estadoHerdadoSemMarcador =
            !File(contexto.filesDir, CONTADOR).isFile,
        inicioSessaoAnteriorMs = runCatching {
            File(contexto.filesDir, INICIO).readText().trim().toLong()
        }.getOrDefault(0),
    )

    /**
     * Tela estável / saída normal: a próxima abertura é limpa.
     * Limpa também o erro guardado — abrir com sucesso aposenta o
     * erro antigo, que nunca volta reciclado numa recuperação
     * futura. Sair normalmente (voltar/fechar/home) passa por aqui
     * e pelo limparPlayer: não dispara recuperação depois.
     */
    fun marcarEstavel(contexto: Context) {
        gravar(contexto, CONTADOR, "0")
        apagar(contexto, CRASH)
        RegistroErro.limpar(contexto)
    }

    fun marcarCrash(contexto: Context) = gravar(contexto, CRASH, "1")

    fun marcarPlayerAberto(contexto: Context) = gravar(contexto, PLAYER, "1")

    fun limparPlayer(contexto: Context) = apagar(contexto, PLAYER)

    /** Usuário escolheu abrir normalmente na tela de recuperação. */
    fun limparTudo(contexto: Context) {
        gravar(contexto, CONTADOR, "0")
        apagar(contexto, CRASH)
        apagar(contexto, PLAYER)
        // O erro já foi mostrado nesta tela; não recicla depois.
        RegistroErro.limpar(contexto)
    }

    private fun gravar(contexto: Context, nome: String, texto: String) {
        runCatching { File(contexto.filesDir, nome).writeText(texto) }
    }

    private fun apagar(contexto: Context, nome: String) {
        runCatching { File(contexto.filesDir, nome).delete() }
    }
}

/** Lista vencida para atualização automática (intervalo mínimo em horas). */
fun listaVencida(importadoEm: Long?, agoraMs: Long, intervaloHoras: Int): Boolean {
    val horas = intervaloHoras.coerceAtLeast(1)
    return (importadoEm ?: 0L) < agoraMs - horas * 3_600_000L
}
