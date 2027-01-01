package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.CharacterPosture
import com.pafoid.skate.engine.gameplay.CharacterStatus
import com.pafoid.skate.engine.gameplay.LandingMath
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ScriptedActions
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs

class ParkourLinesTest {
    private lateinit var course: ParkourCourse

    private fun on(backend: PhysicsBackend, test: () -> Unit) = ParkourCourse(backend).use {
        course = it
        test()
    }

    private class Now(val ahead: Float, val feet: Vector3f, val move: String, val frames: Int)

    private class Press(val action: String, val frames: Int, val whenever: Now.() -> Boolean)

    private class Run(
        val moves: List<String>, val end: Vector3f, val seconds: Float, val trace: String, val poses: List<FlowFrame>,
    )

    private fun jump(at: Float) = Press(CharacterActions.JUMP, 24) { ahead >= at }

    private fun crouch(at: Float, frames: Int = 3) = Press(CharacterActions.CROUCH, frames) { ahead >= at }

    private fun moveNow(): String {
        val scene = requireNotNull(course.engine.sceneManager.currentScene)
        val runner = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
        val status = requireNotNull(CharacterStatus.of(runner))
        val shown = runner.getComponent<CharacterAnimationComponent>()?.state
        return when {
            status.traversal != TraversalState.NONE -> status.traversal.name
            status.swim != SwimState.NONE -> status.swim.name
            status.posture != CharacterPosture.STAND -> status.posture.name
            shown == LandingMath.ROLL -> shown
            else -> ""
        }
    }

    private inner class Pilot(
        private val place: LabPlace, private val presses: List<Press>, private val sprint: Boolean,
        private val there: (Now) -> Boolean,
    ) {
        val moves = ArrayList<String>()
        val trace = StringBuilder()
        val poses = ArrayList<FlowFrame>()
        var arrived = -1
            private set
        private val pressed = HashMap<Press, Int>()
        private var last = ""
        private var since = 0
        private var frame = 0

        fun drive(at: ParkourCourse.Frame, actions: ScriptedActions) {
            frame++
            val now = look(Vector3f(at.feet).sub(place.origin))
            if (arrived < 0 && there(now)) arrived = frame
            val go = if (arrived < 0) 1f else 0f
            actions.set(CharacterActions.MOVE_Y, go)
            actions.set(CharacterActions.SPRINT, if (sprint) go else 0f)
            presses.forEach { if (it !in pressed && it.whenever(now)) pressed[it] = frame }
            listOf(CharacterActions.JUMP, CharacterActions.CROUCH).forEach { action ->
                val held = pressed.any { (press, from) -> press.action == action && frame - from < press.frames }
                actions.set(action, if (held) 1f else 0f)
            }
        }

        private fun look(feet: Vector3f): Now {
            val move = moveNow()
            poses += FlowFrame(frame, requireNotNull(course.engine.sceneManager.currentScene))
            since = if (move == last) since + 1 else 0
            last = move
            if (move != "" && since == SHORTEST) moves += move
            if (frame % 10 == 0) trace.append("$frame $move %.2f %.2f %.2f; ".format(feet.x, feet.y, -feet.z))
            return Now(-feet.z, feet, move, since)
        }
    }

    private fun run(place: LabPlace, from: Vector3f, seconds: Int, pilot: Pilot): Run {
        val start = Vector3f(place.origin).add(from).add(0f, 0.05f, 0f)
        val frames = course.play(start, seconds * FPS, emptyList(), pilot::drive)
        val end = Vector3f(frames.last().feet).sub(place.origin)
        return Run(pilot.moves, end, pilot.arrived.toFloat() / FPS, pilot.trace.toString(), pilot.poses)
    }

    private fun missing(run: Run, moves: List<String>): List<String> {
        val left = run.moves.iterator()
        return moves.filterNot { move -> left.asSequence().any { it == move } }
    }

    private fun assertFlows(name: String, presses: List<Press>, moves: List<String>, seconds: Int): Run {
        val place = ParkourLines.PLACES.first { it.name == name }
        val goal = requireNotNull(place.station.goal)
        val pilot = Pilot(place, presses, sprint = true) { it.feet.z < goal.max.z && abs(it.feet.y) < 0.1f }
        val run = run(place, place.station.pad, seconds + 5, pilot)
        assertEquals(emptyList<String>(), missing(run, moves), "in ${run.moves}: ${run.trace}")
        val inGoal = abs(run.end.x) < goal.max.x && run.end.z in goal.min.z..goal.max.z
        assertTrue(inGoal, "ends at ${run.end}: ${run.trace}")
        assertTrue(run.seconds in 0f..seconds.toFloat(), "takes ${run.seconds} s")
        assertEquals(emptyList<String>(), FlowMetrics.wrongPoses(run.poses))
        return run
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun GroundLine_EveryMoveFollowsTheLastAtARun(backend: PhysicsBackend) = on(backend) {
        val at = ParkourLines.ground.marks
        assertFlows(
            "A",
            listOf(
                crouch(at.getValue("slide") - 1.5f), jump(at.getValue("gap") - 0.4f), jump(at.getValue("wall") - 2.4f),
                jump(at.getValue("left") - 1.1f),
            ),
            listOf("VAULT", "SLIDE", "VAULT", "WALL_RUN", "ROLL", "WALL_RUN_SIDE", "WALL_RUN_SIDE"), 14,
        )
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun HighLine_EveryMoveFollowsTheLastAtARun(backend: PhysicsBackend) = on(backend) {
        val at = ParkourLines.high.marks
        val run = assertFlows(
            "B",
            listOf(
                jump(at.getValue("wall") - 2.4f), jump(at.getValue("gap") - 0.4f), jump(at.getValue("swing") - 1f),
                Press(CharacterActions.JUMP, 3) { move == "SWING" && frames >= 20 },
                jump(at.getValue("bars") - 1f),
                Press(CharacterActions.JUMP, 3) { move == "BARS" && ahead >= at.getValue("bars") + 6.3f },
                jump(at.getValue("ledge") - 1f),
                Press(CharacterActions.JUMP, 140) { move == "UNDER_SWIM" },
                Press(CharacterActions.JUMP, 24) {
                    move == "SURFACE_SWIM" && frames >= 10 && ahead >= at.getValue("out") - 1f
                },
            ),
            listOf("WALL_RUN", "BALANCE", "SWING", "BARS", "CLIMB_UP", "DIVE_IN", "SURFACE_SWIM", "CLIMB_UP"), 25,
        )
        assertEquals("CLIMB_UP", run.moves.last(), "out of the pool, no roll")
    }

    @Suppress("LongParameterList")
    private class Try(
        val moves: List<String>, val x: Float, val ahead: Float, vararg val presses: Press, val sprint: Boolean = true,
        val seconds: Int = 4, val y: Float = 0f,
    )

    @Test
    fun Yard_HasARoomyPlaceForEveryMove() = on(PhysicsBackend.BULLET) {
        val tries = listOf(
            Try(listOf("VAULT", "SLIDE", "VAULT"), -12f, 0f, crouch(12.5f)),
            Try(listOf("CRAWL"), -12f, 26f, crouch(28.5f, 200), sprint = false),
            Try(listOf("WALL_RUN"), 8f, -2f, jump(5.6f)),
            Try(listOf("CLIMB_UP"), 8f, 5f, jump(7.2f), sprint = false),
            Try(listOf("WALL_CLIMB", "CLIMB_UP"), 19f, -2f, jump(1.3f), sprint = false, seconds = 9),
            Try(listOf("WALL_RUN_SIDE"), 21.4f, 5f, jump(13f)),
            Try(listOf("LADDER"), -6f, 9f, sprint = false, seconds = 7),
            Try(listOf("POLE"), 3f, 9f, jump(13f), sprint = false),
            Try(listOf("BARS"), 6f, 12f, jump(16f), sprint = false, seconds = 6),
            Try(listOf("SWING"), 11.5f, 10f, jump(15.5f)),
            Try(listOf("STEP_UP", "BALANCE"), -4.5f, 24f, sprint = false, seconds = 7),
            Try(listOf("DIVE_IN"), 14f, 38.5f, y = 3f),
            Try(listOf("LADDER"), 14f, 34f, sprint = false, seconds = 7),
        )
        val yard = ParkourLines.PLACES.last()
        val failed = tries.mapNotNull { t ->
            val pilot = Pilot(yard, t.presses.toList(), t.sprint) { false }
            val run = run(yard, Vector3f(t.x, t.y, -t.ahead), t.seconds, pilot)
            val missing = missing(run, t.moves)
            if (missing.isEmpty()) null else "${t.moves} at ${t.x}: ${run.moves} ${run.trace}\n"
        }
        assertEquals(emptyList<String>(), failed)
    }

    @Test
    fun Runner_HasAClipForEverySwimStateButTheDive() = on(PhysicsBackend.BULLET) {
        course.play(ParkourTemplate.START, 30, emptyList())
        val scene = requireNotNull(course.engine.sceneManager.currentScene)
        val runner = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
        val clips = requireNotNull(runner.getComponent<TraversalComponent>()?.clipSource)
        val names = (SwimComponent.DEFAULT_ANIMATIONS - SwimState.DIVE_IN.name).values.toSet()
        assertEquals(emptyList<String>(), names.filter { clips.clip(it, loop = true) == null })
    }

    private companion object {
        const val FPS = 60
        const val SHORTEST = 2
    }
}
