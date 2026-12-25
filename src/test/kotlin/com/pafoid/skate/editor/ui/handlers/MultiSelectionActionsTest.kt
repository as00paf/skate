package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.imgui.DeleteObjectsDialog
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.ClipboardService
import com.pafoid.skate.editor.systems.SceneObjects
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiSelectionActionsTest {
    private val events = EventSystem()
    private val undo = UndoRedoManager(events, mockk(relaxed = true))
    private val scene = Scene("Main")
    private val clipboard = mockk<ClipboardService>(relaxed = true)
    private val dialog = DeleteObjectsDialog(mockk<StringManager>(relaxed = true))
    private val sceneManager = mockk<SceneManager>(relaxed = true) { every { currentScene } returns scene }
    private val sceneObjects: SceneObjects

    private fun obj(name: String, x: Float = 0f, parent: GameObject = scene) =
        GameObject(name).also { it.addComponent(Transform(translation = Vector3f(x, 0f, 0f))); parent.addChild(it) }

    private val a = obj("A", 1f)
    private val b = obj("B", 3f)
    private val c = obj("C", 5f)
    private val target = obj("Target")
    private val bChild = obj("BChild", parent = b)

    init {
        val engine = mockk<Engine>(relaxed = true) {
            every { eventSystem } returns events
            every { this@mockk.sceneManager } returns this@MultiSelectionActionsTest.sceneManager
            every { gameObjectManager } returns GameObjectManager().also { it.init(scene) }
            every { serializer } returns Serializer()
        }
        val session = EditorSession(engine, mockk(relaxed = true), undo)
        sceneObjects = SceneObjects(session, clipboard, { null }) { targets, scene ->
            targets.forEach { dialog.confirmation.request(it, scene) }
        }
    }

    private fun names(list: List<GameObject>) = list.map { it.name }

    @Test
    fun Delete_ConfirmsTheWholeSelectionAndUndoesInOneStep() {
        scene.setSelection(listOf(a, b, bChild))
        sceneObjects.delete(a, scene)
        assertEquals(listOf("A", "B"), dialog.confirmation.pending.map { it.gameObject.name })
        dialog.confirmation.confirm().let { sceneObjects.deleteNow(it.map { r -> r.gameObject }, scene) }
        assertEquals(listOf("C", "Target"), names(scene.children))
        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertEquals(listOf("A", "B", "C", "Target"), names(scene.children))
        assertEquals(listOf(bChild), b.children)
    }

    @Test
    fun Delete_OnAnUnselectedObjectDeletesOnlyIt() {
        scene.setSelection(listOf(a, b))
        sceneObjects.cut(c)
        assertEquals(listOf("A", "B", "Target"), names(scene.children))
    }

    @Test
    fun Duplicate_CopiesEverySelectedObjectAndSelectsTheCopies() {
        scene.setSelection(listOf(a, c))
        sceneObjects.duplicate(c)
        assertEquals(listOf("A (Copy)", "C (Copy)"), names(scene.selectedGameObjects))
        assertEquals(6, scene.children.size)
        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertEquals(4, scene.children.size)
        assertEquals(listOf(a, c), scene.selectedGameObjects)
    }

    @Test
    fun Reparent_DraggingASelectedRowMovesTheSelection() {
        scene.setSelection(listOf(a, b, bChild))
        sceneObjects.reparent(b, target)
        assertEquals(listOf("A", "B"), names(target.children))
        assertEquals(listOf(bChild), b.children)
        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertEquals(listOf("A", "B", "C", "Target"), names(scene.children))
    }

    @Test
    fun Reparent_SkipsAMoveIntoItself() {
        scene.setSelection(listOf(a, target))
        sceneObjects.reparent(a, target)
        assertEquals(listOf("A"), names(target.children))
        assertEquals(1, undo.getUndoCount())
    }

    @Test
    fun Copy_TakesTheSelectionRoots() {
        val copied = slot<List<GameObject>>()
        every { clipboard.copy(capture(copied)) } returns Unit
        scene.setSelection(listOf(b, bChild, c))
        sceneObjects.copy(c)
        assertEquals(listOf("B", "C"), names(copied.captured))
    }

    @Test
    fun Paste_AddsEveryObjectKeepingTheirOffsets() {
        val p = GameObject("P").apply { addComponent(Transform(translation = Vector3f(10f, 0f, 0f))) }
        val q = GameObject("Q").apply { addComponent(Transform(translation = Vector3f(12f, 0f, 0f))) }
        every { clipboard.pasteAll() } returns listOf(p, q)
        sceneObjects.paste()
        verify(exactly = 1) { sceneManager.resolveReferences(p) }
        verify(exactly = 1) { sceneManager.resolveReferences(q) }
        assertEquals(0f, p.requireComponent<Transform>().translation.x)
        assertEquals(2f, q.requireComponent<Transform>().translation.x)
        assertEquals(listOf(p, q), scene.selectedGameObjects)
        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertTrue(p.parent == null && q.parent == null)
        verify(exactly = 1) { clipboard.pasteAll() }
    }
}
