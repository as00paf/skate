package com.pafoid.skate.engine.net.online

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext

/** [online] false: the local board answered (no network, the service is down or not configured). */
data class LeaderboardPage(val online: Boolean, val entries: List<BoardEntry>)

/** [ok] false: the score was refused (an undeclared board, out of bounds, or refused by the service). */
data class LeaderboardSubmit(val ok: Boolean, val online: Boolean, val rank: Int, val improved: Boolean)

/**
 * The game's leaderboards. Calls are made on the main thread, and callbacks run on it from [pump]
 * (`OnlineSystem` pumps once per frame).
 */
interface GameLeaderboards {
    /** False until the service answers, and after it stops answering; the local board answers meanwhile. */
    val isOnline: Boolean

    val name: String

    /** [onDone] false when the name is refused; offline, it is kept and sent when the service answers. */
    fun setName(name: String, onDone: (Boolean) -> Unit = {})

    fun submit(board: String, score: Long, details: List<Int> = emptyList(), onDone: (LeaderboardSubmit) -> Unit = {})

    fun top(board: String, count: Int = 10, onResult: (LeaderboardPage) -> Unit)

    fun aroundMe(board: String, range: Int = 4, onResult: (LeaderboardPage) -> Unit)

    /** Runs the callbacks of finished calls. */
    fun pump()
}

/**
 * [GameLeaderboards] over the Skate online service ([client], null when the project has no service) with the
 * local board of [files] as fallback. Every score is kept locally and queued in the identity file until the
 * service takes it, so a score made offline reaches the online board the next time the service answers. A call
 * waits at most [OnlineOptions.answerTimeoutMs] for the service (a sleeping free-plan service takes up to a minute
 * to wake) before the local board answers; the service is then retried in the background every
 * [OnlineOptions.retryIntervalMs], doubling up to [MAX_RETRY_INTERVAL_MS]. All state is confined to [context],
 * which must be single-threaded.
 */
@Suppress("TooManyFunctions") // one small step per service route and failure kind
class OnlineLeaderboards(
    private val settings: OnlineSettings,
    private val client: OnlineServiceClient?,
    files: OnlineFiles,
    private val context: CoroutineContext,
    options: OnlineOptions = OnlineOptions(),
    private val onShutdown: () -> Unit = {},
) : RunLeaderboards {
    private val identityStore = files.identity
    private val local = files.local
    private val answerTimeoutMs = options.answerTimeoutMs
    private val retryIntervalMs = options.retryIntervalMs
    private val clock = options.clock
    private val log = options.log
    private val inbox = ConcurrentLinkedQueue<() -> Unit>()
    private val scope = CoroutineScope(SupervisorJob() + context + CoroutineExceptionHandler { _, e ->
        log("Online: ${e::class.simpleName}: ${e.message}")
    })
    private val installLock = Mutex()
    private var identity: OnlineIdentity = identityStore.load()
    private var holdUntil = 0L
    private var wakeJob: Job? = null
    private var boardsChecked = false

    @Volatile
    override var isOnline: Boolean = false
        private set

    @Volatile
    override var name: String = ""
        private set

    init {
        val start = identity.name?.let(PlayerNames::clean)
            ?: PlayerNames.clean(options.defaultName())
            ?: PlayerNames.random()
        if (start != identity.name) {
            identity = identity.copy(name = start)
            identityStore.save(identity)
        }
        name = start
    }

    /** Wakes the service, registers the install if needed, checks the boards and sends queued scores. */
    override fun start() {
        if (client != null) scope.launch { ensureWake() }
    }

    /** The install token for the service's join code routes; creates the install on first use. */
    suspend fun installToken(): String? {
        val c = client ?: return null
        return withContext(context) { ensureToken(c) }
    }

    /** Scores waiting for the service (tests and diagnostics). */
    suspend fun pendingScores(): List<PendingScore> = withContext(context) { identity.pending }

    override fun pump() {
        while (true) inbox.poll()?.invoke() ?: return
    }

    override fun shutdown() {
        scope.cancel()
        onShutdown()
    }

    override fun setName(name: String, onDone: (Boolean) -> Unit) {
        val clean = PlayerNames.clean(name) ?: return deliver { onDone(false) }
        scope.launch {
            val token = identity.token
            val ok = if (token == null) {
                rename(clean, pending = false)
                true
            } else {
                when (val r = online { it.rename(token, clean) }) {
                    is OnlineResult.Ok -> rename(r.value, pending = false).let { true }
                    is OnlineResult.Failed -> when (r.kind) {
                        OnlineFailure.UNREACHABLE -> { failed(r); rename(clean, pending = true); true }
                        OnlineFailure.UNAUTHORIZED -> { forgetInstall(); rename(clean, pending = false); true }
                        else -> { log("Online: name refused: ${r.reason}"); false }
                    }
                    null -> rename(clean, pending = true).let { true }
                }
            }
            if (identity.renamePending) ensureWake()
            deliver { onDone(ok) }
        }
    }

    override fun submit(board: String, score: Long, details: List<Int>, onDone: (LeaderboardSubmit) -> Unit) {
        scope.launch {
            val decl = declared(board)
            if (decl == null || !decl.accepts(score) || details.size > MAX_DETAILS) {
                if (decl != null) log("Online: score $score on '$board' is outside ${decl.minScore}..${decl.maxScore}")
                deliver { onDone(LeaderboardSubmit(false, isOnline, 0, false)) }
                return@launch
            }
            val previousBest = local.best(decl)
            val at = clock()
            val localRank = local.add(decl, LocalScore(name, score, details, at))
            val pending = PendingScore(board, score, details, at)
            update(identity.withPending(pending, decl))
            val result = when (val sent = online { c -> sendNow(c, pending) }) {
                is Sent -> LeaderboardSubmit(true, true, sent.result.rank, sent.result.improved)
                Dropped -> LeaderboardSubmit(false, true, 0, false)
                Stalled, null -> {
                    ensureWake()
                    val improved = previousBest == null || decl.better(score, previousBest.score)
                    LeaderboardSubmit(true, false, localRank, improved)
                }
            }
            if (identity.pending.isNotEmpty()) ensureWake()
            deliver { onDone(result) }
        }
    }

    override fun top(board: String, count: Int, onResult: (LeaderboardPage) -> Unit) {
        val n = count.coerceIn(1, MAX_TOP)
        page(board, onResult, { local.top(it, n) }) { c -> c.top(board, n, identity.token) }
    }

    override fun aroundMe(board: String, range: Int, onResult: (LeaderboardPage) -> Unit) {
        val r = range.coerceIn(0, MAX_RANGE)
        page(board, onResult, { local.around(it, r) }) { c ->
            ensureToken(c)?.let { c.around(it, board, r) }
        }
    }

    private fun page(
        board: String,
        onResult: (LeaderboardPage) -> Unit,
        fallback: (OnlineBoard) -> List<BoardEntry>,
        fetch: suspend (OnlineServiceClient) -> OnlineResult<List<BoardEntry>>?,
    ) {
        scope.launch {
            val decl = declared(board) ?: return@launch deliver { onResult(LeaderboardPage(false, emptyList())) }
            val r = online { c -> if (sync() || isOnline) fetch(c) else null }
            val page = when (r) {
                is OnlineResult.Ok -> LeaderboardPage(true, r.value)
                is OnlineResult.Failed -> { failed(r); LeaderboardPage(false, fallback(decl)) }
                null -> { ensureWake(); LeaderboardPage(false, fallback(decl)) }
            }
            deliver { onResult(page) }
        }
    }

    /** [block] on the service within [answerTimeoutMs]; null when there is no service, it is held off, or slow. */
    private suspend fun <T> online(block: suspend (OnlineServiceClient) -> T?): T? {
        val c = client
        return if (c == null || clock() < holdUntil) null else withTimeoutOrNull(answerTimeoutMs) { block(c) }
    }

    private sealed interface SendOutcome
    private class Sent(val result: SubmittedScore) : SendOutcome
    private data object Dropped : SendOutcome
    private data object Stalled : SendOutcome

    private suspend fun send(c: OnlineServiceClient, token: String, score: PendingScore): SendOutcome =
        when (val r = c.submit(token, score.board, score.score, score.details)) {
            is OnlineResult.Ok -> {
                answered()
                update(identity.withoutPending(score))
                Sent(r.value)
            }
            is OnlineResult.Failed -> when (r.kind) {
                OnlineFailure.UNREACHABLE, OnlineFailure.RATE_LIMITED -> { failed(r); Stalled }
                OnlineFailure.UNAUTHORIZED -> { forgetInstall(); Stalled }
                OnlineFailure.FORBIDDEN, OnlineFailure.NOT_FOUND, OnlineFailure.INVALID -> {
                    answered()
                    log("Online: score ${score.score} on '${score.board}' dropped: ${r.reason}")
                    update(identity.withoutPending(score))
                    Dropped
                }
            }
        }

    /** Sends [score], registering the install first; once more after the service forgot the install. */
    private suspend fun sendNow(c: OnlineServiceClient, score: PendingScore): SendOutcome? {
        val first = ensureToken(c)?.let { send(c, it, score) }
        val forgotten = first == Stalled && identity.token == null
        return if (forgotten) ensureToken(c)?.let { send(c, it, score) } ?: first else first
    }

    /** Registers the install if needed, sends a pending rename, then every queued score; true when all went. */
    private suspend fun sync(): Boolean {
        val c = client ?: return false
        return syncWith(c)
    }

    private suspend fun syncWith(c: OnlineServiceClient): Boolean {
        val token = ensureToken(c) ?: return false
        return pushRename(c, token) && identity.pending.toList().all { send(c, token, it) != Stalled }
    }

    /** False when the service could not be reached or forgot the install. */
    private suspend fun pushRename(c: OnlineServiceClient, token: String): Boolean {
        if (!identity.renamePending) return true
        val wanted = identity.name ?: name
        return when (val r = c.rename(token, wanted)) {
            is OnlineResult.Ok -> { answered(); rename(r.value, pending = false); true }
            is OnlineResult.Failed -> when (r.kind) {
                OnlineFailure.UNREACHABLE -> { failed(r); false }
                OnlineFailure.UNAUTHORIZED -> { forgetInstall(); false }
                OnlineFailure.RATE_LIMITED -> { answered(); true }
                else -> {
                    answered()
                    log("Online: name '$wanted' refused: ${r.reason}")
                    update(identity.copy(renamePending = false))
                    true
                }
            }
        }
    }

    private suspend fun ensureToken(c: OnlineServiceClient): String? = installLock.withLock {
        identity.token?.let { return@withLock it }
        if (clock() < holdUntil) return@withLock null
        var r = c.createInstall(name)
        if (r is OnlineResult.Failed && r.kind == OnlineFailure.INVALID) {
            log("Online: name '$name' refused (${r.reason}); using a generated one")
            r = c.createInstall(PlayerNames.random())
        }
        when (r) {
            is OnlineResult.Ok -> {
                answered()
                val created = r.value
                update(identity.copy(installId = created.installId, token = created.token, name = created.name,
                    renamePending = false))
                name = r.value.name
                r.value.token
            }
            is OnlineResult.Failed -> {
                failed(r)
                if (r.kind == OnlineFailure.NOT_FOUND) log("Online: unknown game '${c.gameId}': ${r.reason}")
                null
            }
        }
    }

    private suspend fun checkBoards() {
        val c = client ?: return
        val r = c.boards() as? OnlineResult.Ok ?: return
        boardsChecked = true
        val known = r.value.map { it.id }.toSet()
        val missing = settings.leaderboards.map { it.id }.filter { it !in known }
        if (missing.isNotEmpty()) {
            log("Online: boards ${missing.joinToString()} are not on the service; run `skate online sync-boards`")
        }
    }

    private fun ensureWake() {
        if (client == null || wakeJob?.isActive == true) return
        wakeJob = scope.launch {
            var interval = retryIntervalMs
            while (true) {
                val held = holdUntil - clock()
                if (held > 0) delay(held)
                if (sync()) {
                    if (!boardsChecked) checkBoards()
                    return@launch
                }
                if (holdUntil <= clock()) {
                    delay(interval)
                    interval = minOf(interval * 2, MAX_RETRY_INTERVAL_MS)
                }
            }
        }
    }

    private fun declared(board: String): OnlineBoard? = settings.board(board) ?: null.also {
        log("Online: leaderboard '$board' is not declared in the project's Online settings")
    }

    private fun rename(newName: String, pending: Boolean) {
        update(identity.copy(name = newName, renamePending = pending && identity.token != null))
        name = newName
    }

    /** The service no longer knows the token (its database was reset): the next call registers again. */
    private fun forgetInstall() {
        log("Online: the service no longer knows this install; registering again")
        update(identity.copy(installId = null, token = null, renamePending = false))
    }

    private fun answered() {
        isOnline = true
        holdUntil = 0
    }

    private fun failed(r: OnlineResult.Failed) {
        when (r.kind) {
            OnlineFailure.UNREACHABLE -> {
                isOnline = false
                holdUntil = clock() + retryIntervalMs
            }
            OnlineFailure.RATE_LIMITED -> holdUntil = clock() + (r.retryAfterS ?: 1) * MS_PER_S
            else -> answered()
        }
    }

    private fun update(next: OnlineIdentity) {
        if (next == identity) return
        identity = next
        identityStore.save(next)
    }

    private fun deliver(callback: () -> Unit) {
        inbox.add(callback)
    }

    companion object {
        const val MAX_RETRY_INTERVAL_MS = 300_000L
        const val MAX_TOP = 100
        const val MAX_RANGE = 25
        const val MAX_DETAILS = 8
        private const val MS_PER_S = 1000L

        /**
         * Leaderboards for [settings]: over the service when it is configured, local only otherwise. The player's
         * files go to [directory] (null: memory only), and one daemon thread runs the calls.
         */
        fun create(
            settings: OnlineSettings,
            directory: File?,
            defaultName: () -> String = { PlayerNames.random() },
            log: (String) -> Unit = {},
        ): OnlineLeaderboards {
            val client = if (settings.usesService) {
                OnlineServiceClient(HttpOnlineHttp(settings.serviceUrl), settings.gameId)
            } else {
                null
            }
            val executor = Executors.newSingleThreadExecutor { r ->
                Thread(r, "skate-online").apply { isDaemon = true }
            }
            val dispatcher = executor.asCoroutineDispatcher()
            val options = OnlineOptions(defaultName = defaultName, log = log)
            val files = OnlineFiles.of(directory, log)
            return OnlineLeaderboards(settings, client, files, dispatcher, options, dispatcher::close)
        }
    }
}

/** The player's online files: the identity with its queue, and the local boards. */
class OnlineFiles(val identity: OnlineIdentityStore, val local: LocalLeaderboards) {
    companion object {
        /** Files in [directory]; null keeps them in memory. */
        fun of(directory: File?, onError: (String) -> Unit = {}) =
            OnlineFiles(OnlineIdentityStore(directory, onError), LocalLeaderboards(directory, onError))
    }
}

/**
 * [answerTimeoutMs]: how long a call waits for the service before the local board answers. [retryIntervalMs]: the
 * first pause before the service is tried again in the background.
 */
data class OnlineOptions(
    val defaultName: () -> String = { PlayerNames.random() },
    val answerTimeoutMs: Long = ANSWER_TIMEOUT_MS,
    val retryIntervalMs: Long = RETRY_INTERVAL_MS,
    val clock: () -> Long = System::currentTimeMillis,
    val log: (String) -> Unit = {},
) {
    companion object {
        const val ANSWER_TIMEOUT_MS = 8_000L
        const val RETRY_INTERVAL_MS = 30_000L
    }
}
