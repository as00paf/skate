package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ECS-34: undo entries made before a Revert rebuilt a prefab instance still apply to the rebuilt instance. */
class PrefabUndoByGuidTest {
    private val service = PrefabService(Serializer())
    private val asset = service.createAsset(
        "crate",
        GameObject("Crate").addComponent(Transform()).also { it.addChild(GameObject("Lid").addComponent(Transform())) },
    )
    private val undoRedo = UndoRedoManager(EventSystem(), mockk(relaxed = true))
    private val instance = service.instantiate(asset).also { Scene("Level").addChild(it) }

    private fun lid() = instance.children.single { it.name == "Lid" }
    private fun lidScale() = lid().getComponent<Transform>()!!.scale
    private fun rootTransform() = instance.getComponent<Transform>()!!

    @Test
    fun EditRevertThenUndo_TheEarlierEditsApplyToTheRebuiltInstance() {
        val lidBefore = TransformCommand.snapshot(lid().getComponent<Transform>()!!)
        undoRedo.executeCommand(TransformCommand(lid(), lidBefore, Transform(scale = Vector3f(2f))))
        undoRedo.executeCommand(SetComponentEnabledCommand(rootTransform(), false))
        undoRedo.executeCommand(RenameComponentCommand(rootTransform(), "Pose", rootTransform().name))
        val staleLid = lid()
        val keys = service.liveOverrides(instance, asset).keys

        undoRedo.executeCommand(RevertPrefabOverrideCommand(instance, keys, asset, service) {})
        assertEquals(Vector3f(1f), lidScale())
        assertTrue(rootTransform().enabled)

        undoRedo.undo() // the revert: rebuilt again with the edits as overrides
        assertNotSame(staleLid, lid())
        assertEquals(Vector3f(2f), lidScale())
        assertFalse(rootTransform().enabled)
        assertEquals("Pose", rootTransform().name)

        undoRedo.undo() // rename component
        assertEquals("Transform", rootTransform().name)
        undoRedo.undo() // enabled
        assertTrue(rootTransform().enabled)
        undoRedo.undo() // lid scale
        assertEquals(Vector3f(1f), lidScale())

        undoRedo.redo()
        assertEquals(Vector3f(2f), lidScale(), "redo applies to the rebuilt lid too")
    }
}
