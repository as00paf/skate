package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.events.PostProcessAction
import com.pafoid.skate.editor.imgui.components.PostProcessGesture
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.PostProcessActionHandler
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessOverrides
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.post.PostProcessProfile
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-45 §5.3: post-processing edits are undoable commands, one per finished gesture. */
class PostProcessCommandsTest {

    private fun Scene.overrides(): PostProcessComponent? = components.firstOrNull { it is PostProcessComponent } as PostProcessComponent?

    @Test
    fun Defaults_ExecuteUndoRedo() {
        val config = PostProcessConfig()
        val after = PostProcessProfile(bloomIntensity = 0.6f, ssaoEnabled = true)
        val command = SetPostProcessDefaultsCommand(config, config.projectDefaults, after)

        command.execute()
        assertEquals(after, config.projectDefaults)
        command.undo()
        assertEquals(PostProcessProfile(), config.projectDefaults)
        command.execute()
        assertEquals(after, config.projectDefaults)
    }

    @Test
    fun Defaults_LiveEditedProfile_UndoesToTheStateBeforeTheGesture() {
        val config = PostProcessConfig()
        val before = config.projectDefaults
        config.projectDefaults = before.copy(bloomThreshold = 3f) // written live during the drag
        val command = SetPostProcessDefaultsCommand(config, before, config.projectDefaults)
        command.execute()
        command.undo()
        assertEquals(before, config.projectDefaults)
        assertTrue(SetPostProcessDefaultsCommand(config, before, before).isNoOp)
    }

    @Test
    fun Defaults_AreClamped() {
        val config = PostProcessConfig()
        SetPostProcessDefaultsCommand(config, config.projectDefaults, PostProcessProfile(fxaaStrength = 7f)).execute()
        assertEquals(1f, config.projectDefaults.fxaaStrength)
    }

    @Test
    fun Scene_AddEditRemove_AllUndoable() {
        val scene = Scene("s")
        val add = SetScenePostProcessCommand(scene, null, PostProcessOverrides())
        add.execute()
        val component = scene.overrides()!!
        assertSame(scene, component.gameObject)

        val edited = PostProcessOverrides(setOf(PostProcessParam.BLOOM_ENABLED), PostProcessProfile(bloomEnabled = false))
        val edit = SetScenePostProcessCommand(scene, component.state(), edited)
        edit.execute()
        assertEquals(edited, component.state())

        val remove = SetScenePostProcessCommand(scene, component.state(), null)
        remove.execute()
        assertNull(scene.overrides())

        remove.undo()
        assertSame(component, scene.overrides(), "the same component comes back")
        assertEquals(edited, component.state())
        edit.undo()
        assertEquals(PostProcessOverrides(), component.state())
        add.undo()
        assertNull(scene.overrides())
        add.execute()
        assertEquals(1, scene.components.count { it is PostProcessComponent })
    }

    @Test
    fun Gesture_KeepsTheStateFromBeforeItsFirstChange() {
        val gesture = PostProcessGesture<PostProcessProfile>()
        assertNull(gesture.finish(), "nothing open")
        gesture.changed(PostProcessProfile())
        gesture.changed(PostProcessProfile(bloomIntensity = 1f))
        assertTrue(gesture.isOpen)
        assertEquals(PostProcessProfile(), gesture.finish())
        assertFalse(gesture.isOpen)
        gesture.changed(PostProcessProfile(gammaValue = 2f))
        gesture.cancel()
        assertNull(gesture.finish())
    }

    @Test
    fun Handler_RunsEditsThroughTheUndoManager_AndSkipsNoOps() {
        val events = EventSystem()
        val undo = mockk<UndoRedoManager>()
        every { undo.executeCommand(any()) } answers { firstArg<Command>().execute() }
        val config = PostProcessConfig()
        PostProcessActionHandler(events, undo, config)
        val scene = Scene("s")

        events.publish(PostProcessAction.SetDefaults(PostProcessProfile(), PostProcessProfile()))
        verify(exactly = 0) { undo.executeCommand(any()) }

        events.publish(PostProcessAction.SetDefaults(PostProcessProfile(), PostProcessProfile(fxaaEnabled = false)))
        assertFalse(config.projectDefaults.fxaaEnabled)

        events.publish(PostProcessAction.SetScene(scene, null, PostProcessOverrides()))
        assertTrue(scene.overrides() != null)
        assertTrue(scene.isDirty)
        verify(exactly = 2) { undo.executeCommand(any()) }
    }

    @Test
    fun SceneCommand_UndoAndRedo_MarkTheSceneUnsaved() {
        // EDT-120 review: undo and redo change the scene file too, not only the first execute.
        val scene = Scene("s")
        val command = SetScenePostProcessCommand(scene, null, PostProcessOverrides())
        command.execute()
        scene.isDirty = false
        command.undo()
        assertTrue(scene.isDirty, "undo")
        scene.isDirty = false
        command.execute()
        assertTrue(scene.isDirty, "redo")
    }
}
