package com.pafoid.skate.engine.platform

import com.pafoid.skate.engine.ecs.systems.System
import org.junit.jupiter.api.AfterEach
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** NET-13: platform services for one run, created from the project's Steam settings. */
class PlatformRuntimeTest {
    private val systems = ArrayList<System>()
    private val created = ArrayList<SteamSettings>()
    private val shutdowns = ArrayList<PlatformServices>()

    private fun services() = object : PlatformServices by NoOpPlatformServices("fake") {
        override fun shutdown() { shutdowns += this }
    }

    private fun runtime() = PlatformRuntime({ systems += it }, { systems -= it }) { settings -> created += settings; services() }

    @AfterEach
    fun reset() {
        PlatformSettings.steam = SteamSettings()
        Platform.services = NoOpPlatformServices()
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
    fun Stop_UnregistersShutsDownAndRestoresTheFallback_Once() {
        val runtime = runtime()
        val services = runtime.start(SteamSettings())
        runtime.stop()
        runtime.stop()

        assertTrue(systems.isEmpty())
        assertEquals(listOf(services), shutdowns)
        assertFalse(runtime.isRunning); assertNull(runtime.services)
        assertEquals("None", Platform.services.name)
    }

    @Test
    fun SecondStart_StopsThePreviousRun() {
        val runtime = runtime()
        val first = runtime.start(SteamSettings())
        val second = runtime.start(SteamSettings())
        assertEquals(listOf(first), shutdowns)
        assertSame(second, Platform.services)
        assertEquals(1, systems.size)
    }

    @Test
    fun RealFactory_SteamOffInTheProject_FallsBackWithAReason() {
        val reasons = ArrayList<String>()
        val runtime = PlatformRuntime({ systems += it }, { systems -= it }, onFallback = { reasons += it })
        val services = runtime.start(SteamSettings())
        assertFalse(services.isPlatformAvailable)
        assertEquals(listOf("Steam off in the project settings"), reasons)
        runtime.stop()
    }
}
