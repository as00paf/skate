package com.pafoid.skate.online.store

import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.util.UUID
import javax.sql.DataSource

/**
 * [Store] over Postgres with plain JDBC. The SQL is kept portable (no `ON CONFLICT`, times as epoch milliseconds) so
 * the tests run it on H2 in PostgreSQL mode. The schema comes from [Migrations].
 */
@Suppress("TooManyFunctions") // one per Store operation, plus the JDBC helpers
class PostgresStore(private val dataSource: DataSource) : Store {
    override fun gameExists(gameId: String) = read("SELECT 1 FROM games WHERE id = ?", gameId) { it.next() }

    override fun upsertGame(gameId: String, nowMs: Long) = tx { c -> ensureGame(c, gameId, nowMs) }

    override fun upsertBoard(board: Board, nowMs: Long) = tx { c ->
        ensureGame(c, board.gameId, nowMs)
        val updated = c.update(
            "UPDATE boards SET sort_asc = ?, min_score = ?, max_score = ?, display = ? WHERE game_id = ? AND id = ?",
            board.order == SortOrder.ASCENDING, board.minScore, board.maxScore, board.display, board.gameId, board.id,
        )
        if (updated == 0) {
            c.update(
                "INSERT INTO boards (game_id, id, sort_asc, min_score, max_score, display) VALUES (?, ?, ?, ?, ?, ?)",
                board.gameId, board.id, board.order == SortOrder.ASCENDING, board.minScore, board.maxScore,
                board.display,
            )
        }
    }

    override fun boards(gameId: String): List<Board> =
        read("SELECT $BOARD_COLUMNS FROM boards WHERE game_id = ? ORDER BY id", gameId) { rs ->
            buildList { while (rs.next()) add(board(rs)) }
        }

    override fun board(gameId: String, boardId: String): Board? =
        read("SELECT $BOARD_COLUMNS FROM boards WHERE game_id = ? AND id = ?", gameId, boardId) { rs ->
            if (rs.next()) board(rs) else null
        }

    override fun createInstall(id: UUID, gameId: String, tokenHash: String, name: String, nowMs: Long) {
        tx { c ->
            c.update(
                "INSERT INTO installs (id, game_id, token_hash, name, created_at, last_seen, banned) " +
                    "VALUES (?, ?, ?, ?, ?, ?, FALSE)",
                id, gameId, tokenHash, name, nowMs, nowMs,
            )
        }
    }

    override fun installByTokenHash(tokenHash: String): Install? =
        read("SELECT id, game_id, name, banned FROM installs WHERE token_hash = ?", tokenHash) { rs ->
            if (rs.next()) {
                Install(rs.getObject(1, UUID::class.java), rs.getString(2), rs.getString(3), rs.getBoolean(4))
            } else {
                null
            }
        }

    override fun rename(id: UUID, name: String) {
        tx { c -> c.update("UPDATE installs SET name = ? WHERE id = ?", name, id) }
    }

    override fun setInstallBanned(id: UUID, banned: Boolean): Boolean =
        tx { c -> c.update("UPDATE installs SET banned = ? WHERE id = ?", banned, id) > 0 }

    override fun setIpBanned(ip: String, banned: Boolean, nowMs: Long) = tx { c ->
        c.update("DELETE FROM ip_bans WHERE ip = ?", ip)
        if (banned) c.update("INSERT INTO ip_bans (ip, created_at) VALUES (?, ?)", ip, nowMs)
    }

    override fun ipBans(): Set<String> = read("SELECT ip FROM ip_bans") { rs ->
        buildSet { while (rs.next()) add(rs.getString(1)) }
    }

    /** Select for update, then update or insert; two first submits racing on the primary key retry once. */
    override fun submit(board: Board, installId: UUID, score: Long, details: List<Int>, nowMs: Long): SubmitResult =
        try {
            submitOnce(board, installId, score, details, nowMs)
        } catch (e: SQLException) {
            if (e.sqlState != Migrations.UNIQUE_VIOLATION) throw e
            submitOnce(board, installId, score, details, nowMs)
        }

    private fun submitOnce(board: Board, installId: UUID, score: Long, details: List<Int>, nowMs: Long) = tx { c ->
        c.update("UPDATE installs SET last_seen = ? WHERE id = ?", nowMs, installId)
        val old = c.query(
            "SELECT score FROM scores WHERE $SCORE_KEY FOR UPDATE",
            board.gameId, board.id, installId,
        ) { rs -> if (rs.next()) rs.getLong(1) else null }
        val text = encodeDetails(details)
        when {
            old == null -> {
                c.update(
                    "INSERT INTO scores (game_id, board_id, install_id, score, details, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?)",
                    board.gameId, board.id, installId, score, text, nowMs,
                )
                SubmitResult(score, improved = true)
            }
            board.order.better(score, old) -> {
                c.update(
                    "UPDATE scores SET score = ?, details = ?, updated_at = ? WHERE $SCORE_KEY",
                    score, text, nowMs, board.gameId, board.id, installId,
                )
                SubmitResult(score, improved = true)
            }
            else -> SubmitResult(old, improved = false)
        }
    }

    override fun clearScores(board: Board): Int =
        tx { c -> c.update("DELETE FROM scores WHERE game_id = ? AND board_id = ?", board.gameId, board.id) }

    override fun rank(board: Board, installId: UUID): Int? {
        val mine = read(
            "SELECT s.score, s.updated_at FROM scores s JOIN installs i ON i.id = s.install_id " +
                "WHERE s.game_id = ? AND s.board_id = ? AND s.install_id = ? AND i.banned = FALSE",
            board.gameId, board.id, installId,
        ) { rs -> if (rs.next()) rs.getLong(1) to rs.getLong(2) else null } ?: return null
        val op = if (board.order == SortOrder.ASCENDING) "<" else ">"
        val ahead = read(
            "SELECT COUNT(*) FROM scores s JOIN installs i ON i.id = s.install_id " +
                "WHERE s.game_id = ? AND s.board_id = ? AND i.banned = FALSE AND (s.score $op ? OR (s.score = ? AND " +
                "(s.updated_at < ? OR (s.updated_at = ? AND s.install_id < ?))))",
            board.gameId, board.id, mine.first, mine.first, mine.second, mine.second, installId,
        ) { rs -> rs.next(); rs.getInt(1) }
        return ahead + 1
    }

    override fun page(board: Board, offset: Int, count: Int): List<ScoreEntry> {
        val dir = if (board.order == SortOrder.ASCENDING) "ASC" else "DESC"
        return read(
            "SELECT s.install_id, i.name, s.score, s.details FROM scores s JOIN installs i ON i.id = s.install_id " +
                "WHERE s.game_id = ? AND s.board_id = ? AND i.banned = FALSE " +
                "ORDER BY s.score $dir, s.updated_at ASC, s.install_id ASC LIMIT ? OFFSET ?",
            board.gameId, board.id, count, offset,
        ) { rs ->
            buildList {
                while (rs.next()) {
                    val rank = offset + size + 1
                    val id = rs.getObject(1, UUID::class.java)
                    add(ScoreEntry(rank, id, rs.getString(2), rs.getLong(3), decodeDetails(rs.getString(4))))
                }
            }
        }
    }

    override fun ping(): Boolean = try {
        read("SELECT 1") { it.next() }
    } catch (_: SQLException) {
        false
    }

    private fun ensureGame(c: Connection, gameId: String, nowMs: Long) {
        val exists = c.query("SELECT 1 FROM games WHERE id = ?", gameId) { it.next() }
        if (!exists) c.update("INSERT INTO games (id, created_at) VALUES (?, ?)", gameId, nowMs)
    }

    private fun board(rs: ResultSet) = Board(
        gameId = rs.getString(1),
        id = rs.getString(2),
        order = if (rs.getBoolean(3)) SortOrder.ASCENDING else SortOrder.DESCENDING,
        minScore = rs.getLong(4),
        maxScore = rs.getLong(5),
        display = rs.getString(6),
    )

    private fun <T> read(sql: String, vararg args: Any, map: (ResultSet) -> T): T =
        dataSource.connection.use { c -> c.query(sql, *args, map = map) }

    /** Rolls back on any failure: turning auto-commit back on would otherwise commit half a transaction. */
    private fun <T> tx(block: (Connection) -> T): T = dataSource.connection.use { c ->
        c.autoCommit = false
        var committed = false
        try {
            block(c).also {
                c.commit()
                committed = true
            }
        } finally {
            if (!committed) c.rollback()
            c.autoCommit = true
        }
    }

    private companion object {
        const val BOARD_COLUMNS = "game_id, id, sort_asc, min_score, max_score, display"
        const val SCORE_KEY = "game_id = ? AND board_id = ? AND install_id = ?"

        fun Connection.prepare(sql: String, args: Array<out Any>): PreparedStatement =
            prepareStatement(sql).also { st -> args.forEachIndexed { i, a -> st.setObject(i + 1, a) } }

        fun Connection.update(sql: String, vararg args: Any): Int = prepare(sql, args).use { it.executeUpdate() }

        fun <T> Connection.query(sql: String, vararg args: Any, map: (ResultSet) -> T): T =
            prepare(sql, args).use { st -> st.executeQuery().use(map) }
    }
}
