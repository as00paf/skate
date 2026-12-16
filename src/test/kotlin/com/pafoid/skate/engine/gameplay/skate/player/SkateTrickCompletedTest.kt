package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.systems.SkateStateSystem
import com.pafoid.skate.engine.events.TrickCompleted
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.skate.input.ControlSchemes
import com.pafoid.skate.engine.gameplay.skate.input.FakeActions
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
import org.joml.Vector2f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The skate state publishes [TrickCompleted] itself, once per landed air trick: no HUD does it for the game. */
class SkateTrickCompletedTest {

    private val dt = 1f / 60f
    private val events = EventSystem()
    private val completed = mutableListOf<TrickCompleted>()
    private val rider: SkateCharacter

    init {
        SkateControls.select(ControlSchemes.BUTTONS.id)
        events.subscribe<TrickCompleted> { completed += it }
        rider = GameObject("Skater").addComponent(PlayerController()).withSkateComponents().skater.also { it.mounted = true }
    }

    @AfterEach
    fun resetScheme() = SkateControls.select(ControlSchemes.DEFAULT.id)

    /** One [SkateStateSystem] step: the rider advances, then publishes what it landed. */
    private fun frame(actions: FakeActions = FakeActions(), move: Vector2f = Vector2f(), grounded: Boolean = true) {
        val before = rider.landedTricks
        rider.update(CharacterInput(move = move, grounded = grounded, horizontalSpeed = 3f, actions = actions), dt)
        SkateStateSystem.publishLanded(rider, before, events)
    }

    /** An ollie, then the flip button with left in the air. */
    private fun kickflip() {
        frame()
        frame(FakeActions.skate(ollie = true))
        frame(FakeActions(pressed = setOf(SkateActions.FLIP)), Vector2f(-1f, 0f), grounded = false)
    }

    @Test
    fun aLandedKickflip_PublishesOneTrickCompleted() {
        kickflip()
        repeat(37) { frame(grounded = false) }
        assertEquals(emptyList<TrickCompleted>(), completed, "nothing while in the air")
        frame()
        repeat(30) { frame() }

        assertEquals(listOf(TrickCompleted(TrickType.KICKFLIP.nameKey, 0, 1f)), completed)
    }

    @Test
    fun anUnfinishedFlip_Bails_AndPublishesNothing() {
        kickflip()
        repeat(12) { frame(grounded = false) }
        frame()

        assertEquals("BAIL", rider.state)
        assertEquals(emptyList<TrickCompleted>(), completed)
    }

    @Test
    fun noEvents_NoCrash() {
        kickflip()
        repeat(37) { frame(grounded = false) }
        val before = rider.landedTricks
        rider.update(CharacterInput(grounded = true, horizontalSpeed = 3f), dt)
        SkateStateSystem.publishLanded(rider, before, null)
        assertEquals(before + 1, rider.landedTricks)
    }
}
