package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.settings.ShadowQuality
import com.pafoid.skate.engine.settings.graphicsSettings
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ExportEditorChoicesTest {
    @TempDir
    lateinit var dir: File

    private val logger = mockk<LoggerService>(relaxed = true)

    private fun project(): Project {
        File(dir, "Scenes").mkdirs()
        val scene = File(dir, "Scenes/Main.scene").also { it.writeText("{}") }
        val file = File(dir, "Game.skateproject")
        val p = Project(
            name = "Game", projectPath = file.absolutePath, defaultScene = scene.absolutePath,
            scenesPath = listOf(scene.absolutePath), iconPath = EngineDefaults.Textures.APP_ICON,
            supportedLanguages = listOf("en", "fr"),
        )
        file.writeText(Serializer().encodeFile(FileKind.PROJECT, p))
        return p
    }

    private fun exporter(): ProjectExporter {
        val jar = File(dir, "fake-game.jar").also { it.writeText("jar") }
        return ProjectExporter(logger, launcherBuilder = TestLaunchers.fakeExe()) { GameJarSearch(jar, emptyList(), stale = false) }
    }

    @Test
    fun Export_WritesTheEditorsLanguageAndOptions_KeepingThePlayersOwn() {
        val p = project().apply { shadowQuality = ShadowQuality.LOW }
        GameSettingsStore(gameSettingsFileIn(dir), logger).update {
            it.copy(locale = "fr", localeChosen = true, options = mapOf("skate.controls" to "thps", "engine.frameRate" to "60"))
        }
        val out = File(dir, "Builds").apply { mkdirs() }
        GameSettingsStore(gameSettingsFileIn(out), logger).update { it.copy(options = mapOf("engine.frameRate" to "144")) }

        assertTrue(exporter().export(p).success)

        val game = GameSettingsStore(gameSettingsFileIn(out), logger).settings
        assertEquals("fr", game.startupLanguage)
        assertEquals(ShadowQuality.LOW.name, game.shadowQuality)
        assertEquals("fr", game.startLocale(p.supportedLanguages))
        assertEquals(mapOf("skate.controls" to "thps", "engine.frameRate" to "144"), game.options)
    }

    @Test
    fun Export_WritesMsaaSamples_OnlyWhenTheProjectSetsThem() {
        val project = project()
        val out = File(dir, "Builds").apply { mkdirs() }
        GameSettingsStore(gameSettingsFileIn(out), logger).update { it.copy(msaaSamples = 4) }

        assertTrue(exporter().export(project).success)
        val game = GameSettingsStore(gameSettingsFileIn(out), logger).settings
        assertNull(game.msaaSamples, "the number of an earlier export is gone")
        assertEquals(2, project.graphicsSettings(game).msaaSamples)
        assertEquals(0, project.graphicsSettings(game.copy(graphicsQuality = "LOW")).msaaSamples)

        project.msaaSamples = 8
        assertTrue(exporter().export(project).success)
        assertEquals(8, GameSettingsStore(gameSettingsFileIn(out), logger).settings.msaaSamples)
    }
}
