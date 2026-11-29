package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.gizmos.ColliderGizmoShapes.Kind
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-31: collider wireframes and what each handle does, in the collider's object space. */
class ColliderGizmoShapesTest {
    private fun close(a: Vector3f, b: Vector3f) = a.distance(b) < 1e-4f

    @Test
    fun Box_Wireframe_IsItsTwelveEdgesAroundTheOffset() {
        val box = BoxCollider3D(Vector3f(1f, 2f, 3f), Vector3f(10f, 0f, 0f))
        val points = ColliderGizmoShapes.segments(box)

        assertEquals(24, points.size)
        assertTrue(points.all { kotlin.math.abs(kotlin.math.abs(it.x - 10f) - 1f) < 1e-5f && kotlin.math.abs(kotlin.math.abs(it.y) - 2f) < 1e-5f })
        // Every edge has exactly one axis changing, by the full size along that axis
        points.chunked(2).forEach { (a, b) ->
            val d = Vector3f(b).sub(a).absolute()
            assertEquals(1, listOf(d.x, d.y, d.z).count { it > 1e-5f })
        }
    }

    @Test
    fun Capsule_WireframeAndHandles_ReachTheEndsOfItsCaps() {
        val capsule = CapsuleCollider3D(radius = 0.5f, height = 2f, axis = 1)
        val points = ColliderGizmoShapes.segments(capsule)
        val handles = ColliderGizmoShapes.handles(capsule)

        assertEquals(1.5f, points.maxOf { it.y }, 1e-4f, "top of the cap: height/2 + radius")
        assertEquals(0.5f, points.maxOf { it.x }, 1e-4f)
        val ends = handles.filter { it.kind == Kind.END }.map { it.position }
        assertTrue(ends.any { close(it, Vector3f(0f, 1.5f, 0f)) } && ends.any { close(it, Vector3f(0f, -1.5f, 0f)) }, "$ends")
        assertEquals(4, handles.count { it.kind == Kind.RADIUS })
        assertEquals(1, handles.count { it.kind == Kind.OFFSET })
    }

    @Test
    fun BoxFace_Drag_MovesThatFaceOnly() {
        val box = BoxCollider3D(Vector3f(1f, 1f, 1f), Vector3f(0f, 0f, 0f))
        val start = ColliderGizmoShapes.Start.of(box)
        val face = ColliderGizmoShapes.handles(box).first { it.kind == Kind.FACE && close(it.direction, Vector3f(1f, 0f, 0f)) }

        ColliderGizmoShapes.resize(box, face, start, 1f)

        assertEquals(1.5f, box.halfExtents.x, 1e-5f)
        assertEquals(0.5f, box.offset.x, 1e-5f)
        assertEquals(-1f, box.offset.x - box.halfExtents.x, 1e-5f, "the opposite face stays put")
        assertEquals(1f, box.halfExtents.y, 1e-5f)
    }

    @Test
    fun BoxFace_DragPastTheOtherFace_StopsAtTheMinimumSize() {
        val box = BoxCollider3D(Vector3f(1f, 1f, 1f))
        val face = ColliderGizmoShapes.handles(box).first { it.kind == Kind.FACE && close(it.direction, Vector3f(0f, -1f, 0f)) }

        ColliderGizmoShapes.resize(box, face, ColliderGizmoShapes.Start.of(box), -5f)

        assertEquals(ColliderGizmoShapes.MIN_SIZE, box.halfExtents.y, 1e-6f)
        assertEquals(1f, box.offset.y + box.halfExtents.y, 1e-5f, "the top face stays put")
    }

    @Test
    fun CylinderEnd_Drag_KeepsTheOtherEnd() {
        val cylinder = CylinderCollider3D(radius = 0.5f, height = 2f, axis = 2)
        val end = ColliderGizmoShapes.handles(cylinder).first { it.kind == Kind.END && it.direction.z < 0f }

        ColliderGizmoShapes.resize(cylinder, end, ColliderGizmoShapes.Start.of(cylinder), 1f)

        assertEquals(3f, cylinder.height, 1e-5f)
        assertEquals(-0.5f, cylinder.offset.z, 1e-5f)
        assertEquals(1f, cylinder.offset.z + cylinder.height / 2f, 1e-5f)
    }

    @Test
    fun CapsuleRadius_Drag_GrowsSymmetrically() {
        val capsule = CapsuleCollider3D(radius = 0.5f, height = 1f)
        val side = ColliderGizmoShapes.handles(capsule).first { it.kind == Kind.RADIUS }

        ColliderGizmoShapes.resize(capsule, side, ColliderGizmoShapes.Start.of(capsule), 0.25f)

        assertEquals(0.75f, capsule.radius, 1e-5f)
        assertEquals(Vector3f(), capsule.offset)
    }

    @Test
    fun Mesh_GetsTriangleEdgesAndOnlyTheOffsetHandle() {
        val mesh = MeshCollider3D()
        val triangles = mesh.indices.size / 3

        assertEquals(triangles * 6, ColliderGizmoShapes.segments(mesh).size)
        assertEquals(listOf(Kind.OFFSET), ColliderGizmoShapes.handles(mesh).map { it.kind })
    }
}
