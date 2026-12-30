package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.freeFlyForward
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.requireComponent
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.math.abs

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourBarsCameraTest {
    private val course = ParkourCourse()

    @AfterAll
    fun cleanup() = course.close()

    private class View(
        val state: TraversalState, val eye: Vector3f, val arm: Float, val hands: List<Vector3f>, val next: Vector3f?,
    )

    private fun play(frames: Int, input: List<String>): List<View> {
        val views = ArrayList<View>()
        course.play(Vector3f(0f, 0.05f, ParkourTemplate.BARS_Z), frames, input) { frame, _ ->
            val scene = requireNotNull(course.engine.sceneManager.currentScene)
            val camera = requireNotNull(scene.findFirstByName(ParkourTemplate.CAMERA))
            val pose = camera.requireComponent<Transform>()
            val eye = Vector3f(pose.translation)
            val fov = camera.requireComponent<CameraComponent>().verticalFovRadians
            val lens = Matrix4f().perspective(fov, 16f / 9f, 0.1f, 100f)
                .lookAt(eye, freeFlyForward(pose.rotation).add(eye), Vector3f(0f, 1f, 0f))
            val runner = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
            val bar = runner.requireComponent<TraversalComponent>().barHold
            val next = bar?.let { Vector3f(it.hands).fma(1f, it.along) }
            val arm = camera.requireComponent<FollowCameraComponent>().state.armLength
            val hands = frame.hands.map(lens::transformProject)
            views += View(frame.state, eye, arm, hands, next?.let(lens::transformProject))
        }
        return views
    }

    private fun assertOnScreen(what: String, at: Vector3f, view: View) = assertTrue(
        abs(at.x) < EDGE && abs(at.y) < EDGE && at.z < 1f,
        "$what at $at, camera at ${view.eye}, arm ${view.arm} m",
    )

    @Test
    fun OnTheMonkeyBars_HisHandsAndTheNextBarsStayInView_HoldingAndMoving() {
        fun move(frame: Int, value: Int) = """{"frame": $frame, "action": "moveY", "value": $value}"""
        val jump = """{"frame": 10, "action": "jump", "tap": true}"""
        val views = play(460, listOf(jump, move(120, 1), move(260, 0), move(320, -1), move(380, 0)))
        val on = views.dropWhile { it.state != TraversalState.BARS }
        assertTrue(on.size > 400 && on.all { it.state == TraversalState.BARS }, "${views.map { it.state }.distinct()}")
        for ((i, view) in on.withIndex().drop(SETTLE_FRAMES)) {
            view.hands.forEach { assertOnScreen("frame $i: a hand", it, view) }
            assertOnScreen("frame $i: the next bars", requireNotNull(view.next), view)
            assertTrue(view.eye.y < ParkourTemplate.BARS_HEIGHT, "frame $i: the bars hide his hands from ${view.eye}")
        }
    }

    private companion object {
        const val EDGE = 0.9f
        const val SETTLE_FRAMES = 18
    }
}
