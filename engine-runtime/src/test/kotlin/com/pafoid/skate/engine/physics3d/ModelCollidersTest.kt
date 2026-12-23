package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.meta.ModelCollision
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ModelCollidersTest {
    private fun model(collision: ModelCollision) = `3dModel`(
        mesh = listOf(MeshPart(
            vertices = floatArrayOf(0f, 0f, 0f, 2f, 0f, 0f, 0f, 4f, 0f, 0f, 0f, 6f),
            indices = intArrayOf(0, 1, 2, 0, 2, 3),
        )),
    ).also { it.importSettings = ModelImportSettings(collision = collision) }

    @Test
    fun ModelColliders_NoneAddsNothing() {
        val obj = GameObject("m")
        assertNull(ModelColliders.applyTo(obj, model(ModelCollision.NONE)))
        assertNull(obj.getComponent<RigidBody3D>())
    }

    @Test
    fun ModelColliders_BoxFitsBounds() {
        val obj = GameObject("m")
        val box = ModelColliders.applyTo(obj, model(ModelCollision.BOX)) as BoxCollider3D
        assertEquals(1f, box.halfExtents.x); assertEquals(2f, box.halfExtents.y); assertEquals(3f, box.halfExtents.z)
        assertEquals(3f, box.offset.z)
        assertEquals(BodyType.Static, obj.requireComponent<RigidBody3D>().bodyType)
    }

    @Test
    fun ModelColliders_ConvexUsesVertices() {
        val obj = GameObject("m")
        val c = ModelColliders.applyTo(obj, model(ModelCollision.CONVEX)) as CustomCollider3D
        assertEquals(4, c.hullPoints.size)
        assertSame(c, obj.getComponent<CustomCollider3D>())
        assertEquals(BodyType.Static, obj.requireComponent<RigidBody3D>().bodyType)
    }

    @Test
    fun ModelColliders_MeshKeepsTriangles() {
        val obj = GameObject("m")
        val c = ModelColliders.applyTo(obj, model(ModelCollision.MESH)) as MeshCollider3D
        assertEquals(4, c.vertices.size)
        assertEquals(listOf(0, 1, 2, 0, 2, 3), c.indices)
        assertSame(c, obj.getComponent<MeshCollider3D>())
        assertEquals(BodyType.Static, obj.requireComponent<RigidBody3D>().bodyType)
    }

    @Test
    fun ModelColliders_KeepsAnExistingBody() {
        val body = RigidBody3D(2f)
        val obj = GameObject("m").addComponent(body)
        ModelColliders.applyTo(obj, model(ModelCollision.BOX))
        assertSame(body, obj.getComponent<RigidBody3D>())
    }

    @Test
    fun ModelColliders_ModelWithoutGeometryAddsNothing() {
        val empty = `3dModel`().also { it.importSettings = ModelImportSettings(collision = ModelCollision.MESH) }
        val obj = GameObject("m")
        assertNull(ModelColliders.applyTo(obj, empty))
        assertNull(obj.getComponent<RigidBody3D>())
    }
}
