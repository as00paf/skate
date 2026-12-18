package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.PeerNetwork
import com.pafoid.skate.engine.platform.LeaderboardDisplay
import com.pafoid.skate.engine.platform.LeaderboardEntry
import com.pafoid.skate.engine.platform.LeaderboardOrder
import com.pafoid.skate.engine.platform.LeaderboardRange
import com.pafoid.skate.engine.platform.LeaderboardSpec
import com.pafoid.skate.engine.platform.LeaderboardUpload
import com.pafoid.skate.engine.platform.Leaderboards
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.platform.PlatformServices

/**
 * Steam's leaderboards as steamworks4j shows them, in memory: boards created on first use with the first order and
 * display, the best score per user kept, global ranks, rows around the user, callbacks held until [update] (Steam
 * delivers them from `SteamAPI.runCallbacks`). [reachable] false answers like an offline Steam client.
 */
class FakeSteamBoards(private val me: Long = ME, private val names: Map<Long, String> = emptyMap()) : Leaderboards {
    class Board(val order: LeaderboardOrder, val display: LeaderboardDisplay) {
        val best = LinkedHashMap<Long, Pair<Int, List<Int>>>()
    }

    val boards = HashMap<String, Board>()
    val uploads = ArrayList<Pair<String, Int>>()
    var reachable = true
    private val callbacks = ArrayDeque<() -> Unit>()

    fun update() {
        while (true) callbacks.removeFirstOrNull()?.invoke() ?: return
    }

    /** Another Steam user's best score. */
    fun seed(board: String, user: Long, score: Int) {
        boards.getOrPut(board) { Board(LeaderboardOrder.DESCENDING, LeaderboardDisplay.NUMERIC) }.best[user] =
            score to emptyList()
    }

    private fun ranked(b: Board): List<LeaderboardEntry> {
        val ascending = b.order == LeaderboardOrder.ASCENDING
        val rows = b.best.entries.sortedWith(compareBy { if (ascending) it.value.first else -it.value.first })
        return rows.mapIndexed { i, (user, row) ->
            LeaderboardEntry(i + 1, user, row.first, names[user].orEmpty(), row.second, user == me)
        }
    }

    private fun board(spec: LeaderboardSpec) = boards.getOrPut(spec.name) { Board(spec.order, spec.display) }

    override fun upload(board: LeaderboardSpec, score: Int, details: List<Int>, onDone: (LeaderboardUpload) -> Unit) {
        if (!reachable) return run { callbacks += { onDone(LeaderboardUpload(false)) } }
        uploads += board.name to score
        val b = board(board)
        val old = b.best[me]?.first
        val better = old == null || if (b.order == LeaderboardOrder.ASCENDING) score < old else score > old
        if (better) b.best[me] = score to details
        val rank = ranked(b).first { it.isMe }.rank
        callbacks += { onDone(LeaderboardUpload(true, better, rank)) }
    }

    override fun fetch(
        board: LeaderboardSpec,
        range: LeaderboardRange,
        rows: IntRange,
        onResult: (List<LeaderboardEntry>?) -> Unit,
    ) {
        if (!reachable) return run { callbacks += { onResult(null) } }
        val all = ranked(board(board))
        val found = when (range) {
            LeaderboardRange.GLOBAL -> all.filter { it.rank in rows }
            LeaderboardRange.AROUND_USER -> all.firstOrNull { it.isMe }?.let { mine ->
                all.filter { it.rank - mine.rank in rows }
            }.orEmpty()
        }
        callbacks += { onResult(found) }
    }

    companion object {
        const val ME = 76561198000000001L
    }
}

/** A running Steam whose leaderboards are [boards]; everything else is the no-op fallback's. */
class FakeSteamPlatform(val boards: FakeSteamBoards = FakeSteamBoards()) : PlatformServices {
    private val noOp = NoOpPlatformServices("SteamPlayer")
    override val name = "Steam"
    override val isPlatformAvailable = true
    override val localUserName = "SteamPlayer"
    override val achievements get() = noOp.achievements
    override val stats get() = noOp.stats
    override val leaderboards: Leaderboards get() = boards
    override val richPresence get() = noOp.richPresence
    override val lobbies get() = noOp.lobbies
    override val peerNetwork: PeerNetwork? = null
    override fun update() = boards.update()
    override fun shutdown() = Unit
}
