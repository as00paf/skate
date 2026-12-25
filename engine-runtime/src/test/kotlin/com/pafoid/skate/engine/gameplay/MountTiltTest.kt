package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

class MountTiltTest {
    private val tilt = MountTilt()

    /** Rises toward +Z; the feet hover [HOVER] above it, measured with a round foot. */
    private fun slope(deg: Float, sag: Float = 0f, walkable: Boolean = true): MountGround {
        val a = Math.toRadians(deg.toDouble()).toFloat()
        val distance = if (walkable) HOVER else HOVER / cos(a)
        val info = GroundInfo(true, distance, Vector3f(0f, cos(a), -sin(a)), deg, walkable = walkable)
        return MountGround(info, if (walkable) HOVER else 0f, sag)
    }

    private fun settleOn(ground: MountGround?, rides: Boolean = true, steps: Int = 60) =
        repeat(steps) { tilt.step(ground, rides, HOVER, DT) }

    private fun pitch(alpha: Float = 1f, yaw: Float = 0f): Float {
        val nose = tilt.pose(Vector3f(), yaw, OFFSET, HOVER, alpha).rotation.transform(Vector3f(0f, 0f, 1f))
        return Math.toDegrees(asin(nose.y).toDouble()).toFloat()
    }

    @Test
    fun MountTilt_OnASlope_LiesOnItWithTheNoseUp_OrDownWhenItRollsBack() {
        settleOn(slope(30f))
        assertEquals(30f, pitch(), 0.1f)
        assertEquals(-30f, pitch(yaw = Math.PI.toFloat()), 0.1f)
        val pose = tilt.pose(Vector3f(), 0f, OFFSET, HOVER)
        val underside = pose.rotation.transform(Vector3f(0f, UNDERSIDE, 0f)).add(pose.position)
        assertEquals(-HOVER, underside.dot(tilt.normal), 1e-3f, "its underside is on the surface")
    }

    @Test
    fun MountTilt_OnACurve_StandsOnBothAxlesAboveTheDip() {
        settleOn(slope(0f, sag = 0.02f))
        assertEquals(OFFSET.y + 0.02f, tilt.pose(Vector3f(), 0f, OFFSET, HOVER).position.y, 1e-3f)
    }

    @Test
    fun MountTilt_OverAnEdge_TurnsOverSeveralSteps() {
        tilt.step(slope(45f), rides = true, HOVER, DT)
        assertTrue(pitch() in 1f..10f, "${pitch()} degrees after one step")
        assertEquals(pitch() / 2f, pitch(alpha = 0.5f), 0.1f, "drawn halfway between two steps")
    }

    @Test
    fun MountTilt_InTheAir_EasesBackToLevel_AlsoWithGroundCloseBelow() {
        settleOn(slope(40f))
        tilt.step(slope(0f), rides = false, HOVER, DT)
        assertTrue(pitch() > 35f, "no snap at the lip: ${pitch()}")
        settleOn(null, rides = false, steps = 90)
        assertEquals(0f, pitch(), 1f)
    }

    @Test
    fun MountTilt_OnAWallTooSteepToRide_StillLeansOnIt() {
        settleOn(slope(60f, walkable = false), rides = false)
        assertEquals(60f, pitch(), 0.1f)
    }

    private companion object {
        const val DT = 1f / 60f
        const val HOVER = 0.1f
        const val UNDERSIDE = -0.05f
        val OFFSET = Vector3f(0f, -0.05f, 0f)
    }
}
