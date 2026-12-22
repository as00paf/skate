package com.pafoid.skate.engine.ecs.replay

import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

class TransformTrackTest {

    private val settings =
        ReplaySettings(seconds = 2f, recordRate = 10f, movingEntities = 8, entities = 16, keyframeInterval = 4)

    @Test
    fun TransformTrack_InterpolatesPositionScaleAndRotationBetweenFrames() {
        val mover = entity("Mover")
        val scene = sceneWith(mover)
        val track = TransformTrack(settings)
        val buffer = ReplayBuffer(settings, listOf(track))
        buffer.record(scene, 0.0)
        mover.transform.translation.set(10f, 2f, 0f)
        mover.transform.scale.set(3f, 3f, 3f)
        mover.transform.setOrientation(Quaternionf().rotateY((PI / 2).toFloat()))
        buffer.record(scene, 1.0)

        track.enterReplay(scene)
        track.apply(scene, 0, 1, 0.5f)

        assertEquals(5f, mover.transform.translation.x, 1e-5f)
        assertEquals(1f, mover.transform.translation.y, 1e-5f)
        assertEquals(2f, mover.transform.scale.x, 1e-5f)
        val expected = Quaternionf().rotateY((PI / 4).toFloat())
        val angle = Quaternionf(mover.transform.orientation).difference(expected).angle()
        assertTrue(angle < 1e-3f, "rotation off by $angle rad")
    }

    @Test
    fun TransformTrack_StaticEntitiesAndChildrenOfMoversCostNothingBetweenKeyframes() {
        val mover = entity("Mover")
        entity("Wheel", 1f, parent = mover)
        val scene = sceneWith(mover, entity("Rail", 3f), entity("Bench", 4f))
        val track = TransformTrack(settings)
        val buffer = ReplayBuffer(settings, listOf(track))
        buffer.record(scene, 0.0)
        val afterKeyframe = track.recordsWritten
        for (f in 1..3) {
            mover.transform.translation.x = f.toFloat()
            buffer.record(scene, f * 0.1)
        }

        assertEquals(4L, afterKeyframe, "the first frame is a keyframe of every entity")
        assertEquals(3L, track.recordsWritten - afterKeyframe, "one record per frame: the mover only")
    }

    @Test
    fun TransformTrack_SeeksBackwardAndForwardAcrossKeyframes() {
        val mover = entity("Mover")
        val scene = sceneWith(mover)
        val track = TransformTrack(settings)
        val buffer = ReplayBuffer(settings, listOf(track))
        for (f in 0 until 15) {
            mover.transform.translation.x = f * 2f
            buffer.record(scene, f * 0.1)
        }
        track.enterReplay(scene)

        for (frame in longArrayOf(14, 3, 9, 8, 0, 13)) {
            track.apply(scene, frame, frame, 0f)
            assertEquals(frame * 2f, mover.transform.translation.x, 1e-5f, "frame $frame")
        }
    }

    @Test
    fun TransformTrack_ExitRestoresTheLivePoseExactly() {
        val mover = entity("Mover")
        mover.transform.setEulerDegrees(10f, 20f, 30f)
        val scene = sceneWith(mover)
        val track = TransformTrack(settings)
        val buffer = ReplayBuffer(settings, listOf(track))
        buffer.record(scene, 0.0)
        mover.transform.translation.set(7f, 8f, 9f)
        buffer.record(scene, 0.1)
        val liveEuler = Vector3f(mover.transform.rotation)

        track.enterReplay(scene)
        track.apply(scene, 0, 0, 0f)
        assertEquals(0f, mover.transform.translation.x)
        track.exitReplay(scene)

        assertEquals(7f, mover.transform.translation.x)
        assertEquals(9f, mover.transform.translation.z)
        assertEquals(liveEuler, mover.transform.rotation)
    }
}
