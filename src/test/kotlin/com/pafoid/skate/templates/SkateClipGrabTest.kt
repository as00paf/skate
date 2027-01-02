package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.skate.input.PushFoot
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.player.GrabType
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.testing.orFail
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.math.abs

class SkateClipGrabTest {
    private class Flight(val stage: SkateClipStage) {
        var step = 0f
        var stepAt = ""
        private var before = place()
        private val skate = stage.skate

        private fun place() = BONES.map(stage::at)

        fun step(intent: SkateIntent) {
            stage.step(intent)
            val now = place()
            val moves = now.zip(before) { a, b -> a.distance(b) }
            val popping = skate.state == SkateState.AIR && skate.grabbing.type == null && !skate.grabbing.over
            if (moves.max() > step && !popping) {
                step = moves.max()
                stepAt = "${BONES[moves.indexOf(step)]} in ${stage.animator.stateMachine.orFail().leadState}"
            }
            before = now
        }

        fun fly(hold: SkateIntent, early: Float, trick: TrickType = TrickType.OLLIE, each: () -> Unit) {
            step(hold.copy(trick = trick))
            step = 0f
            var frames = 0
            while ((skate.state == SkateState.AIR || frames == 0) && frames++ < 90) {
                val falls = skate.verticalSpeed < 0f
                val left = (stage.body.getWorldPosition().y - GROUND) / -skate.verticalSpeed
                step(if (falls && left < early) hold.copy(grabLeft = false, grabRight = false) else hold)
                each()
            }
        }

        fun offTheEdge(side: String): Float {
            val finger = stage.bone("${side}HandMiddle2").getTranslation(Vector3f())
            val at = stage.toBoard().transformPosition(finger)
            val beside = Vector2f(abs(at.x) - HALF_WIDTH, at.y - EDGE).length()
            val ahead = Vector2f(abs(at.z) - HALF_LENGTH, at.y - KICK).length()
            return minOf(if (abs(at.z) < STRAIGHT) beside else ahead, ahead)
        }
    }

    private fun flight(stance: PreferredStance, body: (Flight) -> Unit) =
        SkateClipStage(stance, 0f).use { body(Flight(it)) }

    @ParameterizedTest
    @CsvSource(
        "REGULAR, Left, 0, MELON", "REGULAR, Left, 1, NOSEGRAB", "REGULAR, Right, 0, INDY",
        "REGULAR, Right, -1, TAILGRAB", "REGULAR, Both, 0, DOUBLE", "REGULAR, Both, 1, ROCKET",
        "GOOFY, Left, 0, INDY", "GOOFY, Left, -1, TAILGRAB", "GOOFY, Right, 0, MELON", "GOOFY, Both, 1, ROCKET",
    )
    fun inAGrab_TheHandIsOnTheEdge_AndHeLands(stance: PreferredStance, hands: String, aim: Float, grab: GrabType) =
        flight(stance) { holdsAndLands(it, hands, aim, grab) }

    @ParameterizedTest
    @CsvSource("REGULAR, Left, INDY", "REGULAR, Right, MELON", "GOOFY, Left, MELON")
    fun inSwitchStance_TheSameTriggerIsTheSameHand(stance: PreferredStance, hand: String, grab: GrabType) =
        flight(stance) {
            it.stage.skate.fakie = true
            fun roll(intent: SkateIntent, frames: Int) = repeat(frames) { _ ->
                it.stage.body.linearVelocity = Vector3f(0f, it.stage.body.linearVelocity.y, -3f)
                it.step(intent)
            }
            val behind = if (stance == PreferredStance.REGULAR) PushFoot.LEFT else PushFoot.RIGHT
            roll(SkateIntent.NONE, 60)
            roll(SkateIntent(pushHeld = true, pushFoot = behind), 120)
            roll(SkateIntent.NONE, 60)
            holdsAndLands(it, hand, 0f, grab)
            assertTrue(it.stage.skate.fakie)
        }

    private fun holdsAndLands(it: Flight, hands: String, aim: Float, grab: GrabType) {
        val sides = if (hands == "Both") listOf("Left", "Right") else listOf(hands)
        val hold = SkateIntent(grabLeft = "Left" in sides, grabRight = "Right" in sides, grabAim = aim)
        var farthest = 0f
        var held = 0
        it.fly(hold, early = 0.1f) {
            val grabbing = it.stage.skate.grabbing
            if (grabbing.type != null && grabbing.time >= it.stage.skate.grab.reachSec) {
                assertEquals(grab, grabbing.type)
                farthest = maxOf(farthest, sides.maxOf(it::offTheEdge))
                held++
            }
        }

        assertTrue(held > 10, "held for $held frames")
        assertTrue(farthest < 0.04f, "the fingers are $farthest m from the edge")
        assertEquals(SkateState.RIDE, it.stage.skate.state)
        repeat(40) { _ -> it.step(SkateIntent.NONE) }
        assertTrue(it.step < MAX_STEP, "a bone moves ${it.step} m in a frame: ${it.stepAt}")
    }

    @Test
    fun aKickflip_IsCaughtBeforeTheGrab() = flight(PreferredStance.REGULAR) {
        it.stage.skate.air.ollieImpulse *= 1.3f
        var grabbed = false
        it.fly(SkateIntent(grabRight = true), early = 0.1f, TrickType.KICKFLIP) {
            grabbed = grabbed || it.stage.skate.grabbing.type == GrabType.INDY
        }

        assertTrue(grabbed)
        assertEquals(TrickType.KICKFLIP, it.stage.character.lastLandedTrick)
    }

    @ParameterizedTest
    @CsvSource("REGULAR", "GOOFY")
    fun holdingOnAtTheLanding_TakesHimOffTheBoard(stance: PreferredStance) = flight(stance) {
        it.fly(SkateIntent(grabRight = true), early = 0f) {}

        assertFalse(it.stage.rider.mounted)
        repeat(300) { _ -> it.stage.step() }
        assertTrue(it.stage.drawn("Head").y > 1.4f, "he is not on his feet")
    }

    private companion object {
        val BONES = listOf("Hips", "Head", "LeftFoot", "RightFoot", "LeftHand", "RightHand")
        const val MAX_STEP = 0.25f
        const val GROUND = 200f
        const val HALF_WIDTH = 0.1f
        const val HALF_LENGTH = 0.4f
        const val STRAIGHT = 0.3f
        const val EDGE = 0.038f
        const val KICK = 0.066f
    }
}
