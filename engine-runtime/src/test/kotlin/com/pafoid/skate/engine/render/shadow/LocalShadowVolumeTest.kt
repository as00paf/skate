package com.pafoid.skate.engine.render.shadow

import com.pafoid.skate.engine.render.lighting.LightData
import com.pafoid.skate.engine.render.lighting.LightType
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.random.Random

class LocalShadowVolumeTest {
    private val matrix = Matrix4f()

    private fun light(type: LightType, at: Vector3f, direction: Vector3f = DOWN, outerDegrees: Float = 30f) = LightData(
        type, at, direction, Vector3f(4f), 1f, 0f, 0.1f, 1f, cos(Math.toRadians(outerDegrees.toDouble())).toFloat(),
    )

    private fun spot(at: Vector3f, direction: Vector3f = DOWN, outerDegrees: Float = 30f): LocalShadowVolume {
        val l = light(LightType.SPOT, at, direction, outerDegrees)
        LocalShadows.spotMatrix(
            at, direction, LocalShadows.spotFov(l.cosOuter), LocalShadows.nearPlane(l.range), l.range, matrix,
        )
        return LocalShadowVolume().set(l, matrix, MARGIN)
    }

    private fun face(at: Vector3f, face: Int): LocalShadowVolume {
        val l = light(LightType.POINT, at)
        LocalShadows.pointFaceMatrix(at, face, LocalShadows.nearPlane(l.range), l.range, matrix)
        return LocalShadowVolume().set(l, matrix, MARGIN)
    }

    @Test
    fun SpotVolume_KeepsCastersInTheCone_AndRejectsThoseBesideBehindOrBeyondIt() {
        val volume = spot(Vector3f(0f, 10f, 0f))
        assertTrue(volume.intersects(Vector3f(0f, 0f, 0f), 1f))
        assertTrue(volume.intersects(Vector3f(6.5f, 0f, 0f), 1f), "overlaps the edge, 5.8 m out")
        assertFalse(volume.intersects(Vector3f(9f, 0f, 0f), 1f), "beside the cone")
        assertFalse(volume.intersects(Vector3f(0f, 12f, 0f), 1f), "behind the lamp")
        assertFalse(volume.intersects(Vector3f(0f, -300f, 0f), 1f), "out of range")
        assertTrue(volume.intersects(Vector3f(0f, 10f, 0f), 0.01f), "nearer than the near plane")
    }

    @Test
    fun SpotVolume_RejectsTheCornersOfItsSquareMapOutsideTheCone() {
        val volume = spot(Vector3f(0f, 10f, 0f))
        val corner = Vector3f(5.5f, 0f, 5.5f)
        val clip = matrix.transform(Vector4f(corner, 1f))
        assertTrue(abs(clip.x) < clip.w && abs(clip.y) < clip.w, "the map covers it")
        assertFalse(volume.intersects(corner, 0.5f))
    }

    @Test
    fun PointFace_KeepsOnlyTheCastersItsFaceSees() {
        val at = Vector3f(1f, 2f, 3f)
        val seen = (0 until LocalShadows.POINT_FACES).filter { face(at, it).intersects(Vector3f(6f, 2f, 3f), 0.5f) }
        assertEquals(listOf(0), seen)
        val around = (0 until LocalShadows.POINT_FACES).filter { face(at, it).intersects(at, 0.5f) }
        assertEquals(LocalShadows.POINT_FACES, around.size, "a caster round the light is in every face")
    }

    @Test
    fun Volume_NeverRejectsACasterThatShowsInTheLitPartOfTheMap() {
        val random = Random(148)
        fun unit() = Vector3f(
            random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f,
        ).normalize()
        var rejected = 0
        repeat(4000) {
            val at = unit().mul(5f)
            val direction = unit()
            val outer = 10f + 78f * random.nextFloat()
            val point = it % 4 == 0
            val volume = if (point) face(at, it % LocalShadows.POINT_FACES) else spot(at, direction, outer)
            val center = Vector3f(at).add(unit().mul(20f * random.nextFloat()))
            val radius = 3f * random.nextFloat()
            if (volume.intersects(center, radius)) return@repeat
            rejected++
            repeat(60) {
                val p = Vector3f(center).add(unit().mul(radius))
                val clip = matrix.transform(Vector4f(p, 1f))
                val inMap = clip.w > 0f && abs(clip.x) < clip.w && abs(clip.y) < clip.w
                val lit = point || Vector3f(p).sub(at).angle(direction) < Math.toRadians(outer.toDouble())
                assertFalse(inMap && lit, "$p of ($center, $radius) shows in the map of the light at $at")
            }
        }
        assertTrue(rejected > 1000, "only $rejected of 4000 rejected")
    }

    private companion object {
        val DOWN = Vector3f(0f, -1f, 0f)
        const val MARGIN = 0.01f
    }
}
