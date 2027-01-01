package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourFlowTest {
    private val course = ParkourCourse()
    private val flow = ParkourFlow(course)
    private val shoes = RunnerShoes()

    @AfterAll
    fun cleanup() = course.close()

    private class Fade(val popCm: Float, val turnDegrees: Float, val endCm: Float)

    private class Ceiling(
        val run: String,
        val popCm: Float,
        val fade: Fade,
        val headDegrees: Float,
        val cameraJump: Float,
        val lost: Float,
    )

    private fun over(what: String, seen: Float, most: Float) = if (seen > most) "$what $seen, at most $most" else null

    @Test
    fun Moves_FlowNoWorseThanMeasured() {
        val worse = CEILINGS.flatMap { most ->
            val frames = flow.record(ParkourFlowCourses.singles.first { it.name == most.run })
            listOfNotNull(
                over("${most.run}: the pose pops by cm", FlowMetrics.pop(frames), most.popCm),
                over("${most.run}: a fade pops by cm", FlowMetrics.fadePop(frames), most.fade.popCm),
                over("${most.run}: a fade turns by degrees", FlowMetrics.fadeTurn(frames), most.fade.turnDegrees),
                over("${most.run}: the end of a fade pops by cm", FlowMetrics.fadeEndPop(frames), most.fade.endCm),
                over("${most.run}: the head turns by degrees", FlowMetrics.headTurn(frames), most.headDegrees),
                over("${most.run}: the camera jumps by m", FlowMetrics.cameraJump(frames), most.cameraJump),
                over("${most.run}: seconds lost", FlowMetrics.secondsLost(frames, -6f, -14f), most.lost),
            )
        }
        assertEquals(emptyList<String>(), worse)
    }

    private fun single(name: String) = flow.record(ParkourFlowCourses.singles.first { it.name == name })

    @Test
    fun Roll_TheHipsStayOnTheBody() {
        val rolling = single("roll").filter { it.shown == "ROLL" }
        assertTrue(rolling.size > 20, "he rolls")
        val off = FlowMetrics.hipsOffBody(rolling)
        assertTrue(off <= 5f, "$off cm off the body")
    }

    @Test
    fun WallRun_HisFeetStandOnTheTop() {
        val onTop = single("wallrun-0").filter { it.move == TraversalState.WALL_RUN }.takeLast(15)
        val heights = onTop.map { FlowMetrics.footHeight(it) }
        assertTrue(heights.all { it in -1f..5f }, "cm over the top: $heights")
    }

    @Test
    fun Slide_HisFeetStayOutOfTheFloor() {
        val lowest = single("slide").filter { it.shown == "SLIDE" }.minOf { FlowMetrics.footHeight(it) }
        assertTrue(lowest >= -7f, "$lowest cm")
    }

    @Test
    fun SideWallRun_TheClipNeverStartsOverOnTheWall() {
        for (name in listOf("side", "side-left")) {
            val frames = single(name)
            assertTrue(frames.count { it.move == TraversalState.WALL_RUN_SIDE } > 50, "$name: a whole run")
            val pop = FlowMetrics.pop(frames)
            assertTrue(pop <= 15f, "$name: the pose pops by $pop cm")
        }
    }

    @Test
    fun Vault_TheArmLetsGoGently() {
        val arm = listOf(HumanoidBone.LEFT_UPPER_ARM, HumanoidBone.LEFT_LOWER_ARM)
        val turn = FlowMetrics.armTurn(single("vault-run-0"), arm)
        assertTrue(turn <= 45f, "$turn degrees in a frame")
    }

    @Test
    fun SwingAndMonkeyBars_TheCameraMovesSmoothly_AndStaysOffHisHead() {
        val hanging = ParkourFlowCourses.singles.filter { it.name == "swing" || it.name == "bars" }
        val runs = hanging + ParkourFlowCourses.underBars
        for (run in runs) {
            val frames = flow.record(run)
            val step = FlowMetrics.cameraStep(frames)
            assertTrue(step <= 0.3f, "${run.name}: $step m in a frame")
            val near = FlowMetrics.cameraToHead(frames)
            assertTrue(near >= 2f, "${run.name}: $near m from his head")
        }
    }

    @Test
    fun SwingBarsAndHang_KeepHeadAndFeetInThePicture() {
        for (name in listOf("swing", "bars", "drop", "ledge-run")) {
            val frames = flow.record(ParkourFlowCourses.singles.first { it.name == name })
            val worst = frames.maxBy(FlowMetrics::offPicture)
            val off = FlowMetrics.offPicture(worst)
            assertTrue(off <= 1f, "$name: frame ${worst.index} (${worst.move}) reaches $off of the half picture")
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun LowSteps_AreRunOver_AndSteppedOntoAtAWalk(backend: PhysicsBackend) = ParkourCourse(backend).use { world ->
        val steps = ParkourFlow(world)
        for (height in listOf(0.35f, 0.45f)) {
            val run = steps.record(ParkourFlowCourses.step(height))
            assertEquals(setOf(TraversalState.NONE), run.map { it.move }.toSet(), "a run over $height m")
            assertEquals(height, run.maxOf { it.feet.y }, 0.05f, "his feet on $height m")
            val lost = FlowMetrics.secondsLost(run, -6f, -11f)
            assertTrue(lost <= 0.1f, "a run over $height m loses $lost s")
            for (stride in 0..3) {
                val start = Vector3f(0f, 0.05f, stride * 0.255f)
                val slowest = slowest(steps.record(ParkourFlowCourses.step(height, from = start)), -6f, -11f)
                assertTrue(slowest >= 6f, "a run over $height m from z ${start.z} slows to $slowest m/s")
            }
            val walk = steps.record(ParkourFlowCourses.step(height, walks = true))
            assertTrue(walk.any { it.move == TraversalState.STEP_UP }, "a walk onto $height m")
        }
    }

    private class StepRun(val frames: List<FlowFrame>, val deepCm: Float)

    private fun ParkourCourse.stepRun(height: Float, stride: Int, until: Float): StepRun {
        val step = ParkourFlowCourses.step(height, from = Vector3f(0f, 0.05f, stride * 0.255f))
        val tread = step.boxes.single()
        var deep = Float.NEGATIVE_INFINITY
        val run = FlowRun(step.name, step.boxes, 110, step.from) {
            step.drive(this)
            val scene = requireNotNull(engine.sceneManager.currentScene)
            val soles = shoes.of(requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER)))
            if (z in until..tread.max.z + 2f) {
                deep = maxOf(deep, soles.maxOf { (if (it.z in tread.min.z..tread.max.z) height else 0f) - it.y })
            }
        }
        return StepRun(ParkourFlow(this).record(run).takeWhile { it.feet.z > until }, deep * 100f)
    }

    private fun popsOverSteps(world: ParkourCourse, heights: List<Float>, until: Float) = heights.flatMap { height ->
        (0..9).flatMap { stride ->
            val run = world.stepRun(height, stride, until)
            val name = "$height m, stride $stride"
            listOfNotNull(
                over("$name: the pose pops by cm", FlowMetrics.pop(run.frames), 9f),
                over("$name: a shoe is in the ground by cm", run.deepCm, 1f),
            )
        }
    }

    @Test
    fun Steps_RaiseARunningFootWithoutAPop() {
        val heights = listOf(0.15f, 0.20f, 0.25f, 0.30f, 0.35f, 0.45f)
        assertEquals(emptyList<String>(), popsOverSteps(course, heights, until = -12f))
    }

    @Test
    fun Steps_RaiseARunningFootWithoutAPop_OnJoltUpToTheFarEdge() = ParkourCourse(PhysicsBackend.JOLT).use { world ->
        assertEquals(emptyList<String>(), popsOverSteps(world, listOf(0.20f, 0.30f), until = FAR_EDGE))
    }

    private fun slowest(run: List<FlowFrame>, from: Float, to: Float): Float =
        run.zipWithNext().filter { (_, b) -> b.feet.z in to..from }.minOf { (a, b) -> (a.feet.z - b.feet.z) * 60f }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Jumps_PushOffAtOnce_AndNeverFallOnTheGround(backend: PhysicsBackend) = ParkourCourse(backend).use { world ->
        val flow = ParkourFlow(world)
        for (jump in ParkourFlowCourses.jumps) {
            val frames = flow.record(jump).drop(SETTLED)
            val pushing = frames.filter { it.shown.startsWith(LocomotionState.TAKEOFF.name) }
            assertTrue(pushing.size in 20..23, "${jump.name}: pushes off for ${pushing.size} frames")
            assertTrue(!pushing[2].grounded, "${jump.name}: still on the ground two frames after the press")
            val pop = FlowMetrics.pop(frames)
            assertTrue(pop <= 15f, "${jump.name}: the pose pops by $pop cm")
            assertEquals(emptyList<String>(), FlowMetrics.wrongPoses(frames), jump.name)
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Stairs_NeverShowABalanceOrAFall(backend: PhysicsBackend) = ParkourCourse(backend).use { world ->
        val flow = ParkourFlow(world)
        for (walk in ParkourFlowCourses.stairs) {
            val frames = flow.record(walk).drop(SETTLED)
            assertTrue(frames.maxOf { it.feet.y } > 0.7f, "${walk.name}: up the stairs")
            assertEquals(emptyList<String>(), FlowMetrics.wrongPoses(frames), walk.name)
        }
    }

    private companion object {
        const val SETTLED = 10
        const val FAR_EDGE = -8.85f

        val CEILINGS = listOf(
            Ceiling("jump-run", 9f, Fade(9f, 23f, 5f), 15f, 0.01f, 0.01f),
            Ceiling("vault-run-0", 46f, Fade(36f, 78f, 46f), 130f, 0.11f, 0.05f),
            Ceiling("slide", 9f, Fade(9f, 19f, 4f), 6f, 0.21f, 0.03f),
            Ceiling("ledge-run", 37f, Fade(13f, 41f, 15.1f), 93f, 0.07f, 1.4f),
            Ceiling("wallrun-0", 18.1f, Fade(15f, 27f, 7f), 139f, 0.1f, 1.57f),
            Ceiling("ladder-run", 39f, Fade(16f, 44f, 15.1f), 88.5f, 0.15f, 2.96f),
            Ceiling("swing", 45f, Fade(40f, 16f, 7f), 25f, 0.04f, 1.07f),
            Ceiling("bars", 31f, Fade(28f, 11f, 6f), 26.3f, 0.05f, 1.33f),
            Ceiling("step-run", 9f, Fade(9f, 23f, 5f), 73f, 0.02f, 0.01f),
        )
    }
}
