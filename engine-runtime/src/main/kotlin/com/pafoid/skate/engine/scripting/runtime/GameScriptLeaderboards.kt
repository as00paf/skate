package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.net.online.BoardEntry
import com.pafoid.skate.engine.net.online.GameLeaderboards
import com.pafoid.skate.engine.net.online.LeaderboardPage
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardEntry
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardResult
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardSubmit
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboards

/**
 * [ScriptLeaderboards] over the engine's [GameLeaderboards] ([source], read at each call). Each callback runs through
 * [deliver], which drops it once the script is gone and reports an exception it throws as the script's error. A call
 * the engine throws on (it should not) is logged through [warn] and answered as refused.
 */
// An engine call must never reach the script as an exception, whatever it throws.
@Suppress("TooGenericExceptionCaught")
class GameScriptLeaderboards(
    private val source: () -> GameLeaderboards,
    private val deliver: (() -> Unit) -> Unit,
    private val warn: (String) -> Unit,
) : ScriptLeaderboards {
    override val isOnline: Boolean get() = guarded(false) { source().isOnline }

    override val name: String get() = guarded("") { source().name }

    override fun setName(name: String, onDone: (Boolean) -> Unit) = call({ onDone(false) }) {
        source().setName(name) { ok -> deliver { onDone(ok) } }
    }

    override fun submit(board: String, score: Int, details: List<Int>, onDone: (ScriptLeaderboardSubmit) -> Unit) =
        call({ onDone(REFUSED) }) {
            source().submit(board, score.toLong(), details.toList()) { r ->
                deliver { onDone(ScriptLeaderboardSubmit(r.ok, r.online, r.rank, r.improved)) }
            }
        }

    override fun top(board: String, count: Int, onResult: (ScriptLeaderboardResult) -> Unit) =
        call({ onResult(EMPTY) }) { source().top(board, count) { page -> deliver { onResult(result(page)) } } }

    override fun aroundMe(board: String, range: Int, onResult: (ScriptLeaderboardResult) -> Unit) =
        call({ onResult(EMPTY) }) { source().aroundMe(board, range) { page -> deliver { onResult(result(page)) } } }

    private inline fun <T> guarded(fallback: T, block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        warn("Leaderboards: ${e.message ?: e.javaClass.simpleName}")
        fallback
    }

    /** [block], or [refused] delivered like an answer when the engine throws. */
    private inline fun call(noinline refused: () -> Unit, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            warn("Leaderboards: ${e.message ?: e.javaClass.simpleName}")
            deliver(refused)
        }
    }

    private companion object {
        val REFUSED = ScriptLeaderboardSubmit(ok = false, online = false, rank = 0, improved = false)
        val EMPTY = ScriptLeaderboardResult(false, emptyList())

        fun result(page: LeaderboardPage) = ScriptLeaderboardResult(page.online, page.entries.map(::entry))

        fun entry(e: BoardEntry) = ScriptLeaderboardEntry(
            e.rank, e.name, e.score.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(), e.isMe, e.details,
        )
    }
}
