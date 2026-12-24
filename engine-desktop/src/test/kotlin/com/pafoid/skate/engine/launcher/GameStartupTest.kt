package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.net.session.NetWorld
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.platform.Platform
import com.pafoid.skate.engine.platform.PlatformRuntime
import com.pafoid.skate.engine.platform.PlatformSystem
import com.pafoid.skate.engine.platform.SteamAchievement
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.FullscreenOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.PlayerSettings
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class GameStartupTest {

    private val dir: File = kotlin.io.path.createTempDirectory("startup").toFile()
    private val store = GameSettingsStore(gameSettingsFileIn(dir), LoggerService())
    private val project = Project(name = "P", projectPath = File(dir, "P.skateproject").path, defaultScene = "", scenesPath = emptyList())
        .apply { supportedLanguages = listOf("en", "fr"); startupLanguage = "en"; targetFps = 90 }

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
        LodSettings.reset()
        LodSettings.quality = { com.pafoid.skate.engine.render.post.PostProcessConfig.shared.quality }
    }

    @Test
    fun applyLod_UsesTheProjectsLodValues() {
        LodSettings.quality = { PostProcessQuality.LOW }
        GameStartup.applyLod(project.apply { lodErrorScale = 1.5f; lodBias = 1 })
        assertEquals(LodSettings.Values(pixelErrorScale = 1.5f, bias = 1), LodSettings.current(), "the project's, not Low's")

        GameStartup.applyLod(project.apply { lodErrorScale = 100f; lodBias = -9 })
        assertEquals(LodSettings.MAX_SCALE, LodSettings.pixelErrorScale)
        assertEquals(GraphicsSettings.MIN_LOD_BIAS, LodSettings.bias, "clamped as the editor clamps them")
    }

    @Test
    fun applyLod_WithoutProjectValues_FollowsTheQualityTier() {
        LodSettings.pixelErrorScale = 3f
        LodSettings.bias = 2
        GameStartup.applyLod(project.apply { lodErrorScale = null; lodBias = null })
        assertNull(LodSettings.pixelErrorScale)
        assertNull(LodSettings.bias)
        LodSettings.quality = { PostProcessQuality.LOW }
        assertEquals(LodSettings.defaults(PostProcessQuality.LOW), LodSettings.current())
        LodSettings.quality = { PostProcessQuality.ULTRA }
        assertEquals(LodSettings.defaults(PostProcessQuality.ULTRA), LodSettings.current())

        GameStartup.applyLod(project.apply { lodErrorScale = 0.5f })
        assertEquals(LodSettings.Values(0.5f, LodSettings.defaults(PostProcessQuality.ULTRA).bias), LodSettings.current(), "each value on its own")
        GameStartup.applyLod(null)
        assertEquals(LodSettings.defaults(PostProcessQuality.ULTRA), LodSettings.current(), "no project: the tier's")
    }

    @Test
    fun applyLanguage_StartsInTheExportedStartupLanguage() {
        store.update { it.copy(startupLanguage = "fr") }
        GameStartup.applyLanguage(project, store)
        assertEquals("fr", store.settings.locale)
        assertEquals(listOf("en", "fr"), store.settings.supportedLanguages)
    }

    @Test
    fun applyLanguage_KeepsThePlayersChoice_AcrossLaunches() {
        store.update { it.copy(startupLanguage = "fr", locale = "en", localeChosen = true) }
        GameStartup.applyLanguage(project, store)
        assertEquals("en", store.settings.locale, "before GUI-20 every launch reset it to the startup language")
    }

    @Test
    fun installFrameRate_ReplacesTheEngineRowInPlace_AndAppliesTheSavedChoice() {
        val options = GameOptions()
        options.register(FrameRateOption.option(FrameLimiter(), projectFps = 0))
        options.register(com.pafoid.skate.engine.ui.GameOption("other", listOf("x"), "x", { it }, {}))
        store.update { it.copy(options = mapOf(FrameRateOption.OPTION_ID to "30")) }
        val limiter = FrameLimiter()

        GameStartup.installFrameRate(options, limiter, project, store)

        assertEquals(listOf(FrameRateOption.OPTION_ID, "other"), options.all.map { it.id })
        assertEquals(30, limiter.targetFps)
        options.all.first().apply(FrameRateOption.PROJECT)
        assertEquals(90, limiter.targetFps, "Game default is the project's cap")
    }

    private fun automation(width: Int? = null, hidden: Boolean = false) = GameAutomationConfig(
        seconds = 1.0, scene = null, hidden = hidden, width = width, height = null, input = null,
        logFile = File(dir, "log.txt"), frameTimesFile = File(dir, "frames.txt"),
    )

    @Test
    fun installFullscreen_RegistersTheDisplayRow_AndChoosingAValueSwitchesTheWindowAndSaves() {
        val options = GameOptions()
        val applied = mutableListOf<Boolean>()
        val switch = GameFullscreen(store, initial = true) { applied += it }
        project.fullscreen = true

        assertTrue(GameStartup.installFullscreen(options, project, switch, automation = null))

        val row = options.all.single { it.id == FullscreenOption.OPTION_ID }
        assertEquals("true", row.default, "the project's fullscreen until the player chooses")
        row.apply(FullscreenOption.FULLSCREEN)
        assertTrue(applied.isEmpty(), "the scene-load apply of the current state leaves the window alone")
        PlayerSettings(options, store = { store }).choose(mapOf(row to FullscreenOption.WINDOWED))
        assertEquals(listOf(false), applied)
        assertFalse(switch.enabled)
        assertEquals("false", GameSettingsStore(store.file, LoggerService()).settings.options[GameFullscreen.OPTION_ID])
    }

    @Test
    fun installFullscreen_ASceneLoadedBeforeTheSettingsAttach_KeepsTheSavedWindowedChoice() {
        store.update { it.copy(options = mapOf(FullscreenOption.OPTION_ID to FullscreenOption.WINDOWED)) }
        project.fullscreen = true
        val options = GameOptions()
        val switch = GameFullscreen(store, GameFullscreen.startFullscreen(store.settings, project.fullscreen)) {}
        GameStartup.installFullscreen(options, project, switch, automation = null)
        var attached: GameSettingsStore? = null
        val menu = PauseMenuSystem(setFrozen = {}, options = options, settings = { attached })

        menu.init(Scene("Level"))
        attached = store
        menu.settingsChanged()

        assertFalse(switch.enabled)
        val nextLaunch = GameSettingsStore(store.file, LoggerService()).settings
        assertFalse(GameFullscreen.startFullscreen(nextLaunch, project.fullscreen))
    }

    @Test
    fun installFullscreen_UnderAnAutomationThatForcesAWindow_HasNoDisplayRow() {
        val switch = GameFullscreen(store, initial = false) {}
        for (config in listOf(automation(width = 640), automation(hidden = true))) {
            val options = GameOptions()
            assertFalse(GameStartup.installFullscreen(options, project, switch, config))
            assertFalse(FullscreenOption.OPTION_ID in options)
        }
        val options = GameOptions()
        val installed = GameStartup.installFullscreen(options, project, switch, automation())
        assertTrue(installed, "an automation without a size keeps it")
        assertTrue(FullscreenOption.OPTION_ID in options)
    }

    @Test
    fun startPlatform_CreatesTheServicesFromTheProjectsSteamSettings() {
        project.steam = SteamSettings(enabled = true, appId = 480, achievements = listOf(SteamAchievement("FIRST_KICKFLIP")))
        val created = mutableListOf<SteamSettings>()
        val systems = mutableListOf<System>()
        val runtime = PlatformRuntime({ systems += it }, { systems -= it }) { created += it; NoOpPlatformServices("fake") }
        try {
            val services = GameStartup.startPlatform(project, runtime)
            assertEquals(listOf(project.steam), created)
            assertEquals(services, (systems.single() as PlatformSystem).services)
            assertEquals(services, Platform.services)
        } finally {
            runtime.shutdown()
            Platform.services = NoOpPlatformServices()
        }
    }

    @Test
    fun startPlatform_FromASteamInvite_JoinsTheLobbyOnceTheSessionStarted() {
        val logs = mutableListOf<String>()
        val systems = mutableListOf<System>()
        val runtime = PlatformRuntime(
            { systems += it }, { systems -= it },
            net = { services ->
                val world = NetWorld(loadScene = { _, opened -> opened(true); true })
                NetSession(services, world, log = { logs += it })
            },
        ) { NoOpPlatformServices("fake") }
        try {
            GameStartup.startPlatform(project, runtime, listOf("+connect_lobby", "109775240950000001"))
            assertTrue(logs.any { it.startsWith("joinLobby refused") }, "the no-op platform has no lobbies: $logs")
            logs.clear()
            runtime.stop()
            GameStartup.startPlatform(project, runtime, listOf("--other"))
            assertEquals(emptyList<String>(), logs, "no invite, no join")
        } finally {
            runtime.shutdown()
            Platform.services = NoOpPlatformServices()
        }
    }

    @Test
    fun runWithSplash_ShowsTheProjectsSplashBeforeTheGameLoopRuns() {
        project.apply { splashPath = "Textures/splash.png"; splashSeconds = 2.5f }
        val calls = mutableListOf<String>()
        GameStartup.runWithSplash(project, { path, seconds -> calls += "splash $path $seconds"; true }) { calls += "run" }
        assertEquals(listOf("splash Textures/splash.png 2.5", "run"), calls)
    }

    @Test
    fun runWithSplash_WithoutASplash_StillRunsTheGame() {
        project.apply { splashPath = ""; splashSeconds = 0f }
        val calls = mutableListOf<String>()
        GameStartup.runWithSplash(project, { path, seconds -> calls += "splash '$path' $seconds"; false }) { calls += "run" }
        assertEquals(listOf("splash '' 0.0", "run"), calls, "the renderer decides a blank path shows none")
    }
}
