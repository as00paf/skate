package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.meshColliderFromModel
import com.pafoid.skate.engine.physics3d.ColliderShape
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BakedCollidersTest {

    private val model = ColliderShape.TriangleMesh(
        listOf(Vector3f(0f, 0f, 0f), Vector3f(1f, 0f, 0f), Vector3f(0f, 0f, 1f)),
        listOf(0, 1, 2),
    )

    @Test
    fun BakedColliders_InlineTrianglesSkipsIncompleteAndOutOfRangeTriangles() {
        val c = MeshCollider3D(model.vertices, listOf(0, 1, 2, 0, 1, 9, 2))
        assertEquals(1, BakedColliders.inlineTriangles(c))
    }

    @Test
    fun BakedColliders_HullCountsIgnoreHullsUnderFourPoints() {
        val tiny = listOf(Vector3f(), Vector3f(1f, 0f, 0f), Vector3f(0f, 1f, 0f))
        val box = CompoundHullCollider3D().hulls.first()
        val c = CompoundHullCollider3D(listOf(tiny, box))
        assertEquals(1, BakedColliders.hullCount(c))
        assertEquals(3 + box.size, BakedColliders.hullPoints(c))
        assertTrue(BakedColliders.usableHull(CustomCollider3D()))
        assertFalse(BakedColliders.usableHull(CustomCollider3D(tiny)))
    }

    @Test
    fun BakedColliders_BakeCopiesModelTrianglesAndClearsTheReference() {
        val c = meshColliderFromModel("Assets/Models/park.glb")
        val changes = BakedColliders.bakeChanges(c, model)
        val edit = EditComponentFieldsCommand(c, changes)

        edit.execute()
        assertEquals(model.vertices, c.vertices)
        assertEquals(listOf(0, 1, 2), c.indices)
        assertNull(c.meshRef)
        assertEquals(1, BakedColliders.inlineTriangles(c))

        edit.undo()
        assertTrue(c.vertices.isEmpty())
        assertTrue(c.indices.isEmpty())
        assertEquals("Assets/Models/park.glb", c.meshRef)
    }
}
