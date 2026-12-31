package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.animation.timeOf
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The marks of a clip, from its file to the events of the state that plays it. */
class ClipMarksTest {
    private fun marks(clip: String): List<ClipMark> =
        AnimationLoader().loadAnimations("docs/testing/ANI-91/Assets/Animations/$clip.skanim").single().marks

    private fun fired(loop: Boolean, seconds: Float): List<String> {
        val marks = listOf(ClipMark(0f, "pop"), ClipMark(0.2f, "catch"), ClipMark(0.5f, "land"))
        val clip = ClipMotion("flip", 0.5f, marks = marks) { _, _ -> }
        val states = listOf(StateDef("flip", "flip", loop = loop))
        val asset = AnimationControllerAsset("skater", "flip", states, emptyList())
        val machine = AnimationStateMachine(asset, mapOf("flip" to clip), 1)
        return (1..(seconds * 60f).toInt()).flatMap {
            machine.update(1f / 60f)
            machine.firedEvents.map { event -> event.name }
        }
    }

    @Test
    fun theSampleClips_CarryEveryMarkTheGameFollows() {
        assertEquals(listOf("crouch", "snap"), marks("skate_kickflip_crouch").map { it.name })
        assertEquals(listOf("pop", "flick", "catch", "land"), marks("skate_kickflip").map { it.name })
        assertEquals(listOf("plant", "toe_off"), marks("skate_push_regular").map { it.name })
        assertEquals(0f, marks("skate_kickflip").timeOf("pop"))
        assertTrue(marks("skate_kickflip").zipWithNext().all { (a, b) -> a.time < b.time })
    }

    @Test
    fun eachMarkIsSentOnce_TheOneAtTheEndToo_WhileTheClipHolds() {
        assertEquals(listOf("pop", "catch", "land"), fired(loop = false, seconds = 1f))
    }

    @Test
    fun aLoopSendsItsMarksEveryTurn() {
        assertEquals(2, fired(loop = true, seconds = 0.9f).count { it == "catch" })
    }
}
