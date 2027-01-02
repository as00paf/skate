package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.testing.orFail
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.tan

class TopStandTest {
    /** A top from the edge at z = 3, 2 m up, that rises by [degrees] along +Z, and what is over it. */
    private class SlopedTop(degrees: Float, val over: BoxWorld = BoxWorld()) : ScenePhysicsQueries by over {
        private val top = GameObject("Top")
        private val slope = tan(Math.toRadians(degrees.toDouble())).toFloat()

        private fun height(z: Float) = 2f + (z - 3f) * slope

        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
            val at = height(from.z)
            val down = from.x == to.x && from.z == to.z && from.z >= 3f && at in to.y..from.y
            return if (down) {
                PhysicsHit(top, Vector3f(from.x, at, from.z), Vector3f(0f, 1f, -slope).normalize(), 0.5f)
            } else {
                over.raycast(from, to, layerMask, excludeBody)
            }
        }

        override fun overlap(
            shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int,
            excludeBody: IPhysicsBody3D?,
        ): List<GameObject> {
            val half = (shape as ColliderShape.Box).halfExtents
            val low = position.y - half.y
            val touches = listOf(-1, 1).any { height(position.z + it * half.z) > low }
            val others = over.overlap(shape, position, rotation, layerMask, excludeBody)
            return if (touches) others + top else others
        }
    }

    private val hold =
        LedgeHold(Vector3f(0f, 2f, 3f), Vector3f(0f, 0f, -1f), Vector3f(-1f, 0f, 0f), -1f, 1f, 1.9f, null)

    private fun climb(world: ScenePhysicsQueries) = LedgePlanner.climb(hold, LedgeTuning(), world, -1, null)

    @Test
    fun `he climbs onto a top that rises or falls away from him, and ends on it`() {
        for (degrees in listOf(0f, 10f, 20f, 35f, -20f)) {
            val end = climb(SlopedTop(degrees)).orFail().end
            val inset = LedgeTuning().climbInset
            val expected = Vector3f(0f, 2f + inset * tan(Math.toRadians(degrees.toDouble())).toFloat(), 3f + inset)
            assertTrue(end.distance(expected) < 1e-3f, "$degrees degrees: $end, not $expected")
        }
    }

    @Test
    fun `his feet pass over the edge of a top that falls away`() {
        val path = climb(SlopedTop(-20f)).orFail()
        val atEdge = path.points.first { abs(it.position.z - 3f) < 0.06f }
        assertTrue(atEdge.position.y >= 2f, "${atEdge.position}")
    }

    @Test
    fun `a roof too low over a sloped top, or a crate on it, leaves no room`() {
        fun under(height: Float) = BoxWorld().apply { box("Roof", Vector3f(-2f, height, 3f), Vector3f(2f, 5f, 6f)) }
        assertNull(climb(SlopedTop(10f, under(3.7f))))
        assertTrue(climb(SlopedTop(10f, under(3.9f))) != null, "room under the roof")
        val crate = BoxWorld().apply { box("Crate", Vector3f(-1f, 2f, 3.2f), Vector3f(1f, 2.5f, 4f)) }
        assertNull(climb(SlopedTop(10f, crate)))
    }

    @Test
    fun `he runs up a wall onto a sloped top`() {
        val plan = ClimbPlanner.wallRun(
            Vector3f(0f, 0f, 0.5f), Vector3f(0f, 2f, 3f), Vector3f(0f, 0f, -1f), null, MoveClips.WALL_RUN,
            ClimbTuning(), LedgeTuning(), SlopedTop(20f), -1, null,
        )
        assertEquals(2.127f, plan.move.orFail().path.last().position.y, 2e-3f, "${plan.refusal}")
    }
}
