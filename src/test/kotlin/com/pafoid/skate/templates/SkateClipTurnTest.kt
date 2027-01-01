package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.skate.input.PushFoot
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.testing.orFail
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.math.PI
import kotlin.math.abs

class SkateClipTurnTest {
    private class Watch(val stage: SkateClipStage) {
        private val soles = ShoeSoles(stage.pose.skeleton)
        private val ahead = stage.bone("Head").invert().transformDirection(Vector3f(0f, 0f, 1f))
        private var before = BONES.map(stage::at)
        val states = linkedSetOf<String>()
        val steps = mutableListOf<Pair<Float, String>>()

        val state: String get() = stage.animator.stateMachine.orFail().leadState
        val looksAhead: Float get() = stage.bone("Head").transformDirection(Vector3f(ahead)).z
        val offTheDeck: Float get() = soles.heights(stage.pose, stage.toBoard()).maxOf { abs(it) }

        fun step(intent: SkateIntent, held: Float = 0f) {
            stage.step(intent, held)
            val now = BONES.map(stage::at)
            states += state
            val moved = before.zip(now) { a, b -> a.distance(b) }
            val bone = BONES[moved.indexOf(moved.max())]
            steps += moved.max() to "$bone in $state, step ${steps.size}"
            before = now
        }

        fun assertSmooth() {
            val worst = steps.maxBy { it.first }
            assertTrue(worst.first < MAX_STEP, "${worst.first} m in a frame: ${worst.second}")
        }
    }

    private fun watch(stance: PreferredStance, test: (Watch) -> Unit) =
        SkateClipStage(stance, 0f).use { test(Watch(it)) }

    private fun Watch.fly(asked: (Int) -> SkateIntent) {
        repeat(40) { step(steered(asked(0)), held = if (it in 10 until 36) 1f else 0f) }
        var frame = 0
        do {
            step(asked(frame++))
            if (frame == POPPED) steps.clear()
        } while (stage.skate.state == SkateState.AIR || frame < 5)
    }

    private fun steered(intent: SkateIntent) = SkateIntent(move = Vector2f(intent.move))

    @ParameterizedTest
    @CsvSource(
        "REGULAR, OLLIE, 1", "REGULAR, OLLIE, -1", "GOOFY, OLLIE, 1", "REGULAR, KICKFLIP, -1", "GOOFY, SHOVE_IT, 1",
    )
    fun a180_LandsFakie_LookingWhereHeGoes(stance: PreferredStance, trick: TrickType, side: Float) = watch(stance) {
        val skate = it.stage.skate
        it.fly { frame ->
            val turning = abs(skate.spinTurn) < PI * 0.97f
            SkateIntent(trick = trick.takeIf { frame == 0 }, move = Vector2f(if (turning) side else 0f, 0f))
        }

        assertTrue(skate.fakie, "he lands in ${skate.state}")
        assertTrue(it.looksAhead < -0.4f, "his head looks ${it.looksAhead} ahead at the touch")
        repeat(60) { _ -> it.step(SkateIntent.NONE) }
        assertTrue("land" in it.states, it.states.toString())
        assertTrue(it.looksAhead < -0.7f, "his head looks ${it.looksAhead} ahead in fakie")
        it.assertSmooth()
        assertTrue(it.offTheDeck < 0.02f, "a sole is ${it.offTheDeck} m off the deck")
    }

    @ParameterizedTest
    @CsvSource("REGULAR, LEFT", "GOOFY, RIGHT")
    fun inFakie_HePushesWithTheFootThatIsBehind(stance: PreferredStance, behind: PushFoot) = watch(stance) {
        val skate = it.stage.skate
        skate.fakie = true
        fun roll(frames: Int, intent: SkateIntent): Set<Int> = (0 until frames).flatMap { _ ->
            it.stage.body.linearVelocity = Vector3f(0f, it.stage.body.linearVelocity.y, -3f)
            it.step(intent)
            it.stage.held()
        }.toSet()
        roll(60, SkateIntent.NONE)
        assertFalse(it.stage.animator.stateMachine.orFail().turned)
        val push = SkateIntent(pushHeld = true, pushFoot = behind)

        assertEquals(setOf(behind.ordinal), roll(120, push))
        assertEquals("push", it.state)
        roll(60, SkateIntent.NONE)
        assertTrue(it.stage.animator.stateMachine.orFail().turned)
        assertTrue(it.looksAhead < -0.7f, "his head looks ${it.looksAhead} ahead")
        assertTrue(it.offTheDeck < 0.02f, "a sole is ${it.offTheDeck} m off the deck")
        it.assertSmooth()
    }

    @ParameterizedTest
    @CsvSource(
        "KICKFLIP, 2, kickflip", "KICKFLIP, 9, late_kickflip", "HEELFLIP, 9, late_heelflip",
        "SHOVE_IT, 9, late_shove_it", "FRONTSIDE_SHOVE_IT, 9, late_fs_shove_it",
    )
    fun aFlipAskedAfterThePop_PlaysAClip_AndLands(trick: TrickType, asked: Int, clip: String) =
        watch(PreferredStance.REGULAR) {
            it.fly { frame -> SkateIntent(olliePressed = frame == 0, airTrick = trick.takeIf { frame == asked }) }

            assertEquals(trick, it.stage.character.lastLandedTrick)
            repeat(60) { _ -> it.step(SkateIntent.NONE) }
            assertEquals(listOf("ollie_pop", clip, "land"), it.states.filter { state -> state !in RIDING })
            it.assertSmooth()
            assertTrue(it.offTheDeck < 0.02f, "a sole is ${it.offTheDeck} m off the deck")
        }

    private companion object {
        const val MAX_STEP = 0.14f
        const val POPPED = 9
        val RIDING = setOf("ride", "ride_idle", "skate_crouch")
        val BONES = listOf("Hips", "Head", "LeftFoot", "RightFoot", "LeftHand", "RightHand")
    }
}
