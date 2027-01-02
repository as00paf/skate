package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.systems.SkateStateSystem
import com.pafoid.skate.engine.events.TrickCompleted
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.skate.input.FakeActions
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class GrabTest {
    private val config = SkateControllerConfig()
    private val rider = SkateCharacter.standalone(config).also { it.mounted = true }

    private fun step(
        vararg held: String, grounded: Boolean = false, press: String? = null,
        landingIn: Float = Float.NaN, rail: Boolean = false,
    ) {
        val actions = FakeActions(
            down = held.toSet(),
            pressed = setOfNotNull(press?.takeIf { it == SkateActions.FLIP }),
            tapped = setOfNotNull(press?.takeIf { it == SkateActions.OLLIE }),
        )
        rider.update(
            CharacterInput(
                actions = actions, grounded = grounded, horizontalSpeed = 3f, landingIn = landingIn,
                verticalSpeed = if (grounded) 0f else -1f,
                groundTag = if (rail) PrefabsGenerator.GRINDABLE_TAG else null,
            ),
            DT,
        )
    }

    private fun pop() {
        step(grounded = true)
        step(grounded = true, press = SkateActions.OLLIE)
    }

    private fun hold(frames: Int, vararg hands: String = arrayOf(LEFT)) = repeat(frames) { step(*hands) }

    private fun landedGrabs() = rider.combo.moves.filterIsInstance<ComboMove.Grab>()

    private fun pointsAfter(frames: Int): Int {
        pop()
        hold(frames)
        step()
        step(grounded = true)
        assertEquals("RIDE", rider.state)
        return landedGrabs().single().points.also { rider.respawn() }
    }

    @Test
    fun theLongerHeHolds_TheMorePoints() {
        val short = pointsAfter(20)
        val long = pointsAfter(50)

        assertTrue(short > config.grab.points, "$short")
        assertEquals(config.grab.pointsPerSecond * 30 * DT, (long - short).toFloat(), 1f)
    }

    @Test
    fun aGrabLetGoInTime_JoinsTheCombo_AndPublishesItsPoints() {
        val events = EventSystem()
        val told = mutableListOf<TrickCompleted>()
        events.subscribe<TrickCompleted> { told += it }
        pop()
        hold(30)
        val shown = rider.grabPoints
        step()
        assertNull(rider.grab)
        step(grounded = true)
        SkateStateSystem.publishGrabs(rider, events)

        assertEquals(listOf(ComboMove.Air(TrickType.OLLIE), ComboMove.Grab(GrabType.MELON, shown)), rider.combo.moves)
        assertEquals(listOf(TrickCompleted("trick.melon", shown, 1f)), told)
        repeat(40) { step(grounded = true) }
        assertEquals(shown, rider.combo.lastResult.orFail().points)
        SkateStateSystem.publishGrabs(rider, events)
        assertEquals(1, told.size)
    }

    @Test
    fun stillHoldingAtTheLanding_Bails_AndScoresNothing() {
        pop()
        hold(30)
        step(LEFT, grounded = true)

        assertEquals("BAIL", rider.state)
        assertEquals(BailCause.HELD_ON, rider.skate.bailing.cause)
        assertEquals(emptyList<ComboMove>(), landedGrabs())
        assertEquals(0, rider.combo.lastResult?.points ?: 0)
    }

    @Test
    fun aHandThatIsNotOnTheBoardYet_LandsWithoutABailOrPoints() {
        pop()
        hold(10)
        step(LEFT, grounded = true)

        assertEquals("RIDE", rider.state)
        assertEquals(emptyList<ComboMove>(), landedGrabs())
    }

    @Test
    fun tooCloseToTheGround_HeDoesNotReachForTheBoard() {
        pop()
        repeat(20) { step(LEFT, landingIn = 0.15f) }

        assertNull(rider.grab)
    }

    @Test
    fun aGrabWaitsForTheFlip_AndNoFlipStartsWithAHandOnTheBoard() {
        pop()
        step(LEFT, press = SkateActions.FLIP)
        repeat(20) { step(LEFT) }
        assertEquals(TrickType.KICKFLIP, rider.trick)
        assertNull(rider.grab)
        hold(20)
        assertEquals(GrabType.MELON, rider.grab)
        step()
        step(grounded = true)
        assertEquals(listOf("trick.kickflip", "trick.melon"), rider.combo.moves.map { it.label { key, _ -> key } })

        rider.respawn()
        pop()
        hold(20)
        step(LEFT, press = SkateActions.FLIP)
        assertEquals(TrickType.OLLIE, rider.trick)
    }

    @Test
    fun aRailTakesHimOnceHeLetsGo() {
        pop()
        hold(30)
        step(LEFT, rail = true)
        assertEquals("AIR", rider.state)
        step(rail = true)

        assertEquals(SkateState.GRIND, rider.current)
        assertEquals(GrabType.MELON, landedGrabs().single().type)
    }

    @Test
    fun changingHands_IsOneGrab_NamedByTheOneHeldLongest() {
        pop()
        hold(14)
        hold(20, LEFT, RIGHT)
        hold(3)
        step()
        step(grounded = true)

        assertEquals(GrabType.DOUBLE, landedGrabs().single().type)
    }

    @Test
    fun onTheGround_TheTriggersDoNothing() {
        step(grounded = true)
        repeat(30) { step(LEFT, RIGHT, grounded = true) }

        assertEquals("RIDE", rider.state)
        assertNull(rider.grab)
    }

    @ParameterizedTest
    @CsvSource(
        "true, false, 0, true, MELON", "true, false, 0, false, INDY", "false, true, 0, true, INDY",
        "false, true, 0, false, MELON", "true, false, 1, true, NOSEGRAB", "true, false, -1, true, MELON",
        "false, true, -1, true, TAILGRAB", "false, true, 1, true, INDY", "true, false, -1, false, TAILGRAB",
        "true, true, 0, true, DOUBLE", "true, true, 1, false, ROCKET", "false, false, 1, true,",
    )
    fun theHandAndTheStick_PickTheGrab(
        left: Boolean, right: Boolean, aim: Float, leftInFront: Boolean, grab: GrabType?,
    ) = assertEquals(grab, GrabType.of(left, right, aim, leftInFront, config.grab))

    private companion object {
        const val DT = 1f / 60f
        const val LEFT = SkateActions.GRAB_LEFT
        const val RIGHT = SkateActions.GRAB_RIGHT
    }
}
