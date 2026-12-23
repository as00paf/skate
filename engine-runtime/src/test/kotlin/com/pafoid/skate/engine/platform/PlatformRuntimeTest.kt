package com.pafoid.skate.engine.platform

import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.net.online.LeaderboardSubmit
import com.pafoid.skate.engine.net.online.Online
import com.pafoid.skate.engine.net.online.OnlineBoard
import com.pafoid.skate.engine.net.online.OnlineConfig
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.net.session.NetSessionFrameSystem
import com.pafoid.skate.engine.net.session.NetSessionSystem
import com.pafoid.skate.engine.net.session.NetStatus
import com.pafoid.skate.engine.net.session.NetWorld
import org.junit.jupiter.api.AfterEach
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Platform services for each run, created from the project's Steam settings, Steam kept between runs. */
class PlatformRuntimeTest {
    private val systems = ArrayList<System>()
    private val created = ArrayList<SteamSettings>()
    private val shutdowns = ArrayList<PlatformServices>()
    private val warnings = ArrayList<String>()

    /** Services as Steam ([steam] true) or the no-op fallback; records shutdowns. */
    private fun services(steam: Boolean) = object : PlatformServices by NoOpPlatformServices("fake") {
        override val isPlatformAvailable = steam
        override fun shutdown() { shutdowns += this }
    }

    private fun runtime(online: Boolean = false, steam: (SteamSettings) -> Boolean = { it.startsSteam }) =
        PlatformRuntime({ systems += it }, { systems -= it }, onWarning = { warnings += it },
            startOnline = online) { settings ->
            created += settings
            services(steam(settings))
        }

    @AfterEach
    fun reset() {
        PlatformSettings.steam = SteamSettings()
        Platform.services = NoOpPlatformServices()
        Platform.session = null
        OnlineConfig.settings = OnlineSettings()
        Online.shutdown()
    }

    @Test
    fun Start_WithANetSession_StepsANewOneEachRun_StopLeavesIt() {
        val made = ArrayList<Pair<NetSession, PlatformServices>>()
        val runtime = PlatformRuntime({ systems += it }, { systems -= it }, net = { services ->
            val world = NetWorld(loadScene = { _, opened -> opened(true); true })
            NetSession(services, world).also { made += it to services }
        }) { services(false) }

        val services = runtime.start()
        val (session, over) = made.single()
        assertSame(services, over, "over the run's own services")
        assertSame(session, Platform.session)
        assertSame(session, systems.filterIsInstance<NetSessionSystem>().single().session)
        assertSame(session, systems.filterIsInstance<NetSessionFrameSystem>().single().session)

        runtime.stop()
        assertEquals(null, Platform.session)
        assertTrue(systems.none { it is NetSessionSystem || it is NetSessionFrameSystem })
        assertEquals(NetStatus.OFFLINE, session.status)

        runtime.start()
        assertEquals(2, made.size, "a new session per run")
        assertSame(made.last().first, Platform.session)
        runtime.shutdown()
        assertEquals(null, Platform.session)
    }

    @Test
    fun Start_StartsTheOnlineServicesFromTheProject_ShutdownEndsThem() {
        OnlineConfig.settings = OnlineSettings(leaderboards = listOf(OnlineBoard("points")))
        val runtime = runtime(online = true)
        runtime.start()
        val first = Online.leaderboards
        runtime.stop()
        runtime.start()
        assertSame(first, Online.leaderboards, "kept between runs")
        var answer: LeaderboardSubmit? = null
        first.submit("points", 3) { answer = it }
        val deadline = java.lang.System.currentTimeMillis() + 5_000
        while (answer == null && java.lang.System.currentTimeMillis() < deadline) {
            systems.filterIsInstance<PlatformSystem>().single().update(0f)
            Thread.sleep(5)
        }
        assertEquals(LeaderboardSubmit(true, false, 1, true), answer, "the platform pump delivers online callbacks")
        runtime.shutdown()
        assertNotSame(first, Online.leaderboards)
    }

    @Test
    fun Start_WithoutSteam_TheSessionUsesThePlayersLeaderboardName() {
        assertEquals("fake", sessionName(steam = true))
        assertTrue(Regex("Player-[0-9A-Z]{4}").matches(sessionName(steam = false)))
    }

    private fun sessionName(steam: Boolean): String {
        val runtime = PlatformRuntime({ systems += it }, { systems -= it }, net = { services ->
            NetSession(services, NetWorld(loadScene = { _, opened -> opened(true); true }))
        }) { services(steam) }
        runtime.start()
        val session = checkNotNull(Platform.session) { "no session" }
        val name = session.players.local.name
        assertEquals(name, session.defaultName())
        if (!steam) {
            Online.leaderboards.setName("Ada")
            val deadline = java.lang.System.currentTimeMillis() + 5_000
            while (session.defaultName() != "Ada" && java.lang.System.currentTimeMillis() < deadline) Thread.sleep(5)
            assertEquals("Ada", session.defaultName())
        }
        runtime.shutdown()
        return name
    }

    @Test
    fun Start_CreatesFromTheSettings_RegistersThePumpAndPublishesTheServices() {
        val settings = SteamSettings(enabled = true, appId = 480)
        val runtime = runtime()
        val services = runtime.start(settings)

        assertEquals(listOf(settings), created)
        assertSame(services, assertIs<PlatformSystem>(systems.single()).services)
        assertSame(services, Platform.services)
        assertSame(services, runtime.services)
    }

    @Test
    fun Start_DefaultsToTheOpenProjectsSettings() {
        PlatformSettings.steam = SteamSettings(enabled = true, appId = 12345)
        runtime().start()
        assertEquals(listOf(PlatformSettings.steam), created)
    }

    @Test
    fun SecondRun_ReusesRunningSteam_StopKeepsIt_ShutdownReleasesItOnce() {
        val steam = SteamSettings(enabled = true, appId = 480)
        val runtime = runtime()
        val first = runtime.start(steam)
        runtime.stop()
        assertTrue(systems.isEmpty())
        assertFalse(runtime.isRunning)
        assertTrue(shutdowns.isEmpty(), "Stop leaves Steam running")

        val second = runtime.start(steam)
        assertSame(first, second)
        assertEquals(1, created.size, "Steam is initialized once per process")
        assertEquals(1, systems.size)

        runtime.shutdown()
        runtime.shutdown()
        assertEquals(listOf(first), shutdowns)
        assertTrue(systems.isEmpty())
        assertNull(runtime.services)
        assertEquals("None", Platform.services.name)
    }

    @Test
    fun ChangedSteamSettingsWhileSteamRuns_KeepSteamAndWarn() {
        val runtime = runtime()
        val first = runtime.start(SteamSettings(enabled = true, appId = 480))
        runtime.stop()
        assertSame(first, runtime.start(SteamSettings(enabled = true, appId = 999)))
        assertEquals(1, warnings.size)
        runtime.stop()
        runtime.start(SteamSettings(enabled = true, appId = 480, achievements = listOf(SteamAchievement("A"))))
        assertEquals(1, warnings.size)
    }

    @Test
    fun WithoutSteam_EachRunRetries() {
        var steamUp = false
        val runtime = runtime { steamUp }
        val settings = SteamSettings(enabled = true, appId = 480)
        val fallback = runtime.start(settings)
        runtime.stop()
        steamUp = true
        val steam = runtime.start(settings)
        assertEquals(2, created.size)
        assertEquals(listOf(fallback), shutdowns)
        assertTrue(steam.isPlatformAvailable)
    }

    @Test
    fun RealFactory_SteamOffInTheProject_FallsBackWithAReason() {
        val reasons = ArrayList<String>()
        val runtime = PlatformRuntime({ systems += it }, { systems -= it }, onFallback = { reasons += it })
        val services = runtime.start(SteamSettings())
        assertFalse(services.isPlatformAvailable)
        assertEquals(listOf("Steam off in the project settings"), reasons)
        runtime.shutdown()
    }

    @Test
    fun RealFactory_ReadOnlyWorkingFolder_IsAWarning() {
        val warned = ArrayList<String>()
        val factoryWarning = "Steam: could not write steam_appid.txt"
        val runtime = PlatformRuntime({ systems += it }, { systems -= it }, onWarning = { warned += it }) { settings ->
            PlatformServicesFactory.create(settings, steamEnabled = true, steam = { null }, writeAppIdFile = { factoryWarning }, onWarning = { warned += it })
        }
        runtime.start(SteamSettings(enabled = true, appId = 480))
        assertEquals(listOf(factoryWarning), warned)
        runtime.shutdown()
    }
}
