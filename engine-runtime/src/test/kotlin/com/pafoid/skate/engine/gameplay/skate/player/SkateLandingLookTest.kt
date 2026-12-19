package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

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

        // vy 5 from 0.5 m, 4 m/s forward: 1 s of air, lands 4 m ahead at 0.5 m.
        velocity.y = 5f
        look.update(setup, airborne = true, position, velocity, gravity)
        val goal = setup.goals.getValue(LANDING_GOAL)
        assertEquals(4f, goal.position.z, 1e-4f)
        assertEquals(0.5f, goal.position.y, 1e-4f)

        // At the apex 2 m on: still lands at z 4, the goal moved with the new prediction.
        position.set(0f, 1.75f, 2f)
        velocity.set(1f, 0f, 4f)
        look.update(setup, airborne = true, position, velocity, gravity)
        assertEquals(4f, setup.goals.getValue(LANDING_GOAL).position.z, 1e-4f)
        assertEquals(0.5f, setup.goals.getValue(LANDING_GOAL).position.x, 1e-4f)
        assertEquals(0.5f, look.takeOffHeight, "the take-off height holds in the air")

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
        assertEquals(expected.filterNot { it in feet.map { f -> f.copy(enabled = true) } }, setup.chains.filter { it.enabled })
    }

    /** As through a swim climb-out, where the skater's body is kinematic. */
    @Test
    fun LandingLookSystem_KinematicBulletBody_ReadsNoVelocityFromTheBackend() {
        val physics = PhysicsBackends.create(PhysicsBackend.BULLET)
        val systems = SystemManager()
        try {
            val handle = physics.createRigidBody(ColliderShape.Box(Vector3f(0.3f, 0.9f, 0.3f)), 70f)
            handle.isKinematic = true
            // The instrument: libbulletjme asserts on a kinematic body's velocity only under -ea.
            assertThrows<AssertionError>("assertions are off: this test would prove nothing") { handle.linearVelocity }

            val skater = GameObject("Skater").withSkateComponents()
                .addComponent(Transform(Vector3f(0f, 2f, 0f)))
                .addComponent(IkSetup())
                .addComponent(RigidBody3D(70f).apply { rawBody = handle })
            skater.skater.rider.mounted = true
            skater.skater.skate.state = SkateState.AIR
            val scene = Scene("ClimbOut").apply { addChild(skater) }
            systems.addSystem(SkateLandingLookSystem())
            systems.start()
            systems.loadScene(scene)
            scene.isRunning = true
            repeat(3) { systems.update(1f / 60f) }

            // Still for the look: it lands straight below, at the take-off height (its first airborne frame).
            val goal = skater.getComponent<IkSetup>()!!.goals.getValue(LANDING_GOAL).position
            assertEquals(0f, goal.x, 1e-4f)
            assertEquals(0f, goal.z, 1e-4f)
        } finally {
            systems.destroy()
            physics.destroy()
        }
    }

    @Test
    fun LandingLookSystem_SkaterNestedInAMovedGroup_LandsInWorldSpace() {
        val skater = GameObject("Skater").withSkateComponents()
            .addComponent(Transform(Vector3f(0f, 2f, 0f)))
            .addComponent(IkSetup())
            .addComponent(RigidBody3D(70f))
        skater.skater.rider.mounted = true
        skater.skater.skate.state = SkateState.AIR
        val group = GameObject("Group").addComponent(Transform(Vector3f(10f, 0f, 0f))).apply { addChild(skater) }
        val scene = Scene("Nested").apply { addChild(group) }
        val systems = SystemManager()
        systems.addSystem(SkateLandingLookSystem())
        systems.start()
        systems.loadScene(scene)
        scene.isRunning = true
        repeat(3) { systems.update(1f / 60f) }
        systems.destroy()

        assertEquals(10f, skater.getComponent<IkSetup>()!!.goals.getValue(LANDING_GOAL).position.x, 1e-3f)
    }
}
