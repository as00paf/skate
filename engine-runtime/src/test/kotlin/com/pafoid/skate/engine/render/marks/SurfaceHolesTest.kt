package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.render.marks.SurfaceHoleVertices.FLOATS_PER_VERTEX
import com.pafoid.skate.engine.render.marks.SurfaceHoleVertices.NORMAL_OFFSET
import com.pafoid.skate.engine.render.marks.SurfaceHoleVertices.TEXTURE_OFFSET
import com.pafoid.skate.engine.render.marks.SurfaceHoleVertices.TINT_OFFSET
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SurfaceHolesTest {
    private val scene = Scene("s")
    private val marks = scene.surfaceMarks
    private val ring = marks.ring(MarkKind.HOLE)

    private fun at(hole: Int, corner: Int) = (hole * VERTICES_PER_QUAD + corner) * FLOATS_PER_VERTEX

    private fun vector(hole: Int, corner: Int, offset: Int = 0): Vector3f {
        val at = at(hole, corner) + offset
        return Vector3f(ring.vertices[at], ring.vertices[at + 1], ring.vertices[at + 2])
    }

    private fun center(hole: Int) = vector(hole, 0).add(vector(hole, 2)).div(2f)

    private fun assertNear(expected: Vector3f, actual: Vector3f) =
        assertTrue(expected.distance(actual) < 1e-4f, "expected $expected, was $actual")

    private fun visible(): Int {
        ring.dropRemovedOwners()
        return (0 until ring.segmentCount).count { ring.vertices[at(it, 0) + TINT_OFFSET + 3] > 0f }
    }

    private fun child(name: String, parent: GameObject = scene) = GameObject(name).also(parent::addChild)

    private fun hit(owner: GameObject?) = marks.hole(Vector3f(), UP, 0.1f, owner = owner)

    @Test
    fun Hole_OnAnySurface_IsASquareFacingOutOfItJustAboveThePoint() {
        val normals =
            listOf(UP, Vector3f(0f, -1f, 0f), Vector3f(0f, 0f, 1f), Vector3f(-3f, 0f, 0f), Vector3f(1f, 2f, 3f))
        val point = Vector3f(2f, 3f, 4f)
        for ((hole, normal) in normals.withIndex()) {
            assertTrue(marks.hole(point, normal, 0.4f))
            val unit = Vector3f(normal).normalize()
            assertNear(Vector3f(point).fma(0.005f, unit), center(hole))
            val corners = List(4) { vector(hole, it) }
            for (i in 0..3) assertEquals(0.4f, corners[i].distance(corners[(i + 1) % 4]), 1e-4f)
            val facing = Vector3f(corners[2]).sub(corners[3]).cross(Vector3f(corners[0]).sub(corners[3])).normalize()
            assertNear(unit, facing)
            for (i in 0..3) assertNear(unit, vector(hole, i, NORMAL_OFFSET))
        }
    }

    @Test
    fun Hole_CarriesItsTextureCellAndTint() {
        val tint = Vector4f(0.9f, 0.8f, 0.7f, 0.6f)
        for (texture in HoleTexture.entries) marks.hole(Vector3f(), UP, 0.1f, texture, tint)
        val origins = listOf(0f to 0f, 0.5f to 0f, 0f to 0.5f, 0.5f to 0.5f)
        val inCell = listOf(0f to 0f, 0.5f to 0f, 0.5f to 0.5f, 0f to 0.5f)
        for (hole in origins.indices) for (corner in 0..3) {
            val (u, v) = origins[hole]
            val (du, dv) = inCell[corner]
            val at = at(hole, corner)
            assertEquals(listOf(u + du, v + dv), ring.vertices.slice(at + TEXTURE_OFFSET until at + TINT_OFFSET))
            val color = ring.vertices.slice(at + TINT_OFFSET until at + FLOATS_PER_VERTEX)
            assertEquals(listOf(0.9f, 0.8f, 0.7f, 0.6f), color)
        }
    }

    @Test
    fun Hole_NextToAnother_IsTurned() {
        repeat(2) { marks.hole(Vector3f(), UP, 0.1f) }
        assertTrue(vector(0, 0).distance(vector(1, 0)) > 0.02f)
    }

    @Test
    fun Holes_PastTheirBudget_KeepTheNewest256AndEverySkid() {
        val strip = marks.strip(0.2f)
        for (i in 0..2000) strip.add(Vector3f(0f, 0f, -i.toFloat()), UP, 0.5f)
        val skids = marks.ring(MarkKind.SKID).vertices.copyOf()
        for (i in 0 until 300) assertTrue(marks.hole(Vector3f(i.toFloat(), 0f, 0f), UP, 0.1f))
        assertEquals(256, marks.segmentCount(MarkKind.HOLE))
        assertEquals((44 until 300).toList(), List(256) { Math.round(center(it).x) }.sorted())
        assertEquals(2000, marks.segmentCount(MarkKind.SKID))
        assertTrue(skids.contentEquals(marks.ring(MarkKind.SKID).vertices))
    }

    @Test
    fun Hole_OnWhatCanMove_IsNotLaid() {
        val crate = child("crate").addComponent(RigidBody3D(bodyType = BodyType.Dynamic))
        val platform = child("platform").addComponent(RigidBody3D(bodyType = BodyType.Kinematic))
        for (owner in listOf(crate, platform, child("handle", crate))) assertFalse(hit(owner), owner.name)
        assertEquals(0, ring.segmentCount)
        val wall = child("wall").addComponent(RigidBody3D(bodyType = BodyType.Static))
        val massless = child("floor").addComponent(RigidBody3D(mass = 0f))
        for (owner in listOf(wall, massless, child("no body"), null)) assertTrue(hit(owner), owner?.name)
    }

    @Test
    fun Hole_GoesWhenItsOwnerBreaksOrLeaves() {
        val fence = child("fence").addComponent(DestructibleComponent())
        val wall = child("wall")
        listOf(fence, wall, null).forEach(::hit)
        assertEquals(3, visible())
        fence.requireComponent<DestructibleComponent>().broken = true
        EcsChanges.touch()
        assertEquals(2, visible())
        scene.removeChild(wall)
        assertEquals(1, visible())
    }

    @Test
    fun Hole_WithoutANormalOrASize_IsRefused() {
        assertFalse(marks.hole(Vector3f(), Vector3f(), 0.1f))
        assertThrows(IllegalArgumentException::class.java) { marks.hole(Vector3f(), UP, 0f) }
        assertEquals(0, ring.segmentCount)
    }

    private companion object {
        val UP = Vector3f(0f, 1f, 0f)
    }
}
