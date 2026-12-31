package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.PhysicsBackend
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
        assertTrue(turn <= 40f, "$turn degrees in a frame")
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
            val walk = steps.record(ParkourFlowCourses.step(height, walks = true))
            assertTrue(walk.any { it.move == TraversalState.STEP_UP }, "a walk onto $height m")
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun VaultsAndCatches_CarryTheBodyWithoutAJolt(backend: PhysicsBackend) = ParkourCourse(backend).use { world ->
        val moves = ParkourFlow(world)
        for (name in JOLT_FREE) {
            val frames = moves.record(ParkourFlowCourses.singles.first { it.name == name })
            val jolt = FlowMetrics.jolt(frames)
            assertTrue(jolt <= 10f, "$name: the body's step changes by $jolt cm")
            val vault = FlowMetrics.forwardSpeeds(frames, TraversalState.VAULT)
            if (name == "vault-run-0") {
                assertTrue(vault.min() >= 6.5f && vault.max() <= 9.5f, "vaults at ${vault.min()} to ${vault.max()} m/s")
            }
        }
    }

    private companion object {
        val JOLT_FREE = listOf(
            "vault-run-0", "vault-walk", "ledge-run", "wallrun-0", "ladder-run",
            "pole", "bars", "swing", "side-kick", "drop",
        )

        val CEILINGS = listOf(
            Ceiling("jump-run", 7f, Fade(7f, 23f, 5f), 14f, 0.01f, 0.01f),
            Ceiling("vault-run-0", 25f, Fade(17.5f, 26f, 9f), 135f, 0.03f, 0.01f),
            Ceiling("slide", 9f, Fade(9f, 19f, 4f), 6f, 0.21f, 0.03f),
            Ceiling("ledge-run", 36f, Fade(13f, 41f, 15.6f), 93f, 0.06f, 1.41f),
            Ceiling("wallrun-0", 9.1f, Fade(9f, 27.1f, 7.6f), 140f, 0.03f, 1.58f),
            Ceiling("ladder-run", 36f, Fade(16f, 44f, 15.6f), 88f, 0.06f, 2.97f),
            Ceiling("swing", 10f, Fade(12f, 21.5f, 7f), 24f, 0.05f, 1.07f),
            Ceiling("bars", 14f, Fade(9f, 20f, 6f), 25f, 0.05f, 1.33f),
            Ceiling("step-run", 9f, Fade(9f, 23f, 5f), 73f, 0.02f, 0.01f),
        )
    }
}
