package com.pafoid.skate.engine.platform

import com.pafoid.skate.testing.orFail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PlatformServicesTest {
    private val svc: PlatformServices = NoOpPlatformServices("tester")

    @Test
    fun Platform_NoOpReportsNoPlatformAndKeepsLocalState() {
        assertFalse(svc.isPlatformAvailable)
        assertEquals("tester", svc.localUserName)
        assertFalse(svc.achievements.isUnlocked("A"))
        assertTrue(svc.achievements.unlock("A"))
        assertTrue(svc.achievements.isUnlocked("A"))
        svc.achievements.clear("A")
        assertFalse(svc.achievements.isUnlocked("A"))

        assertEquals(7, svc.stats.getInt("s", 7))
        svc.stats.setInt("s", 3); svc.stats.setFloat("f", 1.5f)
        assertEquals(3, svc.stats.getInt("s")); assertEquals(1.5f, svc.stats.getFloat("f"))
        assertTrue(svc.stats.store())

        assertTrue(svc.richPresence.set("status", "skating"))
        svc.richPresence.clear()
    }

    @Test
    fun Platform_NoOpLeaderboardRanksAndDefersCallbacksToUpdate() {
        var done: Boolean? = null
        listOf(10, 50, 30).forEach { svc.leaderboards.submitScore("b", it) }
        svc.leaderboards.submitScore("b", 20) { done = it }
        assertNull(done)
        var top: List<LeaderboardEntry>? = null
        svc.leaderboards.fetchTop("b", 3) { top = it }
        svc.update()
        assertEquals(true, done)
        assertEquals(listOf(50, 30, 20), top.orFail().map { it.score })
        assertEquals(listOf(1, 2, 3), top.orFail().map { it.rank })

        var asc: List<LeaderboardEntry>? = null
        svc.leaderboards.fetchTop("b", 1, LeaderboardOrder.ASCENDING) { asc = it }
        svc.update()
        assertEquals(10, asc.orFail().single().score)
    }

    @Test
    fun Platform_NoOpUploadReportsBestRankAndRowsAroundTheUser() {
        val uploads = ArrayList<LeaderboardUpload>()
        svc.leaderboards.upload(LeaderboardSpec("u"), 30, listOf(1)) { uploads += it }
        svc.leaderboards.upload(LeaderboardSpec("u"), 10) { uploads += it }
        svc.leaderboards.upload(LeaderboardSpec("u"), 50) { uploads += it }
        var around: List<LeaderboardEntry>? = null
        svc.leaderboards.fetch(LeaderboardSpec("u"), LeaderboardRange.AROUND_USER, -1..1) { around = it }
        var none: List<LeaderboardEntry>? = null
        svc.leaderboards.fetch(LeaderboardSpec("empty"), LeaderboardRange.AROUND_USER, -1..1) { none = it }
        svc.update()
        assertEquals(listOf(LeaderboardUpload(true, true, 1), LeaderboardUpload(true, false, 2),
            LeaderboardUpload(true, true, 1)), uploads)
        assertEquals(listOf(50, 30), around.orFail().map { it.score })
        assertEquals(listOf(1), around.orFail()[1].details)
        assertTrue(around.orFail().all { it.isMe })
        assertEquals(emptyList(), none)
    }

    @Test
    fun Platform_NoOpLobbiesFailGracefully() {
        var created: LobbyInfo? = LobbyInfo(1, 1, 1); var joined: LobbyInfo? = LobbyInfo(1, 1, 1); var listed: List<LobbyInfo>? = null
        svc.lobbies.create(4, LobbyVisibility.PUBLIC) { created = it }
        svc.lobbies.join(42) { joined = it }
        svc.lobbies.list { listed = it }
        svc.update()
        assertNull(created); assertNull(joined); assertEquals(emptyList(), listed)
        assertNull(svc.lobbies.current)
        assertNull(svc.peerNetwork)
        assertFalse(svc.lobbies.setData("k", "v")); assertNull(svc.lobbies.getData("k"))
        assertFalse(svc.lobbies.openInviteDialog())
    }

    @Test
    fun PlatformLaunch_ReadsTheLobbyOfASteamInviteLaunch() {
        val args = listOf("-x", "+connect_lobby", "109775241000000001")
        assertEquals(109_775_241_000_000_001L, PlatformLaunch.connectLobby(args))
        assertNull(PlatformLaunch.connectLobby(emptyList()))
        assertNull(PlatformLaunch.connectLobby(listOf("+connect_lobby")))
        assertNull(PlatformLaunch.connectLobby(listOf("+connect_lobby", "abc")))
        assertNull(PlatformLaunch.connectLobby(listOf("+connect_lobby", "0")))
    }

    @Test
    fun PlatformFactory_UsesSteamWhenItInitializes() {
        val steam = NoOpPlatformServices("steam-like")
        val written = ArrayList<Long>()
        assertSame(steam, PlatformServicesFactory.create(STEAM_ON, steamEnabled = true, steam = { steam }, writeAppIdFile = { written += it; null }))
        assertEquals(listOf(480L), written)
    }

    @Test
    fun PlatformFactory_FollowsTheProjectSteamSettings() {
        val reasons = ArrayList<String>()
        val never = { error("must not be called") }
        PlatformServicesFactory.create(SteamSettings(), steam = never, writeAppIdFile = { never() }, onFallback = { reasons += it })
        PlatformServicesFactory.create(SteamSettings(enabled = true), steam = never, writeAppIdFile = { never() }, onFallback = { reasons += it })
        assertEquals(listOf("Steam off in the project settings", "Steam app ID not set"), reasons)
        try {
            PlatformSettings.steam = STEAM_ON
            val steam = NoOpPlatformServices("steam-like")
            assertSame(steam, PlatformServicesFactory.create(steamEnabled = true, steam = { steam }, writeAppIdFile = { null }))
        } finally {
            PlatformSettings.steam = SteamSettings()
        }
    }

    @Test
    fun PlatformFactory_AppIdFileNotWritten_WarnsAndStillTriesSteam() {
        val warnings = ArrayList<String>()
        val steam = NoOpPlatformServices("steam-like")
        val created = PlatformServicesFactory.create(
            STEAM_ON, steamEnabled = true, steam = { steam },
            writeAppIdFile = { "read-only" }, onWarning = { warnings += it },
        )
        assertSame(steam, created)
        assertEquals(listOf("read-only"), warnings)
    }

    @Test
    fun PlatformFactory_FallsBackWhenDisabledMissingOrBroken() {
        val reasons = ArrayList<String>()
        val off = PlatformServicesFactory.create(steamEnabled = false, steam = { error("must not be called") }, onFallback = { reasons += it })
        val none = PlatformServicesFactory.create(STEAM_ON, steamEnabled = true, writeAppIdFile = { null }, steam = { null }, onFallback = { reasons += it })
        val noClass = PlatformServicesFactory.create(STEAM_ON, steamEnabled = true, writeAppIdFile = { null }, steam = { throw NoClassDefFoundError("com/codedisaster/steamworks/SteamAPI") }, onFallback = { reasons += it })
        val noLink = PlatformServicesFactory.create(STEAM_ON, steamEnabled = true, writeAppIdFile = { null }, steam = { throw UnsatisfiedLinkError("steamworks4j") }, onFallback = { reasons += it })
        listOf(off, none, noClass, noLink).forEach { assertFalse(it.isPlatformAvailable); assertEquals("None", it.name) }
        assertEquals(4, reasons.size)
        assertTrue(reasons[2].contains("NoClassDefFoundError"))
    }

    @Test
    fun PlatformSystem_PumpsCallbacksEachFrameAndShutsDown() {
        var updates = 0; var down = false
        val delegate = NoOpPlatformServices()
        val counting = object : PlatformServices by delegate {
            override fun update() { updates++ }
            override fun shutdown() { down = true }
        }
        val sys = PlatformSystem(counting)
        sys.update(0.016f); sys.update(0.016f)
        sys.destroy()
        assertEquals(2, updates); assertTrue(down)
    }
}

private val STEAM_ON = SteamSettings(enabled = true, appId = 480)
