package com.pafoid.skate.game.player

import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.prefabs.Skater
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-39 (ANI-28 slice f): the skater's look reaches its landing point while airborne. */
class SkateLandingLookTest {

    private val gravity = Vector3f(0f, -10f, 0f)

    @Test
    fun `a jump from flat ground lands where the arc comes back down to the take-off height`() {
        // vy 5 under g 10: 1 s up and down; 2 m/s along X and 1 m/s along Z.
        val point = LandingPoint.predict(Vector3f(1f, 0f, 0f), Vector3f(2f, 5f, 1f), gravity, 0f)!!

        assertEquals(3f, point.x, 1e-4f)
        assertEquals(0f, point.y, 1e-4f)
        assertEquals(1f, point.z, 1e-4f)
    }

    @Test
    fun `a body already on the way down lands at the descending crossing, and one below the ground lands where it is`() {
        // 1.25 m up falling at 0: t = 0.5 s.
        val falling = LandingPoint.predict(Vector3f(0f, 1.25f, 0f), Vector3f(4f, 0f, 0f), gravity, 0f)!!
        assertEquals(2f, falling.x, 1e-4f)

        val below = LandingPoint.predict(Vector3f(5f, -1f, 2f), Vector3f(3f, -2f, 3f), gravity, 0f)!!
        assertEquals(Vector3f(5f, 0f, 2f), below)
    }

    @Test
    fun `no landing without gravity pulling down`() {
        assertNull(LandingPoint.predict(Vector3f(), Vector3f(1f, 1f, 0f), Vector3f(0f, 0f, 0f), 0f))
        assertNull(LandingPoint.predict(Vector3f(), Vector3f(1f, 1f, 0f), Vector3f(0f, 5f, 0f), 0f))
    }

    @Test
    fun `the landing goal follows the landing point frame by frame while airborne and clears on the ground`() {
        val setup = IkSetup()
        val look = LandingLook()
        val position = Vector3f(0f, 0.5f, 0f)
        val velocity = Vector3f(0f, 0f, 4f)

        // Rolling on a deck 0.5 m up: the take-off height follows the feet, no goal.
        look.update(setup, airborne = false, position, velocity, gravity)
        assertNull(setup.goals[LANDING_GOAL])
        assertEquals(0.5f, look.takeOffHeight)

        // Popped: vy 5 from 0.5 m, 4 m/s forward -> 1 s of air, lands 4 m ahead at 0.5 m.
        velocity.y = 5f
        look.update(setup, airborne = true, position, velocity, gravity)
        val goal = setup.goals.getValue(LANDING_GOAL)
        assertEquals(4f, goal.position.z, 1e-4f)
        assertEquals(0.5f, goal.position.y, 1e-4f)

        // Half a second later at the apex, 2 m on: still lands at z 4, the goal moved with the new prediction.
        position.set(0f, 1.75f, 2f)
        velocity.set(1f, 0f, 4f)
        look.update(setup, airborne = true, position, velocity, gravity)
        assertEquals(4f, setup.goals.getValue(LANDING_GOAL).position.z, 1e-4f)
        assertEquals(0.5f, setup.goals.getValue(LANDING_GOAL).position.x, 1e-4f)
        assertEquals(0.5f, look.takeOffHeight, "the take-off height holds in the air")

        // Landed.
        position.set(0.5f, 0.5f, 4f)
        look.update(setup, airborne = false, position, velocity, gravity)
        assertNull(setup.goals[LANDING_GOAL])
    }

    @Test
    fun `airborne means riding the board in the AIR state`() {
        val go = GameObject("Skater").withSkateComponents()
        assertFalse(isAirborne(go))

        go.skater.skate.state = SkateState.AIR
        assertFalse(isAirborne(go), "on foot is not riding")

        go.skater.rider.mounted = true
        assertTrue(isAirborne(go))

        go.skater.skate.state = SkateState.RIDE
        assertFalse(isAirborne(go))
    }

    @Test
    fun `the skater prefab has the Skater IK preset with its foot chains off and the look on the landing goal`() {
        val skater = Skater("Skater", `3dModel`("james.glb"))

        val setup = skater.getComponent<IkSetup>()!!
        val expected = IkPreset.SKATER.chains
        assertEquals(expected.map { it.name }, setup.chains.map { it.name })
        val feet = setup.chains.filter { it.kind == IkChainKind.LIMB && it.target.isNotEmpty() }
        assertEquals(2, feet.size)
        assertTrue(feet.none { it.enabled }, "the deck lock drives the feet")
        assertTrue(skater.getComponent<FootIkComponent>()!!.deckLock)
        val lookChain = setup.chains.single { it.kind == IkChainKind.LOOK }
        assertTrue(lookChain.enabled)
        assertEquals(LANDING_GOAL, lookChain.goal)
        // Everything but the feet is the preset as shipped.
        assertEquals(expected.filterNot { it in feet.map { f -> f.copy(enabled = true) } }, setup.chains.filter { it.enabled })
    }
}
