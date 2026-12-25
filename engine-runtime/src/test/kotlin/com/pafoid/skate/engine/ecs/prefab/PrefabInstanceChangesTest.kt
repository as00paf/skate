package com.pafoid.skate.engine.ecs.prefab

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
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PrefabInstanceChangesTest {
    @TempDir
    lateinit var project: File

    @TempDir
    lateinit var scenes: File

    private val serializer by lazy { Serializer().apply { assetPaths.projectRoot = project } }
    private val service by lazy { PrefabService(serializer) }
    private val store by lazy { PrefabStore(serializer) }
    private val file by lazy { File(project, "Assets/Prefabs/Crate.prefab") }
    private val manager by lazy { newManager() }

    private fun newManager() =
        SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))

    private fun part(name: String, x: Float = 0f) =
        GameObject(name).addComponent(Transform(translation = Vector3f(x, 0f, 0f)))

    private fun GameObject.child(name: String) = children.single { it.name == name }
    private fun GameObject.names() = children.map { it.name }
    private fun GameObject.x() = requireComponent<Transform>().translation.x

    private fun prefab(): PrefabAsset {
        val root = part("Crate").addComponent(AudioComponent())
        listOf(part("Lid"), part("Post", 1f), part("Post", 2f), part("Post", 3f)).forEach(root::addChild)
        return service.createAsset("crate", root).also { store.save(it, file) }
    }

    private fun opened(instance: GameObject): Scene = Scene("Level").also {
        it.addChild(instance)
        manager.openScene(it)
    }

    private fun editPrefabInItsTab(edit: (GameObject) -> Unit) {
        val stage = manager.openPrefab(file).orFail()
        edit(stage.prefabRoot.orFail())
        assertTrue(manager.saveScene(stage, scenes.path))
    }

    private fun changed(asset: PrefabAsset): GameObject = service.instantiate(asset).also {
        it.addChild(part("Lamp", 7f).addComponent(PointLightComponent(intensity = 4f)), 1)
        it.child("Lid").addChild(part("Handle", 8f))
        it.child("Lid").addComponent(PointLightComponent(intensity = 5f))
        it.addComponent(PointLightComponent(intensity = 6f))
        it.removeComponent<AudioComponent>()
        it.removeChild(it.children.first { post -> post.name == "Post" && post.x() == 1f })
    }

    private fun assertKeepsChanges(instance: GameObject) {
        assertEquals(listOf("Lid", "Lamp", "Post", "Post"), instance.names())
        assertEquals(listOf(2f, 3f), instance.children.filter { it.name == "Post" }.map { it.x() })
        assertEquals(7f, instance.child("Lamp").x())
        assertEquals(4f, instance.child("Lamp").requireComponent<PointLightComponent>().intensity)
        assertEquals(8f, instance.child("Lid").child("Handle").x())
        assertEquals(5f, instance.child("Lid").requireComponent<PointLightComponent>().intensity)
        assertEquals(6f, instance.requireComponent<PointLightComponent>().intensity)
        assertNull(instance.getComponent<AudioComponent>())
    }

    @Test
    fun PrefabEditedInItsTab_KeepsWhatTheInstanceAddedAndRemoved() {
        val instance = changed(prefab())
        opened(instance)
        val lamp = instance.child("Lamp")
        val lampGuid = lamp.guid

        editPrefabInItsTab { it.child("Lid").requireComponent<Transform>().scale.set(2f) }

        assertKeepsChanges(instance)
        assertEquals(Vector3f(2f), instance.child("Lid").requireComponent<Transform>().scale)
        assertSame(lamp, instance.child("Lamp"))
        assertEquals(lampGuid, lamp.guid)
        assertFalse(lamp.isDead)
    }

    @Test
    fun SavedAndReopenedAfterThePrefabChanged_KeepsWhatTheInstanceAddedAndRemoved() {
        val scene = opened(changed(prefab()))
        assertTrue(manager.saveScene(scene, scenes.path))
        manager.flushSaves()
        val saved = File(scenes, "Level.scene")
        val root = service.decodeTemplate(store.load(file))
        root.child("Lid").requireComponent<Transform>().scale.set(2f)
        store.save(service.createAsset("crate", root), file)

        val reopened = serializer.decode<Scene>(saved.readText())
        newManager().openScene(reopened)

        val instance = reopened.children.single()
        assertKeepsChanges(instance)
        assertEquals(Vector3f(2f), instance.child("Lid").requireComponent<Transform>().scale)
    }

    @Test
    fun SavingTwice_WithANestedChangedInstance_WritesTheSameFile() {
        val asset = prefab()
        val outer = changed(asset)
        outer.addChild(changed(asset).also { it.name = "Inner" })
        val scene = opened(outer)
        val texts = List(2) {
            assertTrue(manager.saveScene(scene, scenes.path))
            manager.flushSaves()
            File(scenes, "Level.scene").readText()
        }

        assertEquals(texts[0], texts[1])
    }

    @Test
    fun InstanceAddedInsideAnother_StaysAnInstanceAndFollowsItsPrefab() {
        val asset = prefab()
        val outer = service.instantiate(asset)
        val inner = changed(asset).also { it.name = "Inner" }
        outer.child("Lid").addChild(inner)
        opened(outer)

        editPrefabInItsTab { it.child("Lid").requireComponent<Transform>().scale.set(2f) }

        assertSame(inner, outer.child("Lid").child("Inner"))
        assertKeepsChanges(inner)
        assertEquals("crate", inner.requireComponent<PrefabInstance>().prefabId)
        assertEquals(Vector3f(2f), inner.child("Lid").requireComponent<Transform>().scale)
    }

    @Test
    fun PrefabLosesTheParentOfAnAddedChild_TheChildMovesToTheNearestOneLeft() {
        val instance = changed(prefab())
        opened(instance)

        editPrefabInItsTab { it.removeChild(it.child("Lid")) }

        assertEquals(8f, instance.child("Handle").x())
        assertFalse(instance.names().contains("Lid"))
    }

    @Test
    fun PrefabGainsAChildAndLosesTheOneTheInstanceDeleted_OnlyThatOneStaysAway() {
        val instance = changed(prefab())
        opened(instance)

        editPrefabInItsTab {
            it.removeChild(it.children.first { post -> post.name == "Post" })
            it.addChild(part("Foot"))
        }

        assertEquals(listOf(2f, 3f), instance.children.filter { it.name == "Post" }.map { it.x() })
        assertNotNull(instance.child("Foot"))
    }

    @Test
    fun ChildMovedToAnotherParentOfTheInstance_StaysThere() {
        val instance = service.instantiate(prefab())
        opened(instance)
        val post = instance.children.first { it.name == "Post" }
        instance.child("Lid").addChild(post)

        editPrefabInItsTab { it.child("Lid").requireComponent<Transform>().scale.set(2f) }

        assertEquals(listOf(2f, 3f), instance.children.filter { it.name == "Post" }.map { it.x() })
        assertSame(post, instance.child("Lid").child("Post"))
    }

    @Test
    fun CopyOfAnInstance_KeepsItsChangesToo() {
        val copy = changed(prefab()).copy(serializer)
        opened(copy)

        editPrefabInItsTab { it.child("Lid").requireComponent<Transform>().scale.set(2f) }

        assertKeepsChanges(copy)
        assertEquals(Vector3f(2f), copy.child("Lid").requireComponent<Transform>().scale)
    }
}
