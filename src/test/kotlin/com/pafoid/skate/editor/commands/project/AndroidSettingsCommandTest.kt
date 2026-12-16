package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.CommandNames
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.project.Project
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AndroidSettingsCommandTest {
    @TempDir
    lateinit var dir: File

    private fun project(path: String = "P/P.skateproject") = Project(name = "P", projectPath = path, defaultScene = "Main.scene", scenesPath = emptyList())

    @Test
    fun Command_SetsTheProjectsAndroidSettings_AndUndoes() {
        val project = project()
        val settings = AndroidSettings("com.studio.game", "keys/release.jks", "upload")
        val command = SetAndroidSettingsCommand(project, settings)
        assertFalse(command.isNoOp)

        command.execute()
        assertEquals(settings, project.android)
        assertFalse(project.android.usesDebugKeystore)

        command.undo()
        assertEquals(AndroidSettings(), project.android)
        assertTrue(project.android.usesDebugKeystore)
        assertTrue(SetAndroidSettingsCommand(project, AndroidSettings()).isNoOp)
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        assertEquals("Set Android Settings", CommandNames.displayName(command, strings))
    }

    @Test
    fun Project_SavesAndReadsTheAndroidSettings_WithoutPasswords() {
        val serializer = Serializer()
        val file = File(dir, "P.skateproject")
        val settings = AndroidSettings("com.studio.game", "keys/release.jks", "upload")
        file.writeText(serializer.encodeFile(FileKind.PROJECT, project(file.absolutePath).apply { android = settings }))

        assertEquals(settings, ProjectFileReader.read(serializer, file).android)
        assertFalse(file.readText().contains("password", ignoreCase = true))
    }
}
