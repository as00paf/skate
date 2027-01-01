package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.skate.input.PushFoot
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.player.SkateMark
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class SkateClipPushTest {
    private class Frame(val gained: Float, val marks: List<String>)

    private fun SkateClipStage.frame(intent: SkateIntent): Frame {
        val before = body.linearVelocity.length()
        step(intent)
        val marks = animator.stateMachine.orFail().firedEvents.map { it.name }
        return Frame(body.linearVelocity.length() - before, marks)
    }

    @Test
    fun inAScene_TheBoardSpeedsUpOnlyWhileTheFootOfTheClipPushes() {
        SkateClipStage(PreferredStance.REGULAR, 0f).use { stage ->
            val frames = List(300) { stage.frame(SkateIntent(pushHeld = true)) }
            fun at(mark: String) = frames.indices.filter { mark in frames[it].marks }
            val strides = at(SkateMark.PLANT).zip(at(SkateMark.TOE_OFF))

            assertEquals(4, strides.size)
            val rising = frames.indices.filter { frames[it].gained > 0f }
            val pushing = strides.flatMap { (plant, toeOff) -> plant..toeOff + 1 }
            assertTrue(pushing.containsAll(rising), "speed rises at $rising, the foot pushes in $strides")
            assertTrue(rising.size > strides.size * 10, "$rising")
        }
    }

    @ParameterizedTest
    @CsvSource("RIGHT, 0", "LEFT, 0", "RIGHT, 8", "LEFT, 8")
    fun onTheFlatAndUphill_TheSpeedRisesOnlyWithThePushingFootOnTheGround(foot: PushFoot, uphill: Float) {
        SkateClipStage(PreferredStance.REGULAR, -uphill).use { stage ->
            stage.skate.fakie = false
            stage.body.linearVelocity = Vector3f(0f, 0f, 3f)
            stage.step()
            val down = mutableListOf<Int>()
            val rising = mutableListOf<Int>()
            repeat(300) { i ->
                if (stage.frame(SkateIntent(pushHeld = true, pushFoot = foot)).gained > SETTLING) rising += i
                if (stage.held() == listOf(foot.ordinal)) down += i
            }

            assertTrue(rising.size > 20, "speed rises at $rising")
            val near = down.flatMap { it..it + 2 }
            assertTrue(near.containsAll(rising), "speed rises at $rising, the foot is down at $down")
        }
    }

    @Test
    fun aMongoPushLetGo_IsFinishedWithTheFrontFoot() {
        SkateClipStage(PreferredStance.REGULAR, 0f).use { stage ->
            repeat(6) { stage.step(SkateIntent(pushHeld = true, pushFoot = PushFoot.LEFT)) }
            val feet = mutableSetOf<Int>()
            val asked = mutableSetOf<String?>()
            repeat(80) {
                stage.step(SkateIntent.NONE)
                feet += stage.held()
                asked += stage.animator.stateMachine.orFail().leadState
            }

            assertEquals(setOf(PushFoot.LEFT.ordinal), feet)
            assertTrue("push" !in asked, "$asked")
        }
    }

    private companion object {
        const val SETTLING = 0.02f
    }
}
