package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.ui.windows.project.steamIssueKey
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.platform.PlatformSettings
import com.pafoid.skate.engine.platform.SteamAchievement
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.platform.SteamSettingsIssue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Properties

/** NET-11: Project Settings > Steam. */
class SteamSettingsCommandTest {
    @TempDir
    lateinit var dir: File

    @AfterEach
    fun reset() {
        PlatformSettings.steam = SteamSettings()
    }

    private fun project(path: String = "P/P.skateproject") = Project(name = "P", projectPath = path, defaultScene = "Main.scene", scenesPath = emptyList())

    @Test
    fun Command_AppliesToTheProjectAndPlatformSettings_AndUndoes() {
        val project = project()
        val settings = SteamSettings(enabled = true, appId = 480)
        val command = SetSteamSettingsCommand(project, settings)

        command.execute()
        assertEquals(settings, project.steam)
        assertEquals(settings, PlatformSettings.steam)

        command.undo()
        assertEquals(SteamSettings(), project.steam)
        assertEquals(SteamSettings(), PlatformSettings.steam)
        assertTrue(SetSteamSettingsCommand(project, SteamSettings()).isNoOp)
    }

    @Test
    fun Project_SavesAndReadsTheSteamSettings() {
        val serializer = Serializer()
        val file = File(dir, "P.skateproject")
        val settings = SteamSettings(enabled = true, appId = 480, achievements = listOf(SteamAchievement("FIRST_KICKFLIP", "Land one")))
        file.writeText(serializer.encodeFile(FileKind.PROJECT, project(file.absolutePath).apply { steam = settings }))

        assertEquals(settings, ProjectFileReader.read(serializer, file).steam)
    }

    @Test
    fun EveryIssue_HasAnEnglishAndFrenchString() {
        listOf("network.properties", "network_fr.properties").forEach { name ->
            val strings = Properties().apply {
                File(Assets.Strings.EDITOR_STRINGS, name).reader(Charsets.UTF_8).use { load(it) }
            }
            SteamSettingsIssue.entries.forEach { assertTrue(strings.containsKey(steamIssueKey(it)), "$name: ${steamIssueKey(it)}") }
        }
    }
}
