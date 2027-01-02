package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.gameplay.CharacterActions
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
import kotlin.math.abs
import kotlin.math.hypot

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
        val run = ParkourFlowCourses.singles.first { it.name == "wallrun-0" }
        val whole = flow.record(ParkourFlowCourses.lettingGo(run, TraversalState.WALL_RUN))
        val onTop = whole.filter { it.move == TraversalState.WALL_RUN }.takeLast(15)
        val heights = onTop.map { FlowMetrics.footHeight(it) }
        assertTrue(heights.all { it in -1f..5f }, "cm over the top: $heights")
    }

    @Test
    fun Slide_HisFeetStayOutOfTheFloor() {
        val lowest = single("slide").filter { it.shown == "SLIDE" }.minOf { FlowMetrics.footHeight(it) }
        assertTrue(lowest >= -7f, "$lowest cm")
    }

    private fun fromEachStep(name: String) = (0 until 8).map { half ->
        val run = ParkourFlowCourses.singles.first { it.name == name }
        flow.record(FlowRun("$name-$half", run.boxes, run.frames, Vector3f(0f, 0.05f, half / 2f), drive = run.drive))
    }

    @Test
    fun Slide_FromAnyStep_DoesNotPop() {
        val pops = fromEachStep("slide").map { FlowMetrics.pop(it) }
        assertTrue(pops.all { it <= 9f }, "cm: $pops")
    }

    @Test
    fun StepUpAndVault_FromAnyStep_StartWithoutAPop() {
        val most = mapOf("step-walk" to 15f, "vault-run-0" to 12f, "vault-walk" to 12f)
        val worse = most.flatMap { (name, cm) ->
            fromEachStep(name).mapIndexedNotNull { step, frames ->
                val start = frames.indexOfFirst { it.move != TraversalState.NONE }
                over("$name from step $step: cm", FlowMetrics.pop(frames.take(start + STARTED)), cm)
            }
        }
        assertEquals(emptyList<String>(), worse)
    }

    @Test
    fun WallRun_FromAnyStep_HisFeetDoNotCrossOver() {
        val travels = fromEachStep("wallrun-0").map { FlowMetrics.feetTravelCm(it, "WALL_RUN") }
        assertTrue(travels.all { it <= 60f }, "cm: $travels")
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
            for (stride in 0..3) {
                val start = Vector3f(0f, 0.05f, stride * 0.255f)
                val slowest = slowest(steps.record(ParkourFlowCourses.step(height, from = start)), -6f, -11f)
                assertTrue(slowest >= 6f, "a run over $height m from z ${start.z} slows to $slowest m/s")
            }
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

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Steps_RaiseARunningFootWithoutAPop(backend: PhysicsBackend) = ParkourCourse(backend).use { world ->
        val heights = listOf(0.15f, 0.20f, 0.25f, 0.30f, 0.35f, 0.45f)
        assertEquals(emptyList<String>(), popsOverSteps(world, heights, until = -12f))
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

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun EarlyPresses_WorkAsAMoveEnds(backend: PhysicsBackend) = ParkourCourse(backend).use { world ->
        val moves = ParkourFlow(world)
        val missed = ArrayList<String>()
        for ((name, action, shown) in EARLY) {
            val run = ParkourFlowCourses.singles.first { it.name == name }
            val base = moves.record(run)
            val end = (base.lastOrNull { it.move != TraversalState.NONE } ?: base.last { !it.grounded }).index
            val pressed = moves.record(ParkourFlowCourses.early(run, action, end - 15))
            val after = pressed.filter { it.index in end..end + 6 }.map { it.shown }
            if (after.none { it.startsWith(shown) }) missed += "$name, $action: $after"
        }
        assertEquals(emptyList<String>(), missed)
        val bars = moves.record(ParkourFlowCourses.singles.first { it.name == "bars" })
        val letGo = bars.last { it.move == TraversalState.BARS }.index
        assertTrue(bars.none { it.index > letGo && it.shown == "TAKEOFF" }, "the jump that let go is used up")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Climbs_WithTheStickPushed_AreLeftEarly_AndHeRunsAgain(backend: PhysicsBackend) =
        ParkourCourse(backend).use { world ->
            val moves = ParkourFlow(world)
            val climbs = listOf("ledge-run" to TraversalState.CLIMB_UP, "wallrun-0" to TraversalState.WALL_RUN)
            for ((name, move) in climbs) {
                val run = ParkourFlowCourses.singles.first { it.name == name }
                val pushed = moves.record(run)
                val whole = moves.record(ParkourFlowCourses.lettingGo(run, move))
                val saved = whole.count { it.move == move } - pushed.count { it.move == move }
                assertTrue(saved >= 8, "$name: left $saved frames early")
                val end = pushed.last { it.move == move }.index
                val later = pushed.filter { it.index in end + 14..end + 15 }
                val speed = (later[0].feet.z - later[1].feet.z) * 60f
                assertTrue(speed >= 7f, "$name: $speed m/s a quarter of a second later")
                val first = pushed.filter { it.index in end + 1..end + 12 }
                assertTrue(first.none { it.shown == "AIR" }, "$name: on his feet")
            }
        }

    private fun handsMove(frames: List<FlowFrame>): Float =
        listOf(HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND).maxOf { hand ->
            frames.maxOfOrNull { it.bones.getValue(hand).distance(frames.first().bones.getValue(hand)) } ?: 0f
        } * 100f

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun JumpsBack_PushOffFlyAndCatchWithoutAStop(backend: PhysicsBackend) = ParkourCourse(backend).use { world ->
        val moves = ParkourFlow(world)
        val worse = ParkourFlowCourses.backs.flatMap { run ->
            val frames = moves.record(run)
            val first = frames.indexOfFirst { it.move == TraversalState.JUMP_BACK }
            assertTrue(first > 0, "${run.name}: jumps back")
            val flight = frames.drop(first).takeWhile { it.move == TraversalState.JUMP_BACK }
            val pushed = frames.subList(first - LEAD_IN, first + flight.size)
            val caught = if (run.name.endsWith("ledge")) TraversalState.GRAB else TraversalState.NONE
            assertEquals(caught, frames[first + flight.size].move, "${run.name}: after the jump")
            val end = frames.last()
            val arrived = end.feet.z > OFF_THE_WALL || end.move == TraversalState.HANG
            assertTrue(arrived, "${run.name}: ends at ${end.feet}")
            val falls = frames[first + flight.size].shown == LocomotionState.AIR.name
            assertEquals(run.name.endsWith("deck"), falls, "${run.name}: falls on after the clip")
            val holding = pushed.takeWhile { it.move != TraversalState.JUMP_BACK || it.clipTime < LETS_GO }
            val onEdge = flight.takeWhile { run.name.startsWith("back-ledge") && it.clipTime < LETS_GO }
            val next = first + flight.size
            val lands = run.name.endsWith("land")
            val switched = frames.subList(next - LEAD_IN, next + FADED)
            val mayTurn = if (falls || lands) 20f else GRAB_FOOT_TURN
            listOfNotNull(
                over("${run.name}: the next clip pops by cm", FlowMetrics.pop(switched), 15f),
                over("${run.name}: the next fade turns by degrees", FlowMetrics.fadeTurn(switched), mayTurn),
                over("${run.name}: the pose pops by cm", FlowMetrics.pop(pushed), 15f),
                over("${run.name}: a fade turns by degrees", FlowMetrics.fadeTurn(holding), 20f),
                over("${run.name}: the body's step changes by cm", FlowMetrics.jolt(pushed), 10f),
                over("${run.name}: the camera moves by m", FlowMetrics.cameraStep(pushed), 0.3f),
                over("${run.name}: the hands leave the edge by cm", handsMove(onEdge), 3f),
            )
        }
        assertEquals(emptyList<String>(), worse)
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun BarsEndAndPoleTop_AreSteppedOffWithoutAStop(backend: PhysicsBackend) = ParkourCourse(backend).use { world ->
        val moves = ParkourFlow(world)
        val worse = ParkourFlowCourses.stepsOff.flatMap { run ->
            val frames = moves.record(run)
            val held = if (run.name == "pole-deck") TraversalState.POLE else TraversalState.BARS
            val last = frames.indexOfLast { it.move == held }
            val from = frames.indexOfFirst { it.move == held } + FADED
            val off = frames.subList(from - LEAD_IN, last + AFTER)
            val slowest = (from..last + AFTER step 10).minOf { (frames[it].feet.z - frames[it + 10].feet.z) * 6f }
            val goesOn = if (held == TraversalState.BARS) slowest else 2f
            listOfNotNull(
                over("${run.name}: the pose pops by cm", FlowMetrics.pop(off), 15f),
                over("${run.name}: a fade turns by degrees", FlowMetrics.fadeTurn(off), 20f),
                over("${run.name}: the body's step changes by cm", FlowMetrics.jolt(off), 10f),
                over("${run.name}: the camera moves by m", FlowMetrics.cameraStep(off), 0.3f),
                "${run.name}: slows to $goesOn m/s".takeIf { goesOn < 1.5f },
                "${run.name}: ends at ${frames.last().feet}".takeIf { frames.last().feet.z > -11f },
            )
        }
        assertEquals(emptyList<String>(), worse)
    }

    private fun handsOff(frames: List<FlowFrame>, ledges: List<ParkourTemplate.CourseBox>): Float =
        frames.maxOf { frame ->
            HANDS.maxOf { hand ->
                val at = frame.bones.getValue(hand)
                ledges.minOf { box ->
                    val off = minOf(abs(at.z - box.max.z - PALM), abs(at.z - box.min.z + PALM))
                    hypot(at.y - box.max.y - PALM, off)
                }
            }
        } * 100f

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Hops_FollowEachOtherWithoutAStop_WithTheHandsOnTheEdges(backend: PhysicsBackend) =
        ParkourCourse(backend).use { world ->
            val moves = ParkourFlow(world)
            val worse = ParkourFlowCourses.hops.flatMap { run ->
                val frames = moves.record(run)
                val first = frames.indexOfFirst { it.move == TraversalState.HOP }
                assertTrue(first > 0, "${run.name}: plays ${frames.map { it.move }.distinct()}")
                val hopping = frames.drop(first).takeWhile { it.move == TraversalState.HOP }
                assertTrue(hopping.size > 55, "${run.name}: stops after ${hopping.size} frames")
                val end = first + hopping.size
                assertEquals(TraversalState.HANG, frames[end].move, run.name)
                val last = run.boxes.last()
                val hangs = Vector3f(frames[end].feet).sub(last.center).absolute()
                val onLast = hangs.x < last.half.x && frames[end].feet.y > last.max.y - 2.1f
                assertTrue(onLast, "${run.name}: ${frames[end].feet}")
                val around = frames.subList(first - LEAD_IN, end + FADED)
                val holds = hopping.filterIndexed { i, _ -> i >= HOP_FRAMES / 2 && i % HOP_FRAMES in HOP_HOLDS }
                listOfNotNull(
                    over("${run.name}: the pose pops by cm", FlowMetrics.pop(around), 15f),
                    over("${run.name}: a fade turns by degrees", FlowMetrics.fadeTurn(around), 20f),
                    over("${run.name}: the body's step changes by cm", FlowMetrics.jolt(around), 10f),
                    over("${run.name}: the camera moves by m", FlowMetrics.cameraStep(around), 0.3f),
                    over("${run.name}: a hand that holds is off its edge by cm", handsOff(holds, run.boxes), 3f),
                )
            }
            assertEquals(emptyList<String>(), worse)
        }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun GettingDown_FlowsIntoTheHangAndTheClimb(backend: PhysicsBackend) = ParkourCourse(backend).use { world ->
        val moves = ParkourFlow(world)
        val worse = ParkourFlowCourses.downs.flatMap { run ->
            val frames = moves.record(run)
            val first = frames.indexOfFirst { it.move == TraversalState.GET_DOWN }
            assertTrue(first > 0, "${run.name}: plays ${frames.map { it.move }.distinct()}")
            val end = first + frames.drop(first).takeWhile { it.move == TraversalState.GET_DOWN }.size
            val held = ENDS[run.name] ?: TraversalState.HANG
            assertEquals(setOf(held), frames.drop(end).map { it.move }.toSet(), run.name)
            val around = frames.subList(first - LEAD_IN, end + 2 * LEAD_IN)
            val hangs = held == TraversalState.HANG
            val holds = if (hangs) frames.subList(end - DOWN_HOLDS, end + LEAD_IN) else emptyList()
            listOfNotNull(
                over("${run.name}: the pose pops by cm", FlowMetrics.pop(around), 15f),
                over("${run.name}: a fade turns by degrees", FlowMetrics.fadeTurn(around), 20f),
                over("${run.name}: the body's step changes by cm", FlowMetrics.jolt(around), 10f),
                over("${run.name}: the camera moves by m", FlowMetrics.cameraStep(around), 0.3f),
                holds.takeIf { it.isNotEmpty() }?.let {
                    over("${run.name}: a hand that holds is off its edge by cm", handsOff(it, run.boxes), 3f)
                },
            )
        }
        assertEquals(emptyList<String>(), worse)
    }

    private companion object {
        val ENDS = mapOf("down-ladder" to TraversalState.LADDER, "down-wall" to TraversalState.WALL_CLIMB)
        const val DOWN_HOLDS = 20
        val HANDS = listOf(HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND)
        const val PALM = 0.03f
        const val HOP_FRAMES = 29
        val HOP_HOLDS = (0..5) + (25..28)
        const val AFTER = 45
        const val SETTLED = 10
        const val LEAD_IN = 50
        const val FADED = 20
        const val STARTED = 14
        const val GRAB_FOOT_TURN = 41f
        const val LETS_GO = 0.099f
        const val OFF_THE_WALL = -3.5f
        private val JUMP = CharacterActions.JUMP
        private val CROUCH = CharacterActions.CROUCH
        val EARLY = listOf(
            Triple("vault-run-0", JUMP, "TAKEOFF"), Triple("vault-walk", JUMP, "TAKEOFF"),
            Triple("ledge-run", JUMP, "TAKEOFF"), Triple("rock-run", JUMP, "TAKEOFF"),
            Triple("wallrun-0", JUMP, "TAKEOFF"), Triple("step-walk", JUMP, "TAKEOFF"),
            Triple("jump-run", JUMP, "TAKEOFF"),
            Triple("vault-run-0", CROUCH, "SLIDE"), Triple("jump-run", CROUCH, "SLIDE"),
        )

        val JOLT_FREE = listOf(
            "vault-run-0", "vault-walk", "ledge-run", "wallrun-0", "ladder-run",
            "pole", "bars", "swing", "side-kick", "drop",
        )

        val CEILINGS = listOf(
            Ceiling("jump-run", 8.2f, Fade(8.2f, 23f, 5f), 10f, 0.01f, 0.01f),
            Ceiling("vault-run-0", 25f, Fade(17.5f, 26f, 9f), 10.5f, 0.03f, 0.01f),
            Ceiling("slide", 8.5f, Fade(8.5f, 19.5f, 4.2f), 8.1f, 0.21f, 0.03f),
            Ceiling("ledge-run", 36f, Fade(13.7f, 41f, 15.6f), 10f, 0.06f, 1.3f),
            Ceiling("wallrun-0", 9.1f, Fade(9f, 27.1f, 7.6f), 10f, 0.03f, 1.34f),
            Ceiling("ladder-run", 36f, Fade(16f, 44f, 15.6f), 10f, 0.06f, 2.86f),
            Ceiling("swing", 12.9f, Fade(12f, 21.5f, 7f), 10f, 0.05f, 1.07f),
            Ceiling("bars", 14f, Fade(9f, 20f, 6.6f), 10f, 0.05f, 1.33f),
            Ceiling("step-run", 9f, Fade(9f, 23f, 5f), 10f, 0.02f, 0.01f),
        )
    }
}
