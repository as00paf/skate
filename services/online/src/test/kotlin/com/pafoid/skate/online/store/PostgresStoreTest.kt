package com.pafoid.skate.online.store

import org.h2.jdbcx.JdbcDataSource
import java.util.UUID
import javax.sql.DataSource
import kotlin.test.Test
import kotlin.test.assertEquals

/** H2 in PostgreSQL mode, one fresh in-memory database per test. */
fun h2(): DataSource = JdbcDataSource().apply {
    setURL("jdbc:h2:mem:${UUID.randomUUID()};MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
}

class PostgresStoreTest : StoreContract() {
    private val dataSource = h2().also { Migrations.apply(it) }
    override val store = PostgresStore(dataSource)
}

class MigrationsTest {
    @Test
    fun Apply_RunsEachVersionOnce() {
        val ds = h2()
        assertEquals(listOf(1), Migrations.apply(ds))
        assertEquals(emptyList(), Migrations.apply(ds))
        val tables = ds.connection.use { c ->
            c.createStatement().executeQuery(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public' ORDER BY table_name",
            ).use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
        }
        assertEquals(listOf("boards", "games", "installs", "ip_bans", "schema_version", "scores"), tables)
    }

    @Test
    fun Statements_DropCommentsAndSplitOnSemicolons() {
        val sql = "-- head\nCREATE TABLE a (x INT); -- tail\n\nCREATE INDEX i ON a (x);\n"
        assertEquals(listOf("CREATE TABLE a (x INT)", "CREATE INDEX i ON a (x)"), Migrations.statements(sql))
    }

    @Test
    fun EveryMigrationFile_IsListed() {
        val dir = java.io.File("src/main/resources/db")
        assertEquals(dir.list().orEmpty().sorted(), Migrations.FILES.sorted())
    }
}

class JdbcSettingsTest {
    @Test
    fun Parse_RenderConnectionString() {
        val s = JdbcSettings.parse("postgresql://skate_online:p%40ss:w@dpg-abc-a:5433/skate_online?sslmode=require")
        assertEquals("jdbc:postgresql://dpg-abc-a:5433/skate_online?sslmode=require", s.url)
        assertEquals("skate_online", s.user)
        assertEquals("p@ss:w", s.password)
        assertEquals(false, "p@ss" in s.toString(), "the password never reaches the log")
    }

    @Test
    fun Parse_DefaultPortAndJdbcUrls() {
        assertEquals("jdbc:postgresql://host:5432/db", JdbcSettings.parse("postgres://u:p@host/db").url)
        assertEquals(JdbcSettings("jdbc:postgresql://h/db", null, null), JdbcSettings.parse("jdbc:postgresql://h/db"))
        kotlin.test.assertFailsWith<IllegalArgumentException> { JdbcSettings.parse("mysql://h/db") }
    }
}
