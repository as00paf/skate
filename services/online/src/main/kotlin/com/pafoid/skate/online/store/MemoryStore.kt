package com.pafoid.skate.online.store

import java.util.UUID

/** In-memory [Store] for the tests and for running the service locally without a database. */
@Suppress("TooManyFunctions") // one per Store operation
class MemoryStore : Store {
    private class Row(var score: Long, var details: List<Int>, var updatedAt: Long)

    private val games = HashMap<String, Long>()
    private val boards = LinkedHashMap<Pair<String, String>, Board>()
    private val installs = HashMap<UUID, Install>()
    private val byToken = HashMap<String, UUID>()
    private val scores = HashMap<Pair<String, String>, HashMap<UUID, Row>>()
    private val ipBans = HashSet<String>()

    @Synchronized override fun gameExists(gameId: String) = gameId in games

    @Synchronized override fun upsertGame(gameId: String, nowMs: Long) {
        games.putIfAbsent(gameId, nowMs)
    }

    @Synchronized override fun upsertBoard(board: Board, nowMs: Long) {
        upsertGame(board.gameId, nowMs)
        boards[board.gameId to board.id] = board
    }

    @Synchronized override fun boards(gameId: String) = boards.values.filter { it.gameId == gameId }.sortedBy { it.id }

    @Synchronized override fun board(gameId: String, boardId: String) = boards[gameId to boardId]

    @Synchronized override fun createInstall(id: UUID, gameId: String, tokenHash: String, name: String, nowMs: Long) {
        require(id !in installs && tokenHash !in byToken) { "install $id exists" }
        installs[id] = Install(id, gameId, name, banned = false)
        byToken[tokenHash] = id
    }

    @Synchronized override fun installByTokenHash(tokenHash: String) = byToken[tokenHash]?.let { installs[it] }

    @Synchronized override fun rename(id: UUID, name: String) {
        installs[id]?.let { installs[id] = it.copy(name = name) }
    }

    @Synchronized override fun setInstallBanned(id: UUID, banned: Boolean): Boolean {
        val install = installs[id] ?: return false
        installs[id] = install.copy(banned = banned)
        return true
    }

    @Synchronized override fun setIpBanned(ip: String, banned: Boolean, nowMs: Long) {
        if (banned) ipBans += ip else ipBans -= ip
    }

    @Synchronized override fun ipBans(): Set<String> = ipBans.toSet()

    @Synchronized override fun submit(
        board: Board,
        installId: UUID,
        score: Long,
        details: List<Int>,
        nowMs: Long,
    ): SubmitResult {
        val rows = scores.getOrPut(board.gameId to board.id) { HashMap() }
        val row = rows[installId]
        if (row != null && !board.order.better(score, row.score)) return SubmitResult(row.score, improved = false)
        rows[installId] = Row(score, details, nowMs)
        return SubmitResult(score, improved = true)
    }

    @Synchronized override fun clearScores(board: Board): Int = scores.remove(board.gameId to board.id)?.size ?: 0

    @Synchronized override fun rank(board: Board, installId: UUID): Int? {
        val index = ranked(board).indexOfFirst { it.first == installId }
        return if (index < 0) null else index + 1
    }

    @Synchronized override fun page(board: Board, offset: Int, count: Int): List<ScoreEntry> =
        ranked(board).drop(offset).take(count).mapIndexed { i, (id, row) ->
            ScoreEntry(offset + i + 1, id, installs.getValue(id).name, row.score, row.details)
        }

    override fun ping() = true

    /** The board's entries in rank order. UUIDs compare as text, the byte order Postgres uses. */
    private fun ranked(board: Board): List<Pair<UUID, Row>> {
        val rows = scores[board.gameId to board.id] ?: return emptyList()
        val scoreOrder = if (board.order == SortOrder.ASCENDING) {
            compareBy<Pair<UUID, Row>> { it.second.score }
        } else {
            compareByDescending { it.second.score }
        }
        return rows.entries.filter { installs[it.key]?.banned == false }.map { it.key to it.value }
            .sortedWith(scoreOrder.thenBy { it.second.updatedAt }.thenBy { it.first.toString() })
    }
}
