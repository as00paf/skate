package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

/** A trick that has a clip of its own. */
class TrickClipTest {
    private val step = SkateStep()
    private val combo = ComboTracker(SkateComboComponent())
    private val skater = SkateStateComponent(animations = DEFAULT_SKATE_ANIMATIONS + ("KICKFLIP" to "kickflip"))
        .also { it.state = SkateState.RIDE }

    private fun frame(asked: SkateIntent, grounded: Boolean = true): CharacterMotion {
        skater.intent = asked
        return step.update(skater, combo, CharacterInput(grounded = grounded, horizontalSpeed = 3f), 1f / 60f)
    }

    @Test
    fun aFlipThatPops_PlaysItsClipThroughTheJump() {
        val popped = frame(SkateIntent(trick = TrickType.KICKFLIP))

        assertNotNull(popped.impulse)
        assertEquals("kickflip", popped.animation)
        assertEquals("kickflip", frame(SkateIntent.NONE, grounded = false).animation)
    }

    @Test
    fun aFlipAskedAfterThePop_KeepsTheOlliesClip() {
        assertNotNull(frame(SkateIntent(olliePressed = true)).impulse)

        assertEquals("ollie", frame(SkateIntent(airTrick = TrickType.KICKFLIP), grounded = false).animation)
        assertEquals(TrickType.KICKFLIP, skater.trick)
    }
}
