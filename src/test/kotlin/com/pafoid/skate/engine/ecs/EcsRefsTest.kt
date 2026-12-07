package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** ECS-34: references that find an object or component again after a prefab instance rebuild. */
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
    fun Rebuild_GivesEachChildTheSameGuid_AndInstancesDifferentOnes() {
        val (_, instance) = placed()
        val other = service.instantiate(asset)
        val lid = instance.lid()

        service.update(instance, asset)

        assertNotSame(lid, instance.lid())
        assertEquals(lid.guid, instance.lid().guid)
        assertNotEquals(lid.guid, other.lid().guid)
        assertFalse(asset.template.toString().contains(lid.guid), "not the template's own guid")
    }

    @Test
    fun GameObjectRef_FollowsTheRebuiltChild() {
        val (_, instance) = placed()
        val ref = GameObjectRef(instance.lid())
        assertSame(instance.lid(), ref.get())

        service.update(instance, asset)

        assertSame(instance.lid(), ref.get())
        assertSame(instance, GameObjectRef(instance).get())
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
        val second = instance.lid().getComponent<Transform>()!!
        val ref = ComponentRef(second)
        val rootRef = ComponentRef(instance.getComponent<Transform>()!!)

        service.update(instance, asset)

        val rebuilt = instance.lid().getComponent<Transform>()!!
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
