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
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class MoveWithPrefabInstanceTest {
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
    private val lamp = obj("Lamp", Vector3f(5f, 0f, 0f))
    private val file by lazy { File(project, "Assets/Prefabs/Crate.prefab") }
    private val a by lazy { service.instantiate(store.load(file)) }
    private val b by lazy { service.instantiate(store.load(file)) }

    private fun obj(name: String, at: Vector3f = Vector3f()) = GameObject(name).addComponent(Transform(at))
    private fun GameObject.child(name: String) = children.single { it.name == name }
    private fun names(parent: GameObject) = parent.children.map { it.name }

    @BeforeEach
    fun open() {
        val root = obj("Crate")
        listOf("Lid", "Handle", "Lock").forEach { root.addChild(obj(it, Vector3f(0f, 1f, 0f))) }
        store.save(service.createAsset("crate", root), file)
        a.requireComponent<Transform>().apply { translation.set(2f, 0f, 3f); rotation.set(0f, 90f, 0f) }
        listOf(a, b, lamp).forEach(scene::addChild)
        manager.openScene(scene)
    }

    private fun move(go: GameObject, parent: GameObject, before: GameObject? = null) =
        undoRedo.executeCommand(ReparentGameObjectCommand(go, parent, scene, before))

    private fun applyScaleOfBsLid() {
        b.child("Lid").requireComponent<Transform>().scale.set(2f)
        val asset = manager.findPrefab("crate").orFail()
        val keys = service.liveOverrides(b, asset).keys.toList()
        undoRedo.executeCommand(ApplyPrefabOverridesCommand(b, keys, asset, service, store, manager))
    }

    private fun saved(): String {
        val asset = manager.findPrefab("crate").orFail()
        listOf(a, b).forEach { service.captureOverrides(it, asset) }
        return serializer.encode(scene)
    }

    private fun assertPlace(expected: Matrix4f, go: GameObject) =
        assertTrue(expected.equals(go.worldMatrix(), 1e-4f), "expected\n$expected\nwas\n${go.worldMatrix()}")

    @Test
    fun MovedIntoAndOutOfAnInstance_StaysInPlaceWhenThePrefabChanges_AndUndoGoesBackToTheStart() {
        val start = saved()
        val lock = a.child("Lock")
        val lampPlace = lamp.worldMatrix()
        val lockPlace = lock.worldMatrix()
        move(lamp, a, a.child("Handle"))
        move(lock, scene)
        assertPlace(lampPlace, lamp)
        assertPlace(lockPlace, lock)

        applyScaleOfBsLid()

        assertEquals(listOf("Lid", "Lamp", "Handle"), names(a))
        assertPlace(lampPlace, a.child("Lamp"))
        assertPlace(lockPlace, scene.child("Lock"))
        assertEquals(Vector3f(2f), a.child("Lid").requireComponent<Transform>().scale)

        undoRedo.undo()
        b.child("Lid").requireComponent<Transform>().scale.set(1f)
        undoRedo.undoTo(0)
        assertEquals(start, saved())
    }

    @Test
    fun MovedToAnotherParentInsideAnInstance_StaysThereWhenThePrefabChanges() {
        val lock = a.child("Lock")
        val place = lock.worldMatrix()
        move(lock, a.child("Handle"))
        applyScaleOfBsLid()
        assertEquals(listOf("Lid", "Handle"), names(a))
        assertPlace(place, a.child("Handle").child("Lock"))
    }
}
