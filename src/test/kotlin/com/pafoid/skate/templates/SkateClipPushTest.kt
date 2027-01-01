package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.player.SkateMark
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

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

            assertEquals(3, strides.size)
            val rising = frames.indices.filter { frames[it].gained > 0f }
            val pushing = strides.flatMap { (plant, toeOff) -> plant..toeOff + 1 }
            assertTrue(pushing.containsAll(rising), "speed rises at $rising, the foot pushes in $strides")
            assertTrue(rising.size > strides.size * 10, "$rising")
        }
    }
}
