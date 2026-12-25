package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import kotlinx.serialization.json.JsonElement
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PrefabChildOrderTest {
    @TempDir
    lateinit var project: File

    @TempDir
    lateinit var scenes: File

    private val serializer by lazy { Serializer().apply { assetPaths.projectRoot = project } }
    private val service by lazy { PrefabService(serializer) }
    private val store by lazy { PrefabStore(serializer) }
    private val file by lazy { File(project, "Assets/Prefabs/Crate.prefab") }

    private fun newManager() =
        SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))

    private fun part(name: String, x: Float = 0f) = GameObject(name).addComponent(Transform(Vector3f(x, 0f, 0f)))
    private fun GameObject.child(name: String) = children.single { it.name == name }
    private fun GameObject.names() = children.joinToString(" ") { it.name }
    private fun GameObject.move(name: String, index: Int) = addChild(child(name), index)
    private fun labels(overrides: Map<String, JsonElement>) = overrides.map { (k, v) -> PrefabOverrideKey.label(k, v) }
    private fun GameObject.scale() = requireComponent<Transform>().scale

    private fun prefab(vararg names: String): PrefabAsset {
        val root = part("Crate")
        names.forEachIndexed { i, name -> root.addChild(part(name, i.toFloat())) }
        return service.createAsset("crate", root).also { store.save(it, file) }
    }

    private fun afterPrefabEdit(instance: GameObject, edit: (GameObject) -> Unit): String {
        val manager = newManager()
        manager.openScene(Scene("Level").also { it.addChild(instance) })
        val stage = manager.openPrefab(file).orFail()
        edit(stage.prefabRoot.orFail())
        assertTrue(manager.saveScene(stage, scenes.path))
        return instance.names()
    }

    private fun reordered() = service.instantiate(prefab("Lid", "Post", "Lock")).also { it.move("Lock", 0) }

    @Test
    fun PrefabEdited_InstanceKeepsItsOrder_AndTheSameObjects() {
        val instance = reordered()
        val before = instance.children.toList()

        assertEquals("Lock Lid Post", afterPrefabEdit(instance) { it.child("Lid").scale().set(2f) })
        assertEquals(before, instance.children.toList())
        assertEquals(Vector3f(2f), instance.child("Lid").scale())
    }

    @Test
    fun PrefabAddsRemovesOrReordersChildren_InstanceKeepsItsOrder() {
        assertEquals("Foot Lock Lid Post", afterPrefabEdit(reordered()) { it.addChild(part("Foot"), 0) })
        assertEquals("Lock Lid Foot Post", afterPrefabEdit(reordered()) { it.addChild(part("Foot"), 1) })
        assertEquals("Lock Post", afterPrefabEdit(reordered()) { it.removeChild(it.child("Lid")) })
        assertEquals("Lock Lid Post", afterPrefabEdit(reordered()) { it.move("Post", 0) })
    }

    @Test
    fun AddedChildren_StayNextToTheirNeighbours() {
        fun changed() = reordered().also {
            it.addChild(part("Lamp"), 2)
            it.addChild(part("Bulb"), 3)
        }
        assertEquals("Lock Lid Lamp Bulb Post", changed().names())
        assertEquals("Foot Lock Lid Lamp Bulb Post", afterPrefabEdit(changed()) { it.addChild(part("Foot"), 0) })
        assertEquals("Lock Lamp Bulb Post", afterPrefabEdit(changed()) { it.removeChild(it.child("Lid")) })
        assertEquals("Lock Lid Lamp Bulb", afterPrefabEdit(changed()) { it.removeChild(it.child("Post")) })
        assertEquals("Lock Lid Lamp Bulb Post", afterPrefabEdit(changed()) { it.move("Post", 0) })
    }

    @Test
    fun SavedAndOpenedAfterThePrefabChanged_KeepsTheOrder_AlsoInsideAChild() {
        val root = part("Crate").also { it.addChild(part("Lid")) }
        listOf("A", "B", "C").forEach { root.child("Lid").addChild(part(it)) }
        store.save(service.createAsset("crate", root), file)
        val instance = service.instantiate(store.load(file))
        instance.child("Lid").move("C", 0)
        val manager = newManager()
        val scene = Scene("Level").also { it.addChild(instance) }
        manager.openScene(scene)
        assertTrue(manager.saveScene(scene, scenes.path))
        manager.flushSaves()
        root.child("Lid").addChild(part("D"))
        store.save(service.createAsset("crate", root), file)

        val reopened = serializer.decode<Scene>(File(scenes, "Level.scene").readText())
        newManager().openScene(reopened)

        assertEquals("C D A B", reopened.children.single().child("Lid").names())
    }

    @Test
    fun CopyOfAnInstance_KeepsTheOrderToo() {
        val copy = reordered().copy(serializer)
        assertEquals("Lock Lid Post", afterPrefabEdit(copy) { it.child("Lid").scale().set(2f) })
    }

    @Test
    fun Order_IsOneOverride_ThatRevertAndApplyHandle() {
        val asset = prefab("Lid", "Post", "Lock")
        val instance = service.instantiate(asset)
        instance.addChild(part("Lamp"), 1)
        assertEquals(listOf("Lamp"), labels(service.liveOverrides(instance, asset)))
        instance.move("Lock", 0)

        val order = PrefabOverrideKey.of("", PrefabOverrideKey.OBJECT, PrefabOverrideKey.ORDER)
        val overrides = service.captureOverrides(instance, asset)
        assertEquals(setOf("children", "Lamp"), labels(overrides).toSet())
        assertEquals(PrefabOverrideKey.Change.REORDERED, PrefabOverrideKey.changeOf(order))

        val applied = service.applyOverrides(asset, instance, listOf(order))
        assertEquals("Lock Lid Post", service.instantiate(applied).names())

        service.revertOverride(instance, order)
        service.update(instance, asset)
        assertEquals("Lid Lamp Post Lock", instance.names())
        assertEquals(listOf("Lamp"), labels(service.liveOverrides(instance, asset)))
    }

    @Test
    fun PrefabReordersOrRemovesSameNamedChildren_TheirOverridesFollowThem() {
        fun changed() = service.instantiate(prefab("Post", "Post", "Post")).also { it.children[1].scale().set(5f) }
        fun scaled(go: GameObject) = go.children.filter { it.scale().x == 5f }
            .map { it.requireComponent<Transform>().translation.x }

        val moved = changed()
        afterPrefabEdit(moved) { it.addChild(it.children[2], 0) }
        assertEquals(listOf(1f), scaled(moved))
        val fewer = changed()
        afterPrefabEdit(fewer) { it.removeChild(it.children[0]) }
        assertEquals(listOf(1f), scaled(fewer))
        val gone = changed()
        afterPrefabEdit(gone) { it.removeChild(it.children[1]) }
        assertEquals(emptyList<Float>(), scaled(gone))
    }
}
