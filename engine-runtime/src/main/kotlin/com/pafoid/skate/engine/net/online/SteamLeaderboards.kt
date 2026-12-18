package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.platform.LeaderboardDisplay
import com.pafoid.skate.engine.platform.LeaderboardEntry
import com.pafoid.skate.engine.platform.LeaderboardOrder
import com.pafoid.skate.engine.platform.LeaderboardRange
import com.pafoid.skate.engine.platform.LeaderboardSpec
import com.pafoid.skate.engine.platform.Leaderboards
import java.util.concurrent.ConcurrentLinkedQueue

/** [GameLeaderboards] that [Online] starts with each run and pumps each frame. */
interface RunLeaderboards : GameLeaderboards {
    /** Begins talking to the backend (wakes the service, sends queued scores). */
    fun start()

    fun shutdown()
}

/**
 * [GameLeaderboards] over the platform's own boards ([boards], Steam): one Steam board per declared [OnlineBoard] id,
 * created on first use with the board's order and display, keeping each player's best. Every score is also kept on
 * the [local] board, which answers while Steam does not (offline, the board not found). A score Steam could not take
 * is retried, best per board, after the next call Steam answers; that queue lives for the run only.
 *
 * Steam shows each player's Steam name, so [setName] only names this device's local-board entries. Calls and
 * [boards]' callbacks are on the main thread (Steam's run from `PlatformServices.update`); the game's callbacks run
 * from [pump].
 */
@Suppress("TooManyFunctions") // the GameLeaderboards calls plus one small step per Steam answer
class SteamLeaderboards(
    private val settings: OnlineSettings,
    private val boards: Leaderboards,
    private val local: LocalLeaderboards,
    steamName: String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = {},
) : RunLeaderboards {
    private val inbox = ConcurrentLinkedQueue<() -> Unit>()
    private val retry = LinkedHashMap<String, Pair<Long, List<Int>>>()

    @Volatile
    override var isOnline: Boolean = false
        private set

    @Volatile
    override var name: String = PlayerNames.clean(steamName) ?: PlayerNames.random()
        private set

    override fun start() = Unit

    override fun shutdown() {
        inbox.clear()
    }

    override fun pump() {
        while (true) inbox.poll()?.invoke() ?: return
    }

    override fun setName(name: String, onDone: (Boolean) -> Unit) {
        val clean = PlayerNames.clean(name)
        if (clean != null) this.name = clean
        deliver { onDone(clean != null) }
    }

    override fun submit(board: String, score: Long, details: List<Int>, onDone: (LeaderboardSubmit) -> Unit) {
        val decl = declared(board)
        val fits = score in Int.MIN_VALUE..Int.MAX_VALUE && details.size <= OnlineLeaderboards.MAX_DETAILS
        if (decl == null || !decl.accepts(score) || !fits) {
            if (decl != null) log("Online: score $score on '$board' is outside ${decl.minScore}..${decl.maxScore}")
            return deliver { onDone(LeaderboardSubmit(false, isOnline, 0, false)) }
        }
        val previousBest = local.best(decl)
        val localRank = local.add(decl, LocalScore(name, score, details, clock()))
        boards.upload(decl.spec, score.toInt(), details) { r ->
            val result = if (r.ok) {
                answered()
                LeaderboardSubmit(true, true, r.rank, r.changed)
            } else {
                unreachable(board)
                keepForRetry(decl, score, details)
                val improved = previousBest == null || decl.better(score, previousBest.score)
                LeaderboardSubmit(true, false, localRank, improved)
            }
            deliver { onDone(result) }
        }
    }

    override fun top(board: String, count: Int, onResult: (LeaderboardPage) -> Unit) {
        val n = count.coerceIn(1, OnlineLeaderboards.MAX_TOP)
        page(board, LeaderboardRange.GLOBAL, 1..n, onResult) { local.top(it, n) }
    }

    override fun aroundMe(board: String, range: Int, onResult: (LeaderboardPage) -> Unit) {
        val r = range.coerceIn(0, OnlineLeaderboards.MAX_RANGE)
        page(board, LeaderboardRange.AROUND_USER, -r..r, onResult) { local.around(it, r) }
    }

    private fun page(
        board: String,
        range: LeaderboardRange,
        rows: IntRange,
        onResult: (LeaderboardPage) -> Unit,
        fallback: (OnlineBoard) -> List<BoardEntry>,
    ) {
        val decl = declared(board) ?: return deliver { onResult(LeaderboardPage(false, emptyList())) }
        boards.fetch(decl.spec, range, rows) { found ->
            val page = if (found != null) {
                answered()
                LeaderboardPage(true, found.map { it.toBoardEntry() })
            } else {
                unreachable(board)
                LeaderboardPage(false, fallback(decl))
            }
            deliver { onResult(page) }
        }
    }

    private fun keepForRetry(decl: OnlineBoard, score: Long, details: List<Int>) {
        val kept = retry[decl.id]
        if (kept == null || decl.better(score, kept.first)) retry[decl.id] = score to details
    }

    /** Steam answered: send the scores it could not take before. */
    private fun answered() {
        isOnline = true
        if (retry.isEmpty()) return
        val waiting = retry.toList()
        retry.clear()
        for ((id, kept) in waiting) {
            val decl = settings.board(id) ?: continue
            boards.upload(decl.spec, kept.first.toInt(), kept.second) { r ->
                if (!r.ok) keepForRetry(decl, kept.first, kept.second)
            }
        }
    }

    private fun unreachable(board: String) {
        if (isOnline) log("Online: Steam leaderboard '$board' did not answer; using the local board")
        isOnline = false
    }

    private fun declared(board: String): OnlineBoard? = settings.board(board) ?: null.also {
        log("Online: leaderboard '$board' is not declared in the project's Online settings")
    }

    private fun deliver(callback: () -> Unit) {
        inbox.add(callback)
    }
}

/** The Steam board of a declared board: same id, order and display. */
private val OnlineBoard.spec: LeaderboardSpec
    get() = LeaderboardSpec(
        id,
        if (order == BoardOrder.ASCENDING) LeaderboardOrder.ASCENDING else LeaderboardOrder.DESCENDING,
        if (display == BoardDisplay.TIME_MS) LeaderboardDisplay.TIME_MILLISECONDS else LeaderboardDisplay.NUMERIC,
    )

private fun LeaderboardEntry.toBoardEntry() = BoardEntry(rank, name, score.toLong(), details, isMe)
