package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class FollowCameraLowCeilingTest {

    private class Box(val min: Vector3f, val max: Vector3f, val speed: Float)

    private val dt = 1f / 60f
    private val out = Transform()
    private val tunnel = Box(Vector3f(-3f, 1.2f, 10f), Vector3f(3f, 1.6f, 15f), speed = 0.9f)
    private val bar = Box(Vector3f(-3f, 1.4f, 10f), Vector3f(3f, 2.2f, 11f), speed = 8f)

    private fun camera(block: FollowCameraComponent.() -> Unit = {}) =
        FollowCameraComponent(distance = 4.5f, pivotHeight = 1.4f, pitch = 15f).apply(block)

    private fun entry(box: Box, from: Vector3f, to: Vector3f, radius: Float): Float? {
        var enter = 0f
        var exit = 1f
        for (axis in 0..2) {
            val low = box.min[axis] - radius
            val high = box.max[axis] + radius
            val start = from[axis]
            val move = to[axis] - start
            if (abs(move) < 1e-6f) {
                if (start <= low || start >= high) return null
            } else {
                val a = (low - start) / move
                val b = (high - start) / move
                enter = maxOf(enter, minOf(a, b))
                exit = minOf(exit, maxOf(a, b))
            }
        }
        return enter.takeIf { enter < exit }
    }

    private fun probe(box: Box) = object : SphereProbe {
        override fun cast(from: Vector3f, to: Vector3f, radius: Float) = entry(box, from, to, radius)
        override fun ceiling(from: Vector3f, to: Vector3f, radius: Float) = entry(box, from, to, radius)
    }

    private fun run(
        cam: FollowCameraComponent, box: Box, distance: Float,
        settings: CameraSettings = CameraSettings.DEFAULT, check: (Vector3f) -> Unit = {},
    ) {
        for (frame in 0..(distance / (box.speed * dt)).toInt()) {
            val feet = Vector3f(0f, 0f, frame * box.speed * dt)
            val target = FollowTarget(feet, 0f, box.speed, settings = settings)
            FollowCameraRig.update(cam, target, dt, probe(box), out)
            check(feet)
        }
    }

    private fun assertSees(box: Box, feet: Vector3f) {
        val body = Vector3f(feet).add(0f, 0.4f, 0f)
        assertNull(entry(box, out.translation, body, 0f), "target at z ${feet.z} hidden from ${out.translation}")
        assertTrue(out.translation.z < feet.z - 2f, "camera on top of the target at z ${feet.z}: ${out.translation}")
    }

    @Test
    fun LowCeiling_CrawlTunnel_KeepsTheTargetInViewAllTheWayThrough() {
        val cam = camera()
        run(cam, tunnel, distance = 25f) { assertSees(tunnel, it) }
    }

    @Test
    fun LowCeiling_SlideUnderABar_KeepsTheTargetInView() {
        val cam = camera()
        run(cam, bar, distance = 25f) { assertSees(bar, it) }
    }

    @Test
    fun LowCeiling_InsideTheTunnel_TheCameraIsUnderTheRoofAndLevel() {
        run(camera(), tunnel, distance = 14.5f)

        assertTrue(out.translation.y < 1.2f - 0.2f, "camera at ${out.translation}")
        assertEquals(0f, out.rotation.x, 0.5f)
    }

    @Test
    fun LowCeiling_PastTheTunnel_TheCameraRisesBackToThePlayersPose() {
        val settings = CameraSettings(distanceScale = 1.3f, heightOffset = 0.4f)
        val cam = camera()
        run(cam, tunnel, distance = 30f, settings)

        assertEquals(0f, cam.state.duck.pivotDrop, 1e-3f)
        assertEquals(15f, out.rotation.x, 1e-2f)
        assertEquals(1.8f, cam.state.pivot.y, 1e-3f)
        assertEquals(4.5f * 1.3f, cam.state.armLength, 1e-2f)
        assertEquals(settings, cam.state.cameraSettings)
    }

    @Test
    fun LowCeiling_PlayersHighAndFarCamera_StillFitsTheTunnel() {
        val cam = camera()
        val highAndFar = CameraSettings(distanceScale = 1.6f, heightOffset = 0.4f)
        run(cam, tunnel, distance = 25f, highAndFar) { assertSees(tunnel, it) }
    }

    @Test
    fun LowCeiling_ASettingChangedInTheTunnel_KeepsThePivotUnderTheRoof() {
        val cam = camera()
        run(cam, tunnel, distance = 14f)

        val high = FollowTarget(Vector3f(0f, 0f, 14f), 0f, settings = CameraSettings(heightOffset = 0.4f))
        FollowCameraRig.update(cam, high, 0f, probe(tunnel), out)

        assertTrue(cam.state.pivot.y - cam.state.duck.pivotDrop < 1f, "pivot in the roof")
        assertEquals(4.5f, cam.state.armLength, 1e-3f)
    }

    @Test
    fun LowCeiling_AWallBehindTheCamera_DoesNotDuck() {
        val wall = SphereProbe { from, to, _ -> ((-2f - from.z) / (to.z - from.z)).takeIf { it in 0f..1f } }
        val cam = camera()
        repeat(60) { FollowCameraRig.update(cam, FollowTarget(Vector3f(), 0f), dt, wall, out) }

        assertEquals(15f, out.rotation.x, 1e-3f)
        assertEquals(0f, cam.state.duck.pivotDrop, 0f)
    }

    @Test
    fun HangingFromBars_ThePlayerLooksDown_TheCameraStaysUnderThemUntilHeLetsGo() {
        val cam = camera { pitch = 60f }
        val open = SphereProbe { _, _, _ -> null }
        val hanging = FollowTarget(Vector3f(), 0f, barsHeight = 2.1f)
        repeat(60) { FollowCameraRig.update(cam, hanging, dt, open, out) }

        assertTrue(out.translation.y < 2.1f, "camera at ${out.translation}")
        assertEquals(4.5f, cam.state.armLength, 1e-3f)

        repeat(120) { FollowCameraRig.update(cam, FollowTarget(Vector3f(), 0f), dt, open, out) }
        assertEquals(60f, out.rotation.x, 1e-2f)
    }

    @Test
    fun HangingUnderARoof_ThePivotIsAtHisMiddle_AndDucksOnlyWhenThatIsTooHigh() {
        val roof = Box(Vector3f(-9f, 1.6f, -9f), Vector3f(9f, 2f, 9f), speed = 0f)
        val cam = camera()
        val hanging = FollowTarget(Vector3f(), 0f, bodyMiddle = Vector3f(0f, 1f, 0.5f))
        repeat(120) { FollowCameraRig.update(cam, hanging, dt, probe(roof), out) }

        assertEquals(1f, cam.state.pivot.y, 1e-3f)
        assertEquals(0.5f, cam.state.pivot.z, 1e-3f)
        assertEquals(0f, cam.state.duck.pivotDrop, 1e-3f)
        assertTrue(out.translation.y < 1.6f, "camera at ${out.translation}")
    }

    @Test
    fun LowCeiling_OptionOff_NeverDucks() {
        val cam = camera { duckUnderCeilings = false }
        run(cam, tunnel, distance = 14f)

        assertEquals(0f, cam.state.duck.pivotDrop, 0f)
        assertFalse(cam.state.duck.pitchDrop > 0f)
    }
}
