package com.pafoid.skate.game

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.platform.Platform
import com.pafoid.skate.engine.platform.PlatformRuntime
import com.pafoid.skate.engine.platform.PlatformSystem
import com.pafoid.skate.engine.platform.SteamAchievement
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.File
import com.pafoid.skate.engine.ui.gameSettingsFileIn

/** GUI-20: GameMain's start-up steps that shape the pause menu. */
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

    /** NET-13: the exported game starts the platform services from its project's Steam settings. */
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
}
