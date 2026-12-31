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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import kotlin.math.abs

class SkateClipTrickTest {
    private class Frame(
        val state: SkateState,
        val events: List<String>,
        val bones: List<Vector3f>,
        val board: Matrix4f,
        val soles: List<Float>?,
    )

    private fun kickflip(stance: PreferredStance, slope: Float, pop: Float): List<Frame> =
        SkateClipStage(stance, slope).use { stage ->
            val soles = ShoeSoles(stage.pose.skeleton)
            stage.skate.air.ollieImpulse *= pop
            val frames = (0 until FRAMES).map { i ->
                val held = if (i in PULLED until ASKED - FLICK) 1f else 0f
                stage.step(if (i == ASKED) SkateIntent(trick = TrickType.KICKFLIP) else SkateIntent.NONE, held)
                Frame(
                    stage.skate.state,
                    stage.animator.stateMachine.orFail().firedEvents.map { it.name },
                    BONES.map(stage::at),
                    Matrix4f(stage.model).invert().mul(stage.board),
                    if (stage.skate.state != SkateState.AIR) soles.heights(stage.pose, stage.toBoard()) else null,
                )
            }
            assertEquals(1, stage.character.landedTricks)
            frames
        }

    @ParameterizedTest
    @CsvSource("1, 0", "0.75, 0", "1, 15", "0.75, 30")
    fun aKickflip_LandsOnItsLandMark_WithoutAJump_FeetOnTheDeck(pop: Float, slope: Float) {
        val frames = kickflip(PreferredStance.REGULAR, slope, pop)
        val landing = frames.indices.first { it > ASKED + 1 && frames[it].state == SkateState.RIDE }
        val marks = frames.flatMapIndexed { i, frame -> frame.events.map { i to it } }

        assertEquals(listOf("crouch", "snap", "pop", "flick", "catch", "land"), marks.map { it.second })
        val ended = marks.last().first
        assertTrue(ended in landing - 1..landing + 1, "land mark at $ended, touched at $landing")
        val flicked = marks[3].first
        val steps = frames.zipWithNext { a, b -> a.bones.zip(b.bones).maxOf { (p, q) -> p.distance(q) } }
        assertTrue(steps.drop(flicked).max() < MAX_STEP, "a bone moves ${steps.drop(flicked).max()} m in a frame")
        val rolling = frames.filterIndexed { i, _ -> i !in PULLED until landing + SETTLED }
        val off = rolling.flatMap { it.soles.orFail() }.maxOf { abs(it) }
        assertTrue(off < 0.02f, "a sole is $off m off the deck")
    }

    @ParameterizedTest
    @ValueSource(floats = [0f, 30f])
    fun aGoofyKickflip_IsTheMirrorOfTheRegularOne(slope: Float) {
        val regular = kickflip(PreferredStance.REGULAR, slope, 1f)
        val goofy = kickflip(PreferredStance.GOOFY, slope, 1f)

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

    private companion object {
        const val FRAMES = 130
        const val PULLED = 10
        const val ASKED = 40
        const val FLICK = 4

        const val SETTLED = 3

        const val MAX_STEP = 0.09f
        val BONES = listOf("Hips", "Head", "LeftFoot", "RightFoot", "LeftHand", "RightHand")
        val MIRRORED = BONES.filter { it.startsWith("Left") }.map { it to it.replace("Left", "Right") }
            .flatMap { (l, r) -> listOf(l to r, r to l) }.toMap()
    }
}
