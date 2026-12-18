package com.pafoid.skate.online.store

import java.sql.Connection
import java.sql.SQLException
import javax.sql.DataSource

/**
 * Applies the versioned SQL files in `src/main/resources/db/` at startup, in order, and records each one in
 * `schema_version`. A new migration is a new file plus a line in [FILES]; a file is never edited once deployed.
 */
object Migrations {
    /** In order; version n is FILES[n - 1]. */
    val FILES = listOf("V1__schema.sql")

    /** Returns the versions it applied (empty when the schema was current). */
    fun apply(dataSource: DataSource, nowMs: Long = System.currentTimeMillis()): List<Int> {
        val applied = ArrayList<Int>()
        dataSource.connection.use { c ->
            c.createStatement().use {
                it.execute(
                    "CREATE TABLE IF NOT EXISTS schema_version (version INT PRIMARY KEY, applied_at BIGINT NOT NULL)",
                )
            }
            val done = current(c)
            for ((index, file) in FILES.withIndex()) {
                val version = index + 1
                if (version !in done && applyOne(c, version, file, nowMs)) applied += version
            }
        }
        return applied
    }

    private fun current(c: Connection): Set<Int> = c.createStatement().use { st ->
        st.executeQuery("SELECT version FROM schema_version").use { rs ->
            buildSet { while (rs.next()) add(rs.getInt(1)) }
        }
    }

    /**
     * The version row goes in first, in the same transaction: during a zero-downtime deploy two instances can start
     * at once, and the second one's insert fails on the primary key instead of running the DDL twice.
     */
    private fun applyOne(c: Connection, version: Int, file: String, nowMs: Long): Boolean {
        val sql = Migrations::class.java.getResourceAsStream("/db/$file")?.use { it.readBytes().decodeToString() }
            ?: error("missing migration db/$file")
        c.autoCommit = false
        try {
            c.prepareStatement("INSERT INTO schema_version (version, applied_at) VALUES (?, ?)").use {
                it.setInt(1, version)
                it.setLong(2, nowMs)
                it.executeUpdate()
            }
            c.createStatement().use { st -> statements(sql).forEach(st::execute) }
            c.commit()
            return true
        } catch (e: SQLException) {
            c.rollback()
            if (e.sqlState == UNIQUE_VIOLATION) return false
            throw e
        } finally {
            c.autoCommit = true
        }
    }

    /** Splits a migration file into statements: `--` comments dropped, `;` ends a statement. */
    internal fun statements(sql: String): List<String> =
        sql.lineSequence().map { it.substringBefore("--") }.joinToString("\n")
            .split(';').map { it.trim() }.filter { it.isNotEmpty() }

    internal const val UNIQUE_VIOLATION = "23505"
}
