package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * A destroyed object that is not a direct child of the scene leaves its parent's children after a frame, in Play and
 * in edit mode, and a save does not write it.
 */
class DestroyNestedChildTest {
    private val cube = GameObject("Cube")
    private val child = GameObject("Child")
    private val grandchild = GameObject("Grandchild")
    private val scene = Scene("Level").apply {
        addChild(cube)
        cube.addChild(child)
    }
    private val systems = SystemManager().apply {
        addSystem(GameObjectManager())
        loadScene(scene)
        start()
    }
    private val serializer = Serializer()

    private fun frame() = systems.update(1f / 60f)

    private fun assertChildSwept() {
        assertFalse(child in cube.children, "the destroyed child leaves its parent's children")
        assertNull(child.parent, "the destroyed child is detached")
    }

    @Test
    fun DestroyNestedChild_InPlay_LeavesParentAfterAFrame() {
        scene.isRunning = true
        frame()

        child.destroy()
        frame()

        assertChildSwept()
    }

    @Test
    fun DestroyNestedChild_InEditMode_LeavesParentAfterAFrame_AndIsNotSaved() {
        child.destroy()
        frame()

        assertChildSwept()
        val saved = serializer.decodeFile<Scene>(FileKind.SCENE, serializer.encodeFile(FileKind.SCENE, scene))
        assertEquals(listOf("Cube"), saved.children.map { it.name })
        assertEquals(emptyList<String>(), saved.children[0].children.map { it.name }, "the save drops the child")
    }

    @Test
    fun DestroyNestedChild_SavedBeforeTheSweep_IsNotWritten() {
        child.destroy()

        val saved = serializer.decodeFile<Scene>(FileKind.SCENE, serializer.encodeFile(FileKind.SCENE, scene))

        assertEquals(emptyList<String>(), saved.children[0].children.map { it.name })
    }

    @Test
    fun DestroyDeepDescendant_IsSweptAndTheRestOfTheTreeStays() {
        child.addChild(grandchild)
        val sibling = GameObject("Sibling").also(cube::addChild)
        scene.isRunning = true

        grandchild.destroy()
        frame()

        assertEquals(listOf(child, sibling), cube.children)
        assertEquals(emptyList<GameObject>(), child.children)
        assertNull(grandchild.parent)
    }

    @Test
    fun EditMode_SweepsButDoesNotUpdateObjects() {
        var updates = 0
        val ticking = object : GameObject("Ticking") {
            override fun update(dt: Float) {
                updates++
            }
        }
        scene.addChild(ticking)

        frame()
        assertEquals(0, updates, "objects wait for Play")

        scene.isRunning = true
        frame()
        assertEquals(1, updates)
    }
}
