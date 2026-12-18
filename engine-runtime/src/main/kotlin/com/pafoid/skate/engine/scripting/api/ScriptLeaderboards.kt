package com.pafoid.skate.engine.scripting.api

/**
 * `ctx.leaderboards`: the game's online leaderboards (the Skate online service), with a local board on this computer
 * answering when the service is unreachable or not configured. Boards are declared in the project's Online settings;
 * one board per level and mode is a naming convention (`bluebird.timetrial`). Calls return at once and their callback
 * runs later, on the game's thread, before a script update; a callback of a script that was destroyed or reloaded
 * meanwhile is dropped. Nothing here throws: an undeclared board, a score out of the board's bounds or a refused name
 * answers `ok = false` (or an empty page) and is logged in the console.
 */
interface ScriptLeaderboards {
    /** False while the service is unreachable or not configured: the local board answers meanwhile. */
    val isOnline: Boolean

    /** The player's display name on the boards. */
    val name: String

    /** Changes the player's display name; [onDone] gets false when the name is refused. Offline, it is sent later. */
    fun setName(name: String, onDone: (Boolean) -> Unit = {})

    /**
     * Submits [score] on [board] with up to 8 [details] values (splits, laps). The service keeps the player's best
     * score per board, by the board's sort order. Offline, the score is kept locally and sent when the service answers.
     */
    fun submit(
        board: String,
        score: Int,
        details: List<Int> = emptyList(),
        onDone: (ScriptLeaderboardSubmit) -> Unit = {},
    )

    /** The [count] best entries of [board] (1 to 100). */
    fun top(board: String, count: Int = 10, onResult: (ScriptLeaderboardResult) -> Unit)

    /** The player's entry on [board] with up to [range] entries above and below it (0 to 25). */
    fun aroundMe(board: String, range: Int = 4, onResult: (ScriptLeaderboardResult) -> Unit)
}

/** One row of a board; [isMe] marks the player's own entry. */
class ScriptLeaderboardEntry(
    val rank: Int,
    val name: String,
    val score: Int,
    val isMe: Boolean,
    val details: List<Int>,
)

/** [online] false: the local board answered, so the game can label the list "Local". */
class ScriptLeaderboardResult(val online: Boolean, val entries: List<ScriptLeaderboardEntry>)

/**
 * [ok] false: the score was refused. [rank] is the player's rank on the board (on the local board when [online] is
 * false); [improved] is true when the score beat the player's previous best.
 */
class ScriptLeaderboardSubmit(val ok: Boolean, val online: Boolean, val rank: Int, val improved: Boolean)

/** No leaderboards (tests, tools): every call answers at once, refused or empty. */
object NoScriptLeaderboards : ScriptLeaderboards {
    override val isOnline: Boolean get() = false
    override val name: String get() = ""
    override fun setName(name: String, onDone: (Boolean) -> Unit) = onDone(false)
    override fun submit(board: String, score: Int, details: List<Int>, onDone: (ScriptLeaderboardSubmit) -> Unit) =
        onDone(ScriptLeaderboardSubmit(ok = false, online = false, rank = 0, improved = false))

    override fun top(board: String, count: Int, onResult: (ScriptLeaderboardResult) -> Unit) =
        onResult(ScriptLeaderboardResult(false, emptyList()))

    override fun aroundMe(board: String, range: Int, onResult: (ScriptLeaderboardResult) -> Unit) =
        onResult(ScriptLeaderboardResult(false, emptyList()))
}
