package com.pafoid.skate.editor.settings

import com.pafoid.skate.editor.commands.project.SetProjectLodCommand
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.settings.graphicsSettings

/**
 * REN-53: Project Settings › Graphics edits the terrain and water LOD (REN-76 `LodSettings`): an error scale and a
 * level bias, each following the graphics quality until set. They are saved with the project, applied at once, kept in
 * range, and each change is one undo step.
 */
class ProjectLodSettingsTest {
    private fun project() = Project(name = "p", projectPath = "p.skateproject", defaultScene = "s", scenesPath = emptyList())

    @AfterEach
    fun restore() {
        LodSettings.reset()
        LodSettings.quality = { com.pafoid.skate.engine.render.post.PostProcessConfig.shared.quality }
    }

    @Test
    fun Overrides_ApplyAtOnce_AndUndoGoesBackToTheQualityValue() {
        val project = project()
        LodSettings.quality = { PostProcessQuality.LOW }
        project.graphicsSettings().applyToEngine()
        assertEquals(LodSettings.Values(2f, 0), LodSettings.current(), "nothing set: the Low tier's values")

        val command = SetProjectLodCommand(project, 0.5f, 1)
        command.execute()
        assertEquals(0.5f, project.lodErrorScale)
        assertEquals(1, project.lodBias)
        assertEquals(LodSettings.Values(0.5f, 1), LodSettings.current())

        command.undo()
        assertNull(project.lodErrorScale)
        assertNull(project.lodBias)
        assertEquals(LodSettings.Values(2f, 0), LodSettings.current())
    }

    @Test
    fun Values_AreKeptInRange_AndAnUnchangedValueIsNoStep() {
        val project = project()
        SetProjectLodCommand(project, 100f, -9).execute()
        assertEquals(LodSettings.MAX_SCALE, project.lodErrorScale)
        assertEquals(GraphicsSettings.MIN_LOD_BIAS, project.lodBias)
        assertTrue(SetProjectLodCommand(project, 100f, -9).isNoOp)
        assertFalse(SetProjectLodCommand(project, null, -9).isNoOp, "reset to the quality's value")
        assertEquals(1f, GraphicsSettings.sanitizeLodScale(Float.NaN))
        assertEquals(LodSettings.Values(0.75f, 0), GraphicsSettings.lodDefaults(GraphicsQuality.ULTRA))
    }

    @Test
    fun Overrides_AreSavedWithTheProject_AndOlderProjectsFollowTheQuality() {
        val serializer = Serializer()
        val saved = project().apply { lodErrorScale = 1.5f; lodBias = -1 }
        val kind = com.pafoid.skate.engine.assets.serialization.FileKind.PROJECT
        val loaded = serializer.decodeFile<Project>(kind, serializer.encodeFile(kind, saved))
        assertEquals(1.5f, loaded.lodErrorScale)
        assertEquals(-1, loaded.lodBias)

        val older = serializer.encode(project()).replace(Regex(""","?\s*"lod(ErrorScale|Bias)"\s*:\s*[^,}]+"""), "")
        assertFalse(older.contains("lodErrorScale"))
        val fromOlder = serializer.decode<Project>(older)
        assertNull(fromOlder.lodErrorScale)
        assertNull(fromOlder.lodBias)
    }

    @Test
    fun TheEditorHandler_MakesOneUndoStep() {
        val events = com.pafoid.skate.engine.core.EventSystem(mockk(relaxed = true))
        val undo = com.pafoid.skate.editor.systems.UndoRedoManager(events, mockk(relaxed = true))
        val project = project()
        val projects = mockk<com.pafoid.skate.editor.systems.ProjectManager>(relaxed = true) {
            io.mockk.every { currentProject } returns project
        }
        val engine = mockk<com.pafoid.skate.engine.core.Engine>(relaxed = true) { io.mockk.every { eventSystem } returns events }
        com.pafoid.skate.editor.ui.handlers.ProjectActionHandler(engine, projects, mockk(relaxed = true), undo, mockk(relaxed = true))
        events.publish(ProjectEvent.SetLodRequested(1.25f, null))
        events.publish(ProjectEvent.SetLodRequested(1.25f, null))
        assertEquals(1, undo.getUndoCount(), "the same value again is no new step")
        assertEquals(1.25f, project.lodErrorScale)
        undo.undo()
        assertNull(project.lodErrorScale)
    }

    @Test
    fun Strings_ExistInEnglishAndFrench() {
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        val keys = listOf("lod_error_scale", "lod_bias").flatMap { listOf("settings.project.graphics.$it", "settings.project.graphics.$it.desc") } +
            listOf("settings.project.graphics.lod.from_quality", "command.SetProjectLodCommand")
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            keys.forEach { assertFalse(strings.getString(it).startsWith("!!"), "$locale $it") }
            assertFalse(strings.getString("settings.project.graphics.lod.from_quality").contains('%'), "it is put in a printf format")
        }
    }
}
