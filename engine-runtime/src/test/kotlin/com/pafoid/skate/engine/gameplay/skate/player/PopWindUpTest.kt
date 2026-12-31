package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A pop that waits for its clip's crouch. */
class PopWindUpTest {
    private val step = SkateStep()
    private val combo = ComboTracker(SkateComboComponent())

    private fun skater(delay: Float) = SkateStateComponent(
        air = AirTuning(popDelaySec = delay),
        animations = DEFAULT_SKATE_ANIMATIONS + ("KICKFLIP" to "kickflip"),
    ).also {
        it.state = SkateState.RIDE
    }

    private fun SkateStateComponent.frame(
        asked: SkateIntent = SkateIntent.NONE,
        grounded: Boolean = true,
    ): CharacterMotion {
        intent = asked
        return step.update(this, combo, CharacterInput(grounded = grounded, horizontalSpeed = 3f), DT)
    }

    private val kickflip = SkateIntent(trick = TrickType.KICKFLIP)

    @Test
    fun theClipStartsWithThePress_AndTheImpulseComesWithThePop() {
        val skater = skater(delay = 4 * DT)

        val pressed = skater.frame(kickflip)
        assertEquals("kickflip", pressed.animation)
        assertNull(pressed.impulse)
        assertEquals(SkateState.RIDE, skater.state, "still rolling")

        val waits = (1..3).map { skater.frame() }
        assertEquals(List(3) { null }, waits.map { it.impulse })
        val popped = skater.frame()
        assertNotNull(popped.impulse)
        assertEquals("kickflip", popped.animation)
        assertEquals(TrickType.KICKFLIP, skater.trick)
    }

    @Test
    fun aFlipAskedWhileItWindsUp_ComesOutWithThePop() {
        val skater = skater(delay = 4 * DT)
        assertEquals("ollie", skater.frame(SkateIntent(olliePressed = true, popStrength = 0.6f)).animation)
        assertEquals("kickflip", skater.frame(SkateIntent(airTrick = TrickType.KICKFLIP)).animation)
        repeat(3) { skater.frame() }

        assertEquals(TrickType.KICKFLIP, skater.trick)
        assertEquals(0.6f, skater.popStrength, "as strong as it was charged")
    }

    @Test
    fun rollingOffAnEdgeMeanwhile_ForgetsThePop() {
        val skater = skater(delay = 4 * DT)
        skater.frame(kickflip)

        val fell = (1..10).map { skater.frame(grounded = false) } + (1..10).map { skater.frame() }

        assertEquals(List(20) { null }, fell.map { it.impulse })
        assertNull(skater.trick)
    }

    @Test
    fun aFlipAskedAfterThePop_KeepsTheOlliesClip() {
        val skater = skater(delay = 0f)
        assertNotNull(skater.frame(SkateIntent(olliePressed = true)).impulse)

        assertEquals("ollie", skater.frame(SkateIntent(airTrick = TrickType.KICKFLIP), grounded = false).animation)
        assertEquals(TrickType.KICKFLIP, skater.trick)
    }

    private companion object {
        const val DT = 1f / 60f
    }
}
