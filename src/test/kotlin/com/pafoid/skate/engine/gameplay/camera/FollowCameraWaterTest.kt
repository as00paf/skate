package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-70 (GPL-29 g4): the follow camera around water, with a fake water surface. */
class FollowCameraWaterTest {

    private val dt = 1f / 60f
    private val out = Transform()

    /** Flat water with its surface at y = 0 for x in -50..50, none outside. */
    private val pool = WaterSurface { x, _ -> if (x in -50f..50f) 0f else null }

    private fun camera(block: FollowCameraComponent.() -> Unit = {}) = FollowCameraComponent(
        distance = 4f, pivotHeight = 1.5f, pitch = 10f, followSharpness = 12f, autoAlign = false, collision = false,
    ).apply(block)

    private fun swimmer(y: Float, underwater: Boolean, look: Vector2f = Vector2f()) =
        FollowTarget(Vector3f(0f, y, 0f), 0f, look = look, swimming = true, underwater = underwater, headOut = !underwater)

    private fun inBand(cam: FollowCameraComponent) = kotlin.math.abs(out.translation.y) < cam.waterBand - 1e-4f

    @Test
    fun TheCamera_NeverEndsInTheSurfaceBand_AboveWhileTheHeadIsOut_BelowWhileUnder() {
        val cam = camera()
        // A treader whose pivot puts the camera right at the surface: sweep the pitch through the band both ways.
        for (feet in listOf(-1.55f, -1.2f, -0.9f, -0.6f)) {
            for (pitch in -15..15 step 3) {
                cam.pitch = pitch.toFloat()
                cam.state.initialized = false
                repeat(30) {
                    FollowCameraRig.update(cam, swimmer(feet, underwater = false), dt, null, out, pool)
                    assertTrue(out.translation.y >= cam.waterBand - 1e-4f, "head out: above the band, ${out.translation}")
                }
                cam.state.initialized = false
                repeat(30) {
                    FollowCameraRig.update(cam, swimmer(feet - 1f, underwater = true), dt, null, out, pool)
                    assertTrue(out.translation.y <= -cam.waterBand + 1e-4f, "head under: below the band, ${out.translation}")
                }
            }
        }
    }

    @Test
    fun DivingAndSurfacing_SwitchTheSide_WithoutAFrameInTheBand() {
        val cam = camera { pitch = 0f }
        repeat(60) { FollowCameraRig.update(cam, swimmer(-1.55f, underwater = false), dt, null, out, pool) }
        assertTrue(out.translation.y > 0f)
        for (i in 0 until 120) {
            FollowCameraRig.update(cam, swimmer(-1.55f - i * 0.02f, underwater = true), dt, null, out, pool)
            assertTrue(!inBand(cam), "frame $i: ${out.translation}")
        }
        assertTrue(out.translation.y < 0f, "followed it under")
        for (i in 0 until 120) {
            FollowCameraRig.update(cam, swimmer(-3.95f + i * 0.02f, underwater = i < 60), dt, null, out, pool)
            assertTrue(!inBand(cam), "frame $i: ${out.translation}")
        }
    }

    @Test
    fun AwayFromWater_ABandZero_OrNoWater_LeaveTheCameraAlone() {
        val plain = camera()
        val reference = Transform()
        val walker = FollowTarget(Vector3f(0f, -1.5f, 0f), 0f)
        FollowCameraRig.update(plain, walker, dt, null, reference, null)
        FollowCameraRig.update(camera { waterBand = 0f }, walker, dt, null, out, pool)
        assertEquals(reference.translation, out.translation, "band 0: off")
        val far = FollowTarget(Vector3f(100f, -1.5f, 0f), 0f)
        FollowCameraRig.update(camera(), far, dt, null, reference, null)
        FollowCameraRig.update(camera(), far, dt, null, out, pool)
        assertEquals(reference.translation, out.translation, "no water at the camera")
    }

    @Test
    fun ThePitchRange_WidensUnderwater_AndNarrowsBack() {
        val cam = camera { minPitch = -20f; maxPitch = 70f }
        val lookDown = Vector2f(0f, 200f)
        val lookUp = Vector2f(0f, -200f)
        FollowCameraRig.update(cam, swimmer(-3f, underwater = true), dt, null, out, pool)
        repeat(240) { FollowCameraRig.update(cam, swimmer(-3f, underwater = true), dt, null, out, pool) }
        FollowCameraRig.update(cam, swimmer(-3f, underwater = true, look = lookUp), dt, null, out, pool)
        assertEquals(cam.underwaterMinPitch, cam.state.pitch, 0.5f, "looks up to the surface")
        FollowCameraRig.update(cam, swimmer(-3f, underwater = true, look = lookDown), dt, null, out, pool)
        assertEquals(cam.underwaterMaxPitch, cam.state.pitch, 0.5f)
        FollowCameraRig.update(cam, swimmer(-3f, underwater = true, look = lookUp), dt, null, out, pool)

        // Back at the surface the range eases back, and the pitch with it (no jump).
        val pitches = ArrayList<Float>()
        repeat(240) {
            FollowCameraRig.update(cam, swimmer(-1.55f, underwater = false), dt, null, out, pool)
            pitches += cam.state.pitch
        }
        assertEquals(-20f, cam.state.minPitch, 0.1f)
        assertEquals(70f, cam.state.maxPitch, 0.1f)
        assertTrue(cam.state.pitch >= -20f - 0.1f)
        assertTrue(pitches.zipWithNext().all { (a, b) -> kotlin.math.abs(b - a) < 5f }, "eased: $pitches")
        FollowCameraRig.update(cam, swimmer(-1.55f, underwater = false, look = lookUp), dt, null, out, pool)
        assertEquals(-20f, cam.state.pitch, 1e-3f, "the normal range again")
    }

    @Test
    fun ThePivot_EasesToTheSwimHeight_AndBack() {
        val cam = camera()
        val walker = FollowTarget(Vector3f(), 0f)
        FollowCameraRig.update(cam, walker, dt, null, out)
        assertEquals(1.5f, cam.state.pivotHeight, 1e-5f)
        val swim = FollowTarget(Vector3f(), 0f, swimming = true, headOut = true)
        val heights = ArrayList<Float>()
        repeat(180) {
            FollowCameraRig.update(cam, swim, dt, null, out)
            heights += cam.state.pivotHeight
        }
        assertTrue(heights.first() < 1.5f && heights.first() > 1.4f, "eases, no jump: ${heights.first()}")
        assertTrue(heights.zipWithNext().all { (a, b) -> b <= a }, "steadily down")
        assertEquals(cam.swimPivotHeight, cam.state.pivotHeight, 0.01f)
        repeat(180) { FollowCameraRig.update(cam, walker, dt, null, out) }
        assertEquals(1.5f, cam.state.pivotHeight, 0.01f)
    }

    @Test
    fun OutOfBand_PushesToTheHeadsSide() {
        assertEquals(0.2f, FollowCameraRig.outOfBand(0.05f, 0f, headOut = true, band = 0.2f), 1e-6f)
        assertEquals(-0.2f, FollowCameraRig.outOfBand(0.05f, 0f, headOut = false, band = 0.2f), 1e-6f)
        assertEquals(3f, FollowCameraRig.outOfBand(3f, 0f, headOut = true, band = 0.2f), 1e-6f)
        assertEquals(-0.2f, FollowCameraRig.outOfBand(3f, 0f, headOut = false, band = 0.2f), 1e-6f, "head under: never above")
    }
}
