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
        AnimationLoader().loadAnimations("assets/Animations/Skate/$clip.skanim").single().marks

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
    fun theSkateClips_CarryEveryMarkTheGameFollows() {
        assertEquals(listOf("crouch", "snap"), marks("skate_crouch").map { it.name })
        val flips = listOf("kickflip", "heelflip", "shove_it", "fs_shove_it", "shove_it_360", "fs_shove_it_360")
        for (trick in flips) {
            assertEquals(listOf("flick", "catch", "land"), marks("skate_late_$trick").map { it.name }, trick)
        }
        for (trick in flips + "ollie_pop") {
            val flip = marks("skate_$trick")
            assertEquals(listOf("pop", "flick", "catch", "land"), flip.map { it.name }, trick)
            assertEquals(0f, flip.timeOf("pop"))
            assertTrue(flip.zipWithNext().all { (a, b) -> a.time < b.time })
        }
        for (push in listOf("skate_push", "skate_push_start", "skate_push_mongo", "skate_push_mongo_start")) {
            assertEquals(listOf("step_off", "plant", "toe_off", "step_on"), marks(push).map { it.name }, push)
        }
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
