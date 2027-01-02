package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.testing.orFail
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs

class SkateClipTrickTest {
    private class Frame(
        val state: SkateState,
        val events: List<String>,
        val bones: List<Vector3f>,
        val board: Matrix4f,
        val soles: List<Float>?,
    )

    private fun flight(trick: TrickType, stance: PreferredStance, slope: Float, pop: Float): List<Frame> =
        SkateClipStage(stance, slope).use { stage ->
            val soles = ShoeSoles(stage.pose.skeleton)
            stage.skate.air.ollieImpulse *= pop
            val frames = (0 until FRAMES).map { i ->
                val held = if (i in PULLED until ASKED - FLICK) 1f else 0f
                stage.step(if (i == ASKED) SkateIntent(trick = trick) else SkateIntent.NONE, held)
                Frame(
                    stage.skate.state,
                    stage.animator.stateMachine.orFail().firedEvents.map { it.name },
                    BONES.map(stage::at),
                    Matrix4f(stage.model).invert().mul(stage.board),
                    if (stage.skate.state != SkateState.AIR) soles.heights(stage.pose, stage.toBoard()) else null,
                )
            }
            assertEquals(trick, stage.character.lastLandedTrick)
            frames
        }

    @ParameterizedTest
    @CsvSource(
        "KICKFLIP, 1, 0", "KICKFLIP, 0.75, 0", "KICKFLIP, 1, 15", "KICKFLIP, 0.75, 30", "HEELFLIP, 1, 0",
        "HEELFLIP, 0.75, 15", "SHOVE_IT, 1, 0", "SHOVE_IT, 0.75, 15", "FRONTSIDE_SHOVE_IT, 1, 0",
        "FRONTSIDE_SHOVE_IT, 0.75, 0", "THREE_SIXTY_SHOVE_IT, 1, 0", "FRONTSIDE_THREE_SIXTY_SHOVE_IT, 1, 15",
        "OLLIE, 1, 0", "OLLIE, 0.75, 0", "OLLIE, 1, 30",
    )
    fun aTrick_LandsOnItsLandMark_WithoutAJump_FeetOnTheDeck(trick: TrickType, pop: Float, slope: Float) {
        val frames = flight(trick, PreferredStance.REGULAR, slope, pop)
        val landing = frames.indices.first { it > ASKED + 1 && frames[it].state == SkateState.RIDE }
        val marks = frames.flatMapIndexed { i, frame -> frame.events.map { i to it } }

        assertEquals(listOf("crouch", "snap", "pop", "flick", "catch", "land"), marks.map { it.second })
        val ended = marks.last().first
        assertTrue(ended in landing - 1..landing + 1, "land mark at $ended, touched at $landing")
        val flicked = marks[3].first
        val steps = frames.zipWithNext { a, b -> a.bones.zip(b.bones).maxOf { (p, q) -> p.distance(q) } }
        assertTrue(steps.drop(flicked).max() < MAX_STEP, "a bone moves ${steps.drop(flicked).max()} m in a frame")
        val along = frames.map { it.board.transformDirection(Vector3f(0f, 0f, 1f)) }
        val turned = along.drop(landing).zipWithNext { a, b -> 1f - abs(a.dot(b)) }.max()
        assertTrue(turned < 0.01f, "the board turns back after the landing")
        val rolling = frames.filterIndexed { i, _ -> i !in PULLED until landing + SETTLED }
        val off = rolling.flatMap { it.soles.orFail() }.maxOf { abs(it) }
        assertTrue(off < 0.02f, "a sole is $off m off the deck")
    }

    @ParameterizedTest
    @CsvSource("OLLIE, 0", "KICKFLIP, 30", "HEELFLIP, 0", "SHOVE_IT, 0", "FRONTSIDE_THREE_SIXTY_SHOVE_IT, 0")
    fun aGoofyTrick_IsTheMirrorOfTheRegularOne(trick: TrickType, slope: Float) {
        val regular = flight(trick, PreferredStance.REGULAR, slope, 1f)
        val goofy = flight(trick, PreferredStance.GOOFY, slope, 1f)

        regular.zip(goofy).forEachIndexed { i, (r, g) ->
            BONES.indices.forEach { b ->
                val other = g.bones[BONES.indexOf(MIRRORED[BONES[b]] ?: BONES[b])]
                val off = r.bones[b].distance(-other.x, other.y, other.z)
                assertTrue(off < 0.01f, "${BONES[b]} is $off m from the mirror at frame $i")
            }
            val board = Matrix4f().scaling(-1f, 1f, 1f).mul(g.board).scale(-1f, 1f, 1f)
            assertTrue(r.board.equals(board, 0.01f), "the board is not the mirror at frame $i")
        }
    }

    @ParameterizedTest
    @EnumSource(PreferredStance::class)
    fun heCrouches_WhereHisFeetStand(stance: PreferredStance) = SkateClipStage(stance, 0f).use { stage ->
        fun feet() = FEET.map { foot ->
            stage.toBoard().transformPosition(stage.at(foot)).apply { y = 0f }
        }
        val standing = feet()
        repeat(30) { stage.step(SkateIntent.NONE, held = 1f) }
        val moved = standing.zip(feet()) { a, b -> a.distance(b) }
        assertTrue(moved.max() < 0.05f, "his feet move $moved m along the deck")
    }

    @Test
    fun heGoesStraightDownIntoTheCrouch_FromTheLowStanceAtSpeed() =
        SkateClipStage(PreferredStance.REGULAR, 0f).use { stage ->
            stage.body.linearVelocity = Vector3f(0f, 0f, 8f)
            repeat(40) { stage.step(SkateIntent.NONE) }
            val rolling = stage.at("Hips").y
            val highest = (0 until 20).maxOf {
                stage.step(SkateIntent.NONE, held = 1f)
                stage.at("Hips").y
            }
            assertTrue(highest - rolling < 0.02f, "his hips rise ${highest - rolling} m first")
        }

    @Test
    fun rollingOffALedge_IsNoPop() = SkateClipStage(PreferredStance.REGULAR, 0f).use { stage ->
        val body = stage.body.rawBody.orFail()
        body.setLocation(body.getLocation(Vector3f()).add(0f, 2f, 0f))
        val states = (0 until 30).map {
            stage.step(SkateIntent.NONE)
            val level = stage.board.transformDirection(Vector3f(0f, 0f, 1f)).y
            assertTrue(abs(level) < 0.05f, "the nose is $level up")
            stage.animator.stateMachine.orFail().currentState
        }
        assertTrue("skate_air" in states && "ollie_pop" !in states, states.distinct().toString())
    }

    private companion object {
        const val FRAMES = 130
        const val PULLED = 10
        const val ASKED = 40
        const val FLICK = 4

        const val SETTLED = 3

        const val MAX_STEP = 0.135f
        val FEET = listOf("LeftToeBase", "RightToeBase")
        val BONES = listOf("Hips", "Head", "LeftFoot", "RightFoot", "LeftHand", "RightHand")
        val MIRRORED = BONES.filter { it.startsWith("Left") }.map { it to it.replace("Left", "Right") }
            .flatMap { (l, r) -> listOf(l to r, r to l) }.toMap()
    }
}
