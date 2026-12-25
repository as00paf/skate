package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiEditing
import com.pafoid.skate.engine.ui.UiTree
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HierarchyMoveOpsTest {
    private val undo = UndoRedoManager(EventSystem(), mockk(relaxed = true))
    private val session = EditorSession(mockk<Engine>(relaxed = true), mockk(relaxed = true), undo)
    private val scene = Scene("Main")

    private fun obj(name: String, parent: GameObject = scene, transform: Transform? = Transform()) =
        GameObject(name).also { go -> transform?.let { go.addComponent(it) }; parent.addChild(go) }

    private fun element(name: String, parent: GameObject, x: Float) = GameObject(name).also {
        it.addComponent(UIElementComponent(x = x, y = 10f, width = 50f, height = 20f))
        parent.addChild(it)
    }

    private fun targets(vararg objects: GameObject) = EntityOps.Targets.of(scene, objects.toList())
    private fun names(parent: GameObject) = parent.children.joinToString("") { it.name }
    private fun saved() = Serializer().encode(scene)

    private fun reorder(sibling: GameObject, after: Boolean, vararg moved: GameObject) =
        EntityOps.reorder.run(session, EntityOps.Reorder(targets(*moved), sibling, after = after))

    private fun assertPlace(expected: Matrix4f, go: GameObject) {
        val place = go.worldMatrix()
        assertTrue(expected.equals(place, 1e-3f), "expected\n$expected\nwas\n$place")
    }

    @Test
    fun Reparent_BelowTurnedAndScaledParents_StaysInPlace_UndoAndRedo() {
        val outer = obj("Outer", transform = Transform(Vector3f(4f, 0f, 1f), Vector3f(2f), Vector3f(0f, 60f, 0f)))
        val inner = obj("Inner", outer, Transform(Vector3f(1f, 2f, 3f), Vector3f(0.5f), Vector3f(30f, 0f, 45f)))
        val turned = Transform(Vector3f(-3f, 1f, 0f), Vector3f(1f, 2f, 3f), Vector3f(5f, 6f, 7f))
        val shelf = obj("Shelf", transform = turned)
        val folder = obj("Folder", transform = null)
        val inFolder = obj("InFolder", folder, Transform(Vector3f(9f, 0f, 0f)))
        val shelfPlace = shelf.worldMatrix()
        val folderPlace = inFolder.worldMatrix()
        val start = saved()

        EntityOps.reparent.run(session, EntityOps.Reparent(targets(shelf, folder), inner))
        assertSame(inner, shelf.parent)
        assertPlace(shelfPlace, shelf)
        assertPlace(folderPlace, inFolder)
        val moved = saved()

        undo.undo()
        assertEquals(start, saved())
        undo.redo()
        assertEquals(moved, saved())
    }

    @Test
    fun Reparent_KeepLocal_KeepsTheNumbers() {
        val rack = obj("Rack", transform = Transform(Vector3f(4f, 0f, 0f)))
        val shelf = obj("Shelf", transform = Transform(Vector3f(-3f, 1f, 0f)))
        EntityOps.reparent.run(session, EntityOps.Reparent(targets(shelf), rack, keepLocal = true))
        assertEquals(Vector3f(-3f, 1f, 0f), shelf.requireComponent<Transform>().translation)
        assertEquals(Vector3f(1f, 1f, 0f), shelf.worldPosition)
    }

    @Test
    fun Reparent_AUiElement_StaysWhereItIsOnTheCanvas() {
        val canvas = GameObject("Canvas").addComponent(UICanvasComponent()).also(scene::addChild)
        val panel = element("Panel", canvas, 300f)
        panel.requireComponent<UIElementComponent>().apply { width = 400f; height = 200f }
        val button = element("Button", canvas, 100f)
        button.requireComponent<UIElementComponent>().anchors(0.5f, 0.5f, 0.5f, 0.5f)
        val place = UiEditing.currentRect(button).orFail()
        val start = saved()

        EntityOps.reparent.run(session, EntityOps.Reparent(targets(button), panel))
        assertSame(panel, button.parent)
        assertEquals(place, UiEditing.currentRect(button))
        undo.undo()
        assertEquals(start, saved())
    }

    @Test
    fun Reorder_OrderIsSaved_UndoAndRedo() {
        val (a, b, c) = "ABC".map { obj(it.toString()) }
        val d = obj("D")
        reorder(b, false, d)
        assertEquals("ADBC", names(scene))
        assertEquals("ADBC", names(Serializer().decode<Scene>(saved())))
        reorder(c, true, a)
        assertEquals("DBCA", names(scene))
        undo.undo()
        undo.undo()
        assertEquals("ABCD", names(scene))
        undo.redo()
        assertEquals("ADBC", names(scene))
        reorder(d, true, a)
        assertEquals("DABC", names(scene))
    }

    @Test
    fun Reorder_SeveralKeepTheirOrder_AndMovingToTheSamePlaceIsNoStep() {
        val (a, b, c) = "ABC".map { obj(it.toString()) }
        val d = obj("D")
        reorder(d, true, c, a)
        assertEquals("BDAC", names(scene))
        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertEquals("ABCD", names(scene))

        reorder(b, true, b, c)
        reorder(a, false, a)
        reorder(a, true, b)
        assertEquals("ABCD", names(scene))
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun Reorder_UnderAnotherParent_StaysInPlace_AndNeverGoesIntoItself() {
        val rack = obj("Rack", transform = Transform(Vector3f(4f, 0f, 0f), Vector3f(2f), Vector3f(0f, 90f, 0f)))
        val first = obj("1", rack)
        val second = obj("2", rack)
        val box = obj("B", transform = Transform(Vector3f(-3f, 1f, 0f)))
        val place = box.worldMatrix()
        reorder(second, false, box)
        assertEquals("1B2", names(rack))
        assertPlace(place, box)

        reorder(first, false, rack)
        assertSame(scene, rack.parent)
        assertEquals(1, undo.getUndoCount())
    }

    @Test
    fun Reorder_AUiElement_ChangesWhatIsDrawnOnTop() {
        val canvas = GameObject("Canvas").addComponent(UICanvasComponent()).also(scene::addChild)
        val back = element("Back", canvas, 0f)
        val front = element("Front", canvas, 5f)
        fun drawn() = UiTree.elements(canvas).map { it.go.name }
        assertEquals(listOf("Back", "Front"), drawn())
        reorder(front, true, back)
        assertEquals(listOf("Front", "Back"), drawn())
    }
}
