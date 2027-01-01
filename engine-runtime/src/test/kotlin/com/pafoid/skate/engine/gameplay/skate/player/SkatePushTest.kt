package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.ClipMotion
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.skate.input.FakeActions
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.net.SkaterNetInput
import com.pafoid.skate.engine.gameplay.skate.net.SkaterPredictionStep
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Speed only comes while the foot pushes; then the board rolls. The numbers are those of real riders
 * (docs/animation/skater-controller.md, "How a push speeds you up").
 */
class SkatePushTest {
    private val cfg = SkateControllerConfig()
    private val dt = 1f / 60f

    private inner class Ride(
        var speed: Float = 0f,
        private val character: SkateCharacter = SkateCharacter.standalone(cfg),
    ) {
        val skate = character.skate
        var metres = 0f

        init {
            character.mounted = true
            skate.groundSurface = SurfaceTypes.CONCRETE
        }

        fun frame(vararg held: String): Float {
            val actions = FakeActions(down = held.toSet())
            val motion = character.update(CharacterInput(actions = actions, horizontalSpeed = speed), dt)
            val before = speed
            speed = motion.horizontalVelocity?.length() ?: 0f
            metres += speed * dt
            return speed - before
        }

        fun seconds(seconds: Float, vararg held: String) = repeat((seconds / dt).toInt()) { frame(*held) }
    }

    private fun pushed(foot: String, from: Float = 0f): Float =
        Ride(from).also { it.seconds(cfg.push.toeOff + 0.1f, foot) }.speed

    /** A skater whose push clip has the marks at 0.3 s and 0.8 s of 1 s, played at [rate]. */
    private fun withClip(rate: Float): Pair<Ride, AnimationStateMachine> {
        val marks = listOf(ClipMark(0.3f, SkateMark.PLANT), ClipMark(0.8f, SkateMark.TOE_OFF))
        val clip = ClipMotion("push", 1f, marks = marks) { _, _ -> }
        val states = listOf(StateDef("push", "push", loop = true))
        val asset = AnimationControllerAsset("skater", "push", states, emptyList())
        val animator = Animator()
        val machine = animator.useController(asset, TestHumanoid.skeleton(), mapOf("push" to clip))
        machine.playbackRates["push"] = rate
        val go = GameObject("skater").also { it.addComponent(animator) }.withSkateComponents(cfg)
        return Ride(character = go.skater) to machine
    }

    @Test
    fun speedRises_OnlyBetweenTheMarksOfTheClipThatPlays_AtAnyRate() {
        for (rate in listOf(0.7f, 1f, 1.35f)) {
            val (ride, machine) = withClip(rate)
            ride.frame(SkateActions.PUSH)
            val rises = mutableListOf<Float>()
            repeat((1f / rate / dt).toInt()) {
                machine.update(dt)
                if (ride.frame(SkateActions.PUSH) > 0f) rises += machine.leadTime
            }
            val step = rate * dt
            assertEquals(0.3f, rises.first(), step + 1e-3f, "rate $rate: from the plant")
            assertEquals(0.8f, rises.last(), step + 1e-3f, "rate $rate: to the toe-off")
            assertEquals((0.5f / step), rises.size.toFloat(), 2f, "rate $rate: all the way")
            assertEquals(cfg.push.gain, ride.speed, 0.25f, "rate $rate: the same whole push")
        }
    }

    @Test
    fun aPushGivesLess_TheFasterHeGoes_AndWithTheFrontFoot() {
        val standing = pushed(SkateActions.PUSH)
        assertEquals(cfg.push.gain, standing, 0.1f)
        assertEquals(0.85f * standing, pushed(SkateActions.PUSH_LEFT), 0.05f)
        val gains = listOf(2f, 4f, 6f).map { from -> cfg.push.pushed(from, 1f, mongo = false) - from }
        listOf(1.65f, 1.1f, 0.55f).zip(gains).forEach { (expected, gain) -> assertEquals(expected, gain, 0.01f) }
        val inSteps = (1..12).fold(4f) { speed, _ -> cfg.push.pushed(speed, 1f / 12f, mongo = false) }
        assertEquals(5.1f, inSteps, 1e-3f, "in however many frames")
        assertEquals(9f, cfg.push.pushed(9f, 1f, mongo = false), "already faster than a leg")
    }

    @Test
    fun pushingOnTheFlat_EndsAtTheSpeedOfARealSkater() {
        val ride = Ride()
        ride.seconds(60f, SkateActions.PUSH)
        val turn = (1..(cfg.push.cycleSeconds / dt).toInt()).map { ride.frame(SkateActions.PUSH); ride.speed }
        assertTrue(turn.max() in 5.7f..6.3f, "top speed ${turn.max()} m/s")
        assertTrue(turn.min() > 4.5f, "between two pushes ${turn.min()} m/s")
    }

    @Test
    fun from6MetresPerSecond_TheBoardRollsABelievableWay() {
        val ride = Ride(6f)
        var seconds = 0f
        while (ride.speed > 0f && seconds < 120f) {
            ride.frame()
            seconds += dt
        }
        assertTrue(ride.metres in 45f..65f, "${ride.metres} m in $seconds s")
        assertTrue(seconds in 15f..30f, "$seconds s")
    }

    @Test
    fun aTapIsAWholePush_UnlessHeBrakes() {
        val tapped = Ride()
        tapped.frame(SkateActions.PUSH)
        tapped.seconds(1f)
        assertEquals(pushed(SkateActions.PUSH), tapped.speed, 0.1f)
        assertEquals(SkateState.RIDE, tapped.skate.state)
        tapped.seconds(2f)
        assertTrue(tapped.speed < 2f, "one tap, one push: ${tapped.speed} m/s")

        val braked = Ride()
        braked.frame(SkateActions.PUSH)
        braked.seconds(1f, SkateActions.BRAKE)
        assertEquals(0f, braked.speed)
    }

    @Test
    fun predictionPushesLikeTheSkater() {
        val ride = Ride().also { it.skate.groundSurface = null }
        val go = GameObject("net").also { it.addComponent(Transform()); it.addComponent(NetState()) }
        val step = SkaterPredictionStep(cfg)
        var before = 0f
        repeat(600) { i ->
            val push = i % 240 < 200
            ride.frame(*listOfNotNull(SkateActions.PUSH_LEFT.takeIf { push }).toTypedArray())
            assertEquals(ride.speed, before, 0.05f, "tick $i, a frame behind")
            step.step(go, SkaterNetInput(push = push, mongo = push).encode(), dt)
            before = SkaterPredictionStep.speed(go)
        }
    }
}
