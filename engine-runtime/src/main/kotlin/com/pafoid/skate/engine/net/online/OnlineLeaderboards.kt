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
    private val service = settings.serviceKey
    private var renewedAt: Long? = null
    private val install: ServiceInstall? get() = identity.installs[service]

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

    /**
     * A new install token in place of [refused], which the service said it does not know. The one kept meanwhile when
     * another call already replaced it; null when the service gives none.
     */
    suspend fun renewToken(refused: String): String? {
        val c = client ?: return null
        return withContext(context) { if (forgetInstall(refused)) ensureToken(c) else null }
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
            val ok = if (install == null) {
                rename(clean, pending = false)
                true
            } else {
                when (val r = online { c -> signed(c) { c.rename(it, clean) } }) {
                    is OnlineResult.Ok -> rename(r.value, pending = false).let { true }
                    is OnlineResult.Failed -> when (r.kind) {
                        OnlineFailure.UNREACHABLE -> { failed(r); rename(clean, pending = true); true }
                        OnlineFailure.UNAUTHORIZED -> { rename(clean, pending = true); true }
                        else -> { log("Online: name refused: ${r.reason}"); false }
                    }
                    null -> rename(clean, pending = true).let { true }
                }
            }
            if (install?.renamePending == true) ensureWake()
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
            val result = when (val sent = online { c -> send(c, pending) }) {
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
        page(board, onResult, { local.top(it, n) }) { c -> signedTop(c, board, n) }
    }

    override fun aroundMe(board: String, range: Int, onResult: (LeaderboardPage) -> Unit) {
        val r = range.coerceIn(0, MAX_RANGE)
        page(board, onResult, { local.around(it, r) }) { c ->
            signed(c) { c.around(it, board, r) }
        }
    }

    /** Marks the player's own entry when the install has a valid token; the board itself needs none. */
    private suspend fun signedTop(c: OnlineServiceClient, board: String, n: Int): OnlineResult<List<BoardEntry>> {
        val r = if (install == null) null else signed(c) { c.top(board, n, it) }
        return if (r == null || r.refused) c.top(board, n) else r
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

    /** Sends [score], registering the install first. */
    private suspend fun send(c: OnlineServiceClient, score: PendingScore): SendOutcome =
        when (val r = signed(c) { c.submit(it, score.board, score.score, score.details) }) {
            null -> Stalled
            is OnlineResult.Ok -> {
                answered()
                update(identity.withoutPending(score))
                Sent(r.value)
            }
            is OnlineResult.Failed -> when (r.kind) {
                OnlineFailure.UNREACHABLE, OnlineFailure.RATE_LIMITED, OnlineFailure.UNAUTHORIZED -> {
                    failed(r)
                    Stalled
                }
                OnlineFailure.FORBIDDEN, OnlineFailure.NOT_FOUND, OnlineFailure.INVALID -> {
                    answered()
                    log("Online: score ${score.score} on '${score.board}' dropped: ${r.reason}")
                    update(identity.withoutPending(score))
                    Dropped
                }
            }
        }

    /**
     * [call] with the install token, registering the install if needed. A token the service does not know is replaced
     * and [call] made once more. Null when the service gave no token.
     */
    private suspend fun <T> signed(
        c: OnlineServiceClient,
        call: suspend (token: String) -> OnlineResult<T>,
    ): OnlineResult<T>? {
        val token = ensureToken(c) ?: return null
        val first = call(token)
        return if (first.refused && forgetInstall(token)) ensureToken(c)?.let { call(it) } else first
    }

    /** Registers the install if needed, sends a pending rename, then every queued score; true when all went. */
    private suspend fun sync(): Boolean {
        val c = client ?: return false
        return syncWith(c)
    }

    private suspend fun syncWith(c: OnlineServiceClient): Boolean {
        ensureToken(c) ?: return false
        return pushRename(c) && identity.pending.toList().all { send(c, it) != Stalled }
    }

    /** False when the service could not be reached or gives no valid token. */
    private suspend fun pushRename(c: OnlineServiceClient): Boolean {
        if (install?.renamePending != true) return true
        val wanted = identity.name ?: name
        return when (val r = signed(c) { c.rename(it, wanted) }) {
            null -> false
            is OnlineResult.Ok -> { answered(); rename(r.value, pending = false); true }
            is OnlineResult.Failed -> when (r.kind) {
                OnlineFailure.UNREACHABLE, OnlineFailure.UNAUTHORIZED -> { failed(r); false }
                OnlineFailure.RATE_LIMITED -> { answered(); true }
                else -> {
                    answered()
                    log("Online: name '$wanted' refused: ${r.reason}")
                    rename(wanted, pending = false)
                    true
                }
            }
        }
    }

    private suspend fun ensureToken(c: OnlineServiceClient): String? = installLock.withLock {
        install?.let { return@withLock it.token }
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
                update(identity.renamed(created.name, service, waiting = false)
                    .withInstall(service, ServiceInstall(created.installId, created.token)))
                name = created.name
                created.token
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
        update(identity.renamed(newName, service, waiting = pending))
        name = newName
    }

    /**
     * Drops the install whose token the service does not know (its database was reset), so the next call registers
     * again. False, keeping it, when one was replaced less than [RENEW_INTERVAL_MS] ago: a service that refuses its own
     * new tokens would otherwise get a new install with every call. A newer token than [refused] is kept.
     */
    private fun forgetInstall(refused: String): Boolean {
        if (install?.token != refused) return true
        val renewedLately = renewedAt?.let { clock() - it < RENEW_INTERVAL_MS } == true
        if (!renewedLately) dropInstall()
        return !renewedLately
    }

    private fun dropInstall() {
        renewedAt = clock()
        log("Online: the service no longer knows this install; registering again")
        update(identity.withoutInstall(service))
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
        const val RENEW_INTERVAL_MS = 900_000L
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

private val OnlineResult<*>.refused: Boolean
    get() = this is OnlineResult.Failed && kind == OnlineFailure.UNAUTHORIZED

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
