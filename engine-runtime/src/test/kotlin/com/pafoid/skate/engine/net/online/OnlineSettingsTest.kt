package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.online.FakeLeaderboardService.Companion.LAPS
import com.pafoid.skate.engine.net.online.FakeLeaderboardService.Companion.POINTS
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnlineSettingsTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `settings use the service's wire names in the project file`() {
        val settings = OnlineSettings("https://skate-online.onrender.com", "crashbang", listOf(LAPS))
        val text = Json.encodeToString(OnlineSettings.serializer(), settings)
        assertTrue("\"order\":\"ascending\"" in text && "\"display\":\"timeMs\"" in text, text)
        assertEquals(settings, Json.decodeFromString(OnlineSettings.serializer(), text))
        assertEquals(OnlineSettings(), Json.decodeFromString(OnlineSettings.serializer(), "{}"))
    }

    @Test
    fun `issues name each problem and a broken service setup keeps the game local`() {
        assertEquals(emptyList(), OnlineSettings().issues())
        assertFalse(OnlineSettings().usesService)
        assertTrue(OnlineSettings("https://x.example", "crashbang").usesService)
        assertEquals(listOf(OnlineSettingsIssue.SERVICE_URL_INVALID), OnlineSettings("ftp://x", "g").issues())
        assertEquals(listOf(OnlineSettingsIssue.GAME_ID_INVALID), OnlineSettings("https://x.example", "").issues())
        assertFalse(OnlineSettings("https://x.example", "").usesService)
        val boards = listOf(LAPS, LAPS, OnlineBoard("bad id"), OnlineBoard("b", minScore = 5, maxScore = 1))
        assertEquals(listOf(OnlineSettingsIssue.BOARD_ID_INVALID, OnlineSettingsIssue.BOARD_ID_DUPLICATE,
            OnlineSettingsIssue.BOARD_BOUNDS_INVALID), OnlineSettings(leaderboards = boards).issues())
    }

    @Test
    fun `pending scores keep the best per board, up to the cap`() {
        var id = OnlineIdentity()
        id = id.withPending(PendingScore("laps", 70_000), LAPS)
        id = id.withPending(PendingScore("laps", 72_000), LAPS)
        id = id.withPending(PendingScore("laps", 65_000), LAPS)
        id = id.withPending(PendingScore("points", 10), POINTS)
        id = id.withPending(PendingScore("points", 5), POINTS)
        assertEquals(listOf(PendingScore("laps", 65_000), PendingScore("points", 10)), id.pending)
        repeat(OnlineIdentity.MAX_PENDING + 5) {
            id = id.withPending(PendingScore("b$it", 1), POINTS.copy(id = "b$it"))
        }
        assertEquals(OnlineIdentity.MAX_PENDING, id.pending.size)
        assertEquals("b5", id.pending.first().board, "the oldest are dropped")
    }

    @Test
    fun `the identity survives a restart and a damaged file starts a new one`() {
        val store = OnlineIdentityStore(dir)
        val identity = OnlineIdentity("Ada", mapOf("https://a.example/games/g" to ServiceInstall("id", "tok")),
            listOf(PendingScore("laps", 1_500, listOf(2), 9)))
        store.save(identity)
        assertEquals(identity, OnlineIdentityStore(dir).load())
        File(dir, OnlineIdentityStore.FILE_NAME).writeText("[")
        val errors = mutableListOf<String>()
        assertEquals(OnlineIdentity(), OnlineIdentityStore(dir) { errors += it }.load())
        assertEquals(1, errors.size)
        assertEquals(OnlineIdentity(), OnlineIdentityStore(null).load())
    }

    @Test
    fun `an install belongs to one address and game`() {
        val key = OnlineSettings("https://a.example/", "g").serviceKey
        assertEquals(key, OnlineSettings(" https://a.example", "g").serviceKey)
        val others = listOf("https://b.example" to "g", "http://a.example" to "g", "https://a.example" to "h")
        assertEquals(3, others.map { (url, game) -> OnlineSettings(url, game).serviceKey }.filter { it != key }.size)
    }

    @Test
    fun `a new name waits for every service that has not taken it`() {
        val both = OnlineIdentity("Ada", mapOf("a" to ServiceInstall("1", "t1"), "b" to ServiceInstall("2", "t2")))
        val renamed = both.renamed("Grace", "a", waiting = false)
        assertEquals("Grace", renamed.name)
        assertEquals(mapOf("a" to false, "b" to true), renamed.installs.mapValues { it.value.renamePending })
        val again = renamed.renamed("Grace", "a", waiting = true).renamed("Grace", "b", waiting = false)
        assertEquals(mapOf("a" to true, "b" to false), again.installs.mapValues { it.value.renamePending })
    }

    @Test
    fun `names follow the service's rules`() {
        assertEquals("Ada Lovelace", PlayerNames.clean("  Ada \t Lovelace "))
        assertNull(PlayerNames.clean("ab"))
        assertNull(PlayerNames.clean("a".repeat(17)))
        assertNull(PlayerNames.clean("Ada!"))
        assertEquals("Zoé_9-.", PlayerNames.clean("Zoé_9-."))
        val generated = PlayerNames.random(Random(1))
        assertTrue(Regex("Player-[0-9A-Z]{4}").matches(generated), generated)
        assertEquals(generated, PlayerNames.clean(generated))
    }
}
