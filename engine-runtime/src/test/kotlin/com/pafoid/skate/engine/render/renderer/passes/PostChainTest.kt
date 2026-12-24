package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.render.renderer.passes.PostChain.Target
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PostChainTest {

    @Test
    fun noStepReadsItsOwnTarget() {
        for (n in 1..PostEffect.entries.size) {
            for (step in PostChain.plan(n)) assertNotEquals(step.source, step.destination, "n=$n $step")
        }
    }

    /** SSAO samples the scene depth and the debug pass tests against it, so the scene is never a destination. */
    @Test
    fun effectsNeverWriteTheSceneTarget() {
        for (n in 1..PostEffect.entries.size) {
            assertTrue(PostChain.plan(n).none { it.destination == Target.SCENE }, "n=$n")
        }
    }

    @Test
    fun firstEffectReadsTheSceneAndEachNextReadsThePreviousOutput() {
        val steps = PostChain.plan(4)
        assertEquals(Target.SCENE, steps[0].source)
        for (i in 1 until steps.size) assertEquals(steps[i - 1].destination, steps[i].source)
        assertEquals(
            listOf(Target.PING, Target.PONG, Target.PING, Target.PONG),
            steps.map { it.destination },
        )
    }

    @Test
    fun resultTargetIsTheLastDestination() {
        assertEquals(Target.SCENE, PostChain.resultTarget(0))
        for (n in 1..PostEffect.entries.size) assertEquals(PostChain.plan(n).last().destination, PostChain.resultTarget(n))
    }

    @Test
    fun noEffectsMeansNoSteps() {
        assertTrue(PostChain.plan(0).isEmpty())
    }
}
