package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.scene.CreateGameObjectCommand
import com.pafoid.skate.editor.commands.scene.DeleteGameObjectCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PrefabInstanceChangesUndoTest {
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
    private val objects = GameObjectManager().also { it.scene = scene }
    private val a by lazy { instance() }
    private val b by lazy { instance() }

    private fun instance() = service.instantiate(store.load(File(project, "Assets/Prefabs/Crate.prefab")))
    private fun GameObject.child(name: String) = children.single { it.name == name }
    private fun GameObject.transform() = requireComponent<Transform>()

    private fun open() {
        val root = GameObject("Crate").addComponent(Transform()).addComponent(AudioComponent())
        root.addChild(GameObject("Lid").addComponent(Transform()))
        root.child("Lid").addChild(GameObject("Hinge").addComponent(Transform()))
        store.save(service.createAsset("crate", root), File(project, "Assets/Prefabs/Crate.prefab"))
        listOf(a, b).forEach(scene::addChild)
        manager.openScene(scene)
    }

    private fun changeA() {
        undoRedo.executeCommand(CreateGameObjectCommand(GameObject("Lamp"), scene, objects, a.child("Lid")))
        undoRedo.executeCommand(AddComponentCommand(a, { PointLightComponent(intensity = 6f) }, mockk(relaxed = true)))
        undoRedo.executeCommand(DeleteGameObjectCommand(a.child("Lid").child("Hinge"), scene, objects))
        undoRedo.executeCommand(RemoveComponentCommand(a.requireComponent<AudioComponent>()))
    }

    private fun applyScaleOfB() {
        b.transform().scale.set(2f)
        apply(b)
    }

    private fun apply(instance: GameObject) {
        val asset = manager.findPrefab("crate").orFail()
        val keys = service.liveOverrides(instance, asset).keys.toList()
        undoRedo.executeCommand(ApplyPrefabOverridesCommand(instance, keys, asset, service, store, manager))
    }

    private fun revertA() {
        val asset = manager.findPrefab("crate").orFail()
        val keys = service.liveOverrides(a, asset).keys.toList()
        undoRedo.executeCommand(RevertPrefabOverrideCommand(a, keys, asset, service) {})
    }

    private fun saved(): String {
        val asset = manager.findPrefab("crate").orFail()
        listOf(a, b).forEach { service.captureOverrides(it, asset) }
        return serializer.encode(scene)
    }

    private fun assertChanged() {
        assertEquals(listOf("Lamp"), a.child("Lid").children.map { it.name })
        assertEquals(6f, a.requireComponent<PointLightComponent>().intensity)
        assertNull(a.getComponent<AudioComponent>())
    }

    @Test
    fun ApplyFromAnotherInstance_KeepsTheChanges_AndUndoGoesBackToTheStart() {
        open()
        val start = saved()
        changeA()
        val changed = saved()

        applyScaleOfB()
        assertChanged()
        assertEquals(Vector3f(2f), a.transform().scale)

        undoRedo.undo()
        b.transform().scale.set(1f)
        assertEquals(changed, saved())
        undoRedo.undoTo(0)
        assertEquals(start, saved())

        undoRedo.redoTo(0)
        assertChanged()
    }

    @Test
    fun ApplyTheChangesThemselves_TheOtherInstanceFollows_AndUndoGoesBackToTheStart() {
        open()
        val start = saved()
        changeA()
        val changed = saved()

        apply(a)

        assertChanged()
        assertEquals(listOf("Lamp"), b.child("Lid").children.map { it.name })
        assertEquals(6f, b.requireComponent<PointLightComponent>().intensity)
        assertNull(b.getComponent<AudioComponent>())
        assertEquals(emptySet<String>(), service.liveOverrides(a, manager.findPrefab("crate").orFail()).keys)

        undoRedo.undo()
        assertEquals(changed, saved())
        undoRedo.undoTo(0)
        assertEquals(start, saved())
    }

    @Test
    fun RevertTheChanges_AndUndoGoesBackToTheStart() {
        open()
        val start = saved()
        changeA()
        val changed = saved()

        revertA()
        assertEquals(start, saved())

        undoRedo.undo()
        assertEquals(changed, saved())
        undoRedo.undoTo(0)
        assertEquals(start, saved())
    }

    @Test
    fun RemoveComponentThenUndo_KeepsTheOtherComponents() {
        open()
        val start = saved()

        undoRedo.executeCommand(RemoveComponentCommand(a.transform()))
        undoRedo.undo()

        assertEquals(start, saved())
    }
}
