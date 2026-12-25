package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PrefabChildOrderUndoTest {
    @TempDir
    lateinit var project: File

    private val serializer by lazy { Serializer().apply { assetPaths.projectRoot = project } }
    private val service by lazy { PrefabService(serializer) }
    private val store by lazy { PrefabStore(serializer) }
    private val events = EventSystem()
    private val undoRedo = UndoRedoManager(events, mockk(relaxed = true))
    private val manager by lazy {
        SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true))
    }
    private val scene = Scene("Level")
    private val lamp = part("Lamp")
    private val file by lazy { File(project, "Assets/Prefabs/Crate.prefab") }
    private val a by lazy { service.instantiate(store.load(file)) }
    private val b by lazy { service.instantiate(store.load(file)) }
    private val order = PrefabOverrideKey.of("", PrefabOverrideKey.OBJECT, PrefabOverrideKey.ORDER)

    private fun part(name: String, x: Float = 0f) = GameObject(name).addComponent(Transform(Vector3f(x, 0f, 0f)))
    private fun GameObject.scale() = requireComponent<Transform>().scale
    private fun GameObject.places() = children.map { it.requireComponent<Transform>().translation.x.toInt() }
    private fun asset() = manager.findPrefab("crate").orFail()

    @BeforeEach
    fun open() {
        val root = part("Crate")
        listOf("Post", "Post", "Lock").forEachIndexed { i, name -> root.addChild(part(name, i + 1f)) }
        store.save(service.createAsset("crate", root), file)
        listOf(a, b, lamp).forEach(scene::addChild)
        manager.openScene(scene)
    }

    private fun move(go: GameObject, before: GameObject) =
        undoRedo.executeCommand(ReparentGameObjectCommand(go, a, scene, before))

    private fun reorderA() {
        move(a.children[1], a.children[0])
        move(lamp, a.children[1])
        assertEquals(listOf(2, 0, 1, 3), a.places())
    }

    private fun apply(instance: GameObject, keys: Collection<String>) =
        undoRedo.executeCommand(ApplyPrefabOverridesCommand(instance, keys, asset(), service, store, manager))

    private fun saved(): String {
        listOf(a, b).forEach { service.captureOverrides(it, asset()) }
        return serializer.encode(scene)
    }

    private fun assertUndoneTo(changed: String, start: String) {
        undoRedo.undo()
        assertEquals(changed, saved())
        undoRedo.undoTo(0)
        assertEquals(start, saved())
    }

    @Test
    fun ApplyFromAnotherInstance_KeepsTheOrder_AndUndoAndRedoFollow() {
        val start = saved()
        reorderA()
        b.children[2].scale().set(2f)

        apply(b, service.liveOverrides(b, asset()).keys)
        assertEquals(listOf(2, 0, 1, 3), a.places())
        assertEquals(Vector3f(2f), a.children[3].scale())

        undoRedo.undo()
        b.children[2].scale().set(1f)
        undoRedo.undoTo(0)
        assertEquals(start, saved())
        undoRedo.redoTo(0)
        assertEquals(listOf(2, 0, 1, 3), a.places())
    }

    @Test
    fun ApplyOnlyTheOrder_TheOtherInstanceFollows_AndSameNamedChildrenKeepTheirOwnChanges() {
        val start = saved()
        reorderA()
        val changed = saved()
        a.children[0].scale().set(4f)
        b.children[0].scale().set(5f)

        apply(a, listOf(order))

        assertEquals(listOf(2, 0, 1, 3), a.places())
        assertEquals(listOf(2, 1, 3), b.places())
        assertEquals(listOf(4f, 1f, 1f, 1f), a.children.map { it.scale().x })
        assertEquals(listOf(1f, 5f, 1f), b.children.map { it.scale().x })
        assertEquals(listOf(2, 1, 3), service.instantiate(asset()).places())

        undoRedo.undo()
        assertEquals(listOf(1, 2, 3), b.places())
        a.children[0].scale().set(1f)
        b.children[0].scale().set(1f)
        assertEquals(changed, saved())
        undoRedo.undoTo(0)
        assertEquals(start, saved())
    }

    @Test
    fun RevertTheOrder_GivesThePrefabsBack_AndUndoRestoresTheInstances() {
        val start = saved()
        reorderA()
        val changed = saved()

        undoRedo.executeCommand(RevertPrefabOverrideCommand(a, order, asset(), service) {})
        assertEquals(listOf(1, 2, 0, 3), a.places())

        assertUndoneTo(changed, start)
    }
}
