package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.input.ScriptedActions
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourTouchingWallTest {
    private val course = ParkourCourse()

    @AfterAll
    fun cleanup() = course.close()

    private class PatientPlayer {
        private val last = Vector3f()
        private var stuckFor = 0
        val jumps = ArrayList<Int>()

        fun press(frame: ParkourCourse.Frame, input: ScriptedActions) {
            val feet = frame.feet
            stuckFor = if (hypot(feet.x - last.x, feet.z - last.z) < 0.005f) stuckFor + 1 else 0
            last.set(feet)
            val underRoof = feet.z < ParkourTemplate.DROP_Z - 2f && feet.z > ParkourTemplate.SHIMMY_WALL_Z
            val lane = if (underRoof) ParkourTemplate.HALF_WIDTH - 0.6f else 0f
            val aside = lane - feet.x
            val hanging = frame.state == TraversalState.HANG || frame.state == TraversalState.SHIMMY
            val steers = hanging || (frame.state == TraversalState.NONE && !underRoof)
            val sideways = steers && abs(aside) > 0.15f
            input.set(CharacterActions.SPRINT, 1f)
            input.set(CharacterActions.MOVE_Y, if (sideways) 0f else 1f)
            input.set(CharacterActions.MOVE_X, if (sideways) sign(aside) else 0f)
            val jump = frame.state == TraversalState.NONE && stuckFor >= 30
            val rises = feet.y < UNDER_WATER
            input.set(CharacterActions.JUMP, if (jump || rises) 1f else 0f)
            if (jump) {
                jumps += feet.z.toInt()
                stuckFor = 0
            }
        }
    }

    private fun forward(from: Int, to: Int) = """
        {"frame": $from, "action": "moveY", "value": 1}
        {"frame": $to, "action": "moveY", "value": 0}
    """.trimIndent()

    private fun jump(at: Int) = """{"frame": $at, "action": "jump", "tap": true}"""

    private fun assertPressed(frame: ParkourCourse.Frame, faceZ: Float) =
        assertEquals(ParkourTemplate.RUNNER_RADIUS, frame.feet.z - faceZ, 0.03f, "pressed against the wall")

    @Test
    fun JumpAgainstTheWall_GrabsTheLedge_WithBothHandsWhereAGrabFromAStepAwayPutsThem() {
        val face = ParkourTemplate.LEDGE_Z
        val pressed = course.play(Vector3f(0f, 0.05f, face + 1.5f), 300, listOf(forward(0, PRESS - 20), jump(PRESS)))
        assertPressed(pressed[PRESS - 5], face)
        val away = course.play(Vector3f(0f, 0.05f, face + 0.4f), 300, listOf(jump(PRESS)))
        listOf(pressed, away).forEach { assertEquals(TraversalState.HANG, it.last().state, "${it.last().feet}") }
        pressed.last().hands.zip(away.last().hands).forEach { (hand, expected) ->
            assertEquals(0f, hand.distance(expected), 0.02f, "$hand, from a step away $expected")
            assertEquals(ParkourTemplate.WALL_HEIGHT, hand.y, 0.15f, "at the edge's height")
            assertEquals(face, hand.z, 0.15f, "at the edge")
        }
    }

    @Test
    fun TheCourse_IsRunToPastThePool_ByAPlayerWhoPressesJumpOnlyOnceStuckAtAWall() {
        val player = PatientPlayer()
        val frames = course.play(ParkourTemplate.START, 120 * 60, emptyList(), player::press)
        val passed = frames.indexOfFirst { it.feet.z < ParkourTemplate.POOL_FAR_Z - 1f && it.feet.y > -0.05f }
        assertTrue(passed > 0, "stuck at ${frames.last().feet} ${frames.last().state}, jumps ${player.jumps}")
    }

    @Test
    fun JumpAgainstTheVaultBox_ClimbsOverIt_HoweverCloseHeStands() {
        val face = ParkourTemplate.VAULT_Z
        fun toBox(start: Float, stop: Int) = course.play(
            Vector3f(0f, 0.05f, face + start), 420,
            listOf(forward(0, stop), jump(PRESS), forward(PRESS + 100, 420)),
        )
        val pressed = toBox(1.5f, PRESS - 20)
        assertPressed(pressed[PRESS - 5], face)
        listOf(pressed, toBox(0.5f, 0)).forEach { frames ->
            val from = frames[PRESS - 5].feet.z - face
            val states = frames.map { it.state }.distinct()
            assertEquals(listOf(TraversalState.NONE, TraversalState.CLIMB_UP), states, "from $from m")
            frames.zipWithNext().forEach { (a, b) ->
                assertTrue(a.feet.distance(b.feet) < MAX_STEP, "from $from m: jumps ${a.feet} to ${b.feet}")
            }
            val top = frames.last { it.state == TraversalState.CLIMB_UP }.feet
            assertEquals(ParkourTemplate.VAULT_HEIGHT, top.y, 0.05f, "from $from m: on the box")
            val end = frames.last().feet
            assertTrue(end.y < 0.05f && end.z < face - ParkourTemplate.VAULT_DEPTH, "from $from m: not over it: $end")
        }
    }

    @Test
    fun JumpAtThePoolEdge_ClimbsOut_WhileTouchingIt() {
        val edge = ParkourTemplate.POOL_FAR_Z
        val start = Vector3f(0f, -1.5f, edge + 2f)
        listOf(300, 340, 397).forEach { press ->
            val frames = course.play(start, press + 120, listOf(forward(0, press + 60), jump(press)))
            assertPressed(frames[press - 5], edge)
            assertTrue(frames[press - 5].feet.y < -1f, "swimming: ${frames[press - 5].feet}")
            assertTrue(frames.any { it.state == TraversalState.CLIMB_UP }, "climbs at $press")
            assertTrue(frames.last().feet.let { it.y > -0.05f && it.z < edge }, "on the deck: ${frames.last().feet}")
        }
    }

    private companion object {
        const val PRESS = 150
        const val UNDER_WATER = -2f
        const val MAX_STEP = 0.2f
    }
}
