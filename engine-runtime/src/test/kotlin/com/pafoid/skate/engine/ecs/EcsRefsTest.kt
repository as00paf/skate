package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class EcsRefsTest {
    private val service = PrefabService(Serializer())
    private val asset = service.createAsset(
        "crate",
        GameObject("Crate").addComponent(Transform()).also {
            it.addChild(GameObject("Lid").addComponent(Transform(scale = Vector3f(3f))))
        },
    )

    private fun GameObject.lid() = children.single { it.name == "Lid" }

    private fun placed(): Pair<Scene, GameObject> {
        val instance = service.instantiate(asset)
        return Scene("Level").also { it.addChild(instance) } to instance
    }

    @Test
    fun Rebuild_KeepsEachChildAndItsGuid_AndInstancesHaveDifferentOnes() {
        val (_, instance) = placed()
        val other = service.instantiate(asset)
        val lid = instance.lid()
        val guid = lid.guid

        service.update(instance, asset)

        assertSame(lid, instance.lid())
        assertEquals(guid, lid.guid)
        assertFalse(lid.isDead)
        assertNotEquals(lid.guid, other.lid().guid)
        assertFalse(asset.template.toString().contains(lid.guid), "not the template's own guid")
    }

    @Test
    fun GameObjectRef_FollowsAnotherObjectWithTheSameGuid() {
        val (_, instance) = placed()
        val lid = instance.lid()
        val ref = GameObjectRef(lid)
        assertSame(lid, ref.get())
        val other = GameObject("Lid").also { it.guid = lid.guid }

        instance.removeChild(lid)
        instance.addChild(other)

        assertSame(other, ref.get())
    }

    @Test
    fun GameObjectRef_DeletedObject_IsTheLastOneSeen() {
        val (scene, instance) = placed()
        val ref = GameObjectRef(instance)

        scene.removeChild(instance)

        assertSame(instance, ref.get())
    }

    @Test
    fun ComponentRef_FollowsTheRebuiltComponent() {
        val (_, instance) = placed()
        val second = instance.lid().requireComponent<Transform>()
        val ref = ComponentRef(second)
        val rootRef = ComponentRef(instance.requireComponent<Transform>())

        service.update(instance, asset)

        val rebuilt = instance.lid().requireComponent<Transform>()
        assertNotSame(second, rebuilt)
        assertSame(rebuilt, ref.get())
        assertEquals(Vector3f(3f), ref.get().scale)
        assertSame(instance.getComponent<Transform>(), rootRef.get())
    }

    @Test
    fun ComponentRef_Unattached_IsAPlainReference() {
        val transform = Transform()
        assertSame(transform, ComponentRef(transform).get())
    }
}
