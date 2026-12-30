package com.pafoid.skate.online.store

import java.util.UUID

/** Sort order of a board: `ascending` for times (lower is better), `descending` for points. */
enum class SortOrder(val wire: String) {
    ASCENDING("ascending"),
    DESCENDING("descending"),
    ;

    /** True when [a] ranks before [b]. */
    fun better(a: Long, b: Long): Boolean = if (this == ASCENDING) a < b else a > b

    companion object {
        fun parse(s: String): SortOrder? = entries.firstOrNull { it.wire == s }
    }
}

/** A board a game declared through the admin route. Only declared boards accept scores. */
data class Board(
    val gameId: String,
    val id: String,
    val order: SortOrder,
    val minScore: Long,
    val maxScore: Long,
    val display: String,
)

/** An anonymous game install: no account, only a display name and the hash of its token. */
data class Install(val id: UUID, val gameId: String, val name: String, val banned: Boolean)

data class ScoreEntry(val rank: Int, val installId: UUID, val name: String, val score: Long, val details: List<Int>)

/** [best] is the install's best score on the board after the submit; [improved] when this score became it. */
data class SubmitResult(val best: Long, val improved: Boolean)

/**
 * Persistent state of the service: games, boards, installs, best scores and IP bans. Join codes are not here: they
 * live in memory ([com.pafoid.skate.online.codes.JoinCodeRegistry]). Ranking: the better score first, a tie ranks
 * the earlier score first, then the install id. Banned installs are left out of every board.
 */
@Suppress("TooManyFunctions") // games, installs, scores and bans: small, and all needed by the routes
interface Store {
    fun gameExists(gameId: String): Boolean

    fun upsertGame(gameId: String, nowMs: Long)

    /** Creates the board's game when it does not exist yet. */
    fun upsertBoard(board: Board, nowMs: Long)

    fun boards(gameId: String): List<Board>

    fun board(gameId: String, boardId: String): Board?

    fun createInstall(id: UUID, gameId: String, tokenHash: String, name: String, nowMs: Long)

    fun installByTokenHash(tokenHash: String): Install?

    fun rename(id: UUID, name: String)

    /** False when no install has [id]. */
    fun setInstallBanned(id: UUID, banned: Boolean): Boolean

    fun setIpBanned(ip: String, banned: Boolean, nowMs: Long)

    fun ipBans(): Set<String>

    /** Keeps the install's best score: [score] replaces the stored one only when it is better. */
    fun submit(board: Board, installId: UUID, score: Long, details: List<Int>, nowMs: Long): SubmitResult

    /**
     * Deletes every score of [board], those of banned installs too, and returns how many went. The board, the installs
     * and the bans stay.
     */
    fun clearScores(board: Board): Int

    /** The install's rank on [board] (1 is first), null when it has no score there or is banned. */
    fun rank(board: Board, installId: UUID): Int?

    /** [count] entries from rank `offset + 1`. */
    fun page(board: Board, offset: Int, count: Int): List<ScoreEntry>

    /** For the health check: false when the database does not answer. */
    fun ping(): Boolean
}

/** Details are a few game-defined integers (laps, combo, ...), stored as text. */
internal fun encodeDetails(details: List<Int>): String = details.joinToString(",")

internal fun decodeDetails(text: String): List<Int> =
    if (text.isEmpty()) emptyList() else text.split(',').mapNotNull { it.trim().toIntOrNull() }
