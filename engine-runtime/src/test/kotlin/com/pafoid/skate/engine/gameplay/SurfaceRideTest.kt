package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin

class SurfaceRideTest {
    private val ride = SurfaceRide()

    /** Rises toward +Z. */
    private fun slope(deg: Float, distance: Float = HOVER): GroundInfo {
        val a = Math.toRadians(deg.toDouble()).toFloat()
        return GroundInfo(true, distance, Vector3f(0f, cos(a), -sin(a)), deg, walkable = deg <= 50f)
    }

    /** One frame at [speed] along the surface, as the skater asks for it. */
    private fun step(ground: GroundInfo, speed: Float, vy: Float): Pair<Boolean, Vector3f> {
        val v = Vector3f(0f, vy, speed)
        return ride.follow(ground, HOVER, v, alongSurface = true) to v
    }

    /** Up a curve to [top] degrees; the velocity at the end. */
    private fun climbTo(top: Int): Vector3f {
        var v = Vector3f(0f, 0f, SPEED)
        for (deg in 0..top step 5) {
            val (followed, next) = step(slope(deg.toFloat()), ride.speed(v.z), v.y)
            assertTrue(followed, "$deg degrees")
            v = next
        }
        return v
    }

    @Test
    fun SurfaceRide_UpACurve_KeepsItsSpeedAndPointsAlongIt() {
        val v = climbTo(45)
        assertEquals(SPEED, v.length(), 0.01f)
        assertEquals(v.z, v.y, 0.01f)
        assertEquals(SPEED, ride.speed(v.z), 0.01f)
    }

    @Test
    fun SurfaceRide_WhereTheGroundDropsAway_LetsGoWithTheVelocityItHad() {
        val up = climbTo(45)
        val (followed, v) = step(slope(0f), ride.speed(up.z), up.y)
        assertFalse(followed)
        assertEquals(up.z, v.z, 0.01f)
        assertEquals(up.y, v.y, 0.01f)
        assertEquals(v.z, ride.speed(v.z), 1e-4f, "in the air the speed is the horizontal one")
    }

    @Test
    fun SurfaceRide_CatchingUpWithTheHoverHeight_DoesNotCountAsLeaving() {
        var v = step(slope(0f, distance = 0f), SPEED, 0f).second
        assertTrue(v.y > 1f, "lifted: ${v.y}")
        val (followed, next) = step(slope(0f, distance = HOVER), SPEED, v.y)
        assertTrue(followed)
        v = next
        assertEquals(0f, v.y, 1e-4f)
    }

    @Test
    fun SurfaceRide_JumpingOffASlope_KeepsTheBodysHorizontalSpeed() {
        val up = climbTo(45)
        val v = Vector3f(0f, up.y, ride.speed(up.z))
        ride.leave(v, alongSurface = true)
        assertEquals(up.z, v.z, 0.01f)
        assertEquals(0f, ride.climb)
    }

    @Test
    fun SurfaceRide_CatchingASlope_KeepsTheVelocityAlongIt() {
        val (followed, v) = step(slope(40f), 3.5f, 3f)
        assertTrue(followed)
        assertEquals(4.6f, ride.speed(v.z), 0.05f, "still climbing")
        ride.release()
        assertEquals(0f, ride.speed(step(slope(40f), 1f, -5f).second.z), "fell onto it")
    }

    @Test
    fun SurfaceRide_OffTheTopOfAWall_GoesStraightUp_AndComesBackDownItAsFast() {
        fun wall(deg: Float) = slope(deg).copy(walkable = true, steep = true)
        var v = Vector3f(0f, 0f, SPEED)
        for (deg in 0..75 step 5) {
            val ground = if (deg > 40) wall(deg.toFloat()) else slope(deg.toFloat())
            v = step(ground, ride.speed(v), v.y).second
        }
        v = Vector3f(0f, v.y, ride.speed(v))
        assertFalse(ride.follow(GroundInfo(), HOVER, v, alongSurface = true))
        assertEquals(0f, v.z, 1e-4f)
        assertEquals(SPEED, v.y, 0.05f)

        v.set(0f, -4f, 0f)
        assertTrue(ride.follow(wall(75f), HOVER, v, alongSurface = false))
        assertEquals(4f, v.length(), 0.01f)
        assertTrue(v.z < 0f, "away from the wall")
    }

    @Test
    fun SurfaceRide_OnASteepFace_TheBoardTurnsDownhill_OnASlopeItsWheelsHold() {
        fun slip(deg: Float, yaw: Double) =
            SurfaceRide.slip(slope(deg).normal, Math.toRadians(yaw).toFloat(), 3f, gravity = 10f)
        assertEquals(0f, slip(45f, 90.0))
        assertEquals(0f, slip(75f, 0.0), 1e-3f, "straight up")
        assertTrue(slip(75f, 90.0) > 1f, "from across toward 180 degrees")
        assertTrue(slip(75f, 270.0) < -1f)
    }

    @Test
    fun SurfaceRide_PullOfASlope_IsAlongTheHeading() {
        val normal = slope(30f).normal
        fun pull(yaw: Double) = SurfaceRide.pull(normal, Math.toRadians(yaw).toFloat(), gravity = 10f)
        assertEquals(-5f, pull(0.0), 1e-3f)
        assertEquals(5f, pull(180.0), 1e-3f)
        assertEquals(0f, pull(90.0), 1e-3f)
        assertTrue(pull(135.0) in 3.5f..4f, "carving down: ${pull(135.0)}")
    }

    @Test
    fun SurfaceRide_TooSteepOrTooHigh_IsLeftToPhysics() {
        assertFalse(step(slope(60f), SPEED, 0f).first)
        assertFalse(step(slope(0f, distance = HOVER + 0.1f), SPEED, 0f).first)
    }

    private companion object {
        const val HOVER = 0.1f
        const val SPEED = 6f
    }
}
