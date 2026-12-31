package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.skate.input.FakeActions
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkateCharacterTest {
    private val cfg = SkateControllerConfig()
    private val dt = 0.016f

    private fun mounted() = SkateCharacter.standalone(cfg).also { it.mounted = true }

    private fun input(
        speed: Float = 0f,
        grounded: Boolean = true,
        push: Boolean = false,
        jump: Boolean = false,
        manual: Boolean = false,
        stick: Vector2f = Vector2f(),
        velocityYaw: Float = Float.NaN,
        vertical: Float = 0f,
        rail: Boolean = false,
    ) = CharacterInput(
        move = stick, actions = FakeActions.skate(push = push, manual = manual, ollie = jump),
        grounded = grounded, horizontalSpeed = speed, velocityYaw = velocityYaw,
        verticalSpeed = vertical, groundTag = if (rail) PrefabsGenerator.GRINDABLE_TAG else null,
    )

    private fun SkateCharacter.step(i: CharacterInput, time: Float = dt) = update(i, time).state

    @Test
    fun Skate_BundledConfigMatchesDefaults() {
        val loaded = CharacterConfigs.load<SkateControllerConfig>(Skater.CONFIG_PATH) { error("bundled config missing or invalid") }
        assertEquals(SkateControllerConfig(), loaded)
    }

    @Test
    fun Skate_ComponentsAreFilledFromTheConfigAndRegisteredForScenes() {
        val skater = SkateCharacter.standalone(cfg)
        assertEquals(cfg, skater.config, "the components hold every riding value of the preset")
        assertTrue(ComponentRegistry.isRegistered(SkateStateComponent::class))
        assertTrue(ComponentRegistry.isRegistered(SkateComboComponent::class))
        assertTrue(ComponentRegistry.isRegistered(SkateTrickInputComponent::class))
    }

    @Test
    fun Skate_EditingTheComponentLeavesThePresetAlone() {
        val preset = SkateControllerConfig()
        val skater = SkateCharacter.standalone(preset)
        skater.skate.push.maxSpeed = 1f
        assertEquals(SkateControllerConfig().push, preset.push)
    }

    @Test
    fun Skate_NotMountedWalksWithGamepad() {
        val b = SkateCharacter.standalone(cfg)
        val m = b.update(input(stick = Vector2f(0f, 0.4f)), dt)
        assertEquals("WALK", m.state)
        assertNotNull(m.horizontalVelocity)
    }

    @Test
    fun Skate_IdleToPushToRideAndBackToIdle() {
        val b = mounted()
        assertEquals("PUSH", b.step(input(push = true)))
        assertEquals("RIDE", b.step(input(speed = cfg.push.maxSpeed, push = true)))
        assertEquals("RIDE", b.step(input(speed = 3f)))
        assertEquals("PUSH", b.step(input(speed = 3f, push = true)))
        assertEquals("RIDE", b.step(input(speed = 3f)))
        assertEquals("IDLE", b.step(input(speed = 0.1f)))
    }

    @Test
    fun Skate_PushAcceleratesTowardMaxSpeed() {
        val b = mounted()
        val m = b.update(input(speed = 1f, push = true), 0.5f)
        assertEquals("PUSH", m.state)
        assertEquals(1f + cfg.push.acceleration * 0.5f, m.horizontalVelocity.orFail().length(), 1e-3f)
    }

    @Test
    fun Skate_OllieLeavesGroundWithImpulseThenLandsInRide() {
        val b = mounted()
        val m = b.update(input(speed = 3f, jump = true), dt)
        assertEquals("AIR", m.state)
        assertEquals(cfg.air.ollieImpulse * b.trickInput.scheme.tricks.ollieMinPop, m.impulse.orFail().y, 1e-3f)
        assertEquals("AIR", b.step(input(speed = 3f, grounded = true), 0.01f))
        assertEquals("RIDE", b.step(input(speed = 3f, grounded = true), 0.2f))
    }

    @Test
    fun Skate_FallingOffLedgeBecomesAirAfterCoyoteTime() {
        val b = mounted()
        b.step(input(speed = 3f))
        assertEquals("RIDE", b.step(input(speed = 3f, grounded = false), 0.05f))
        assertEquals("AIR", b.step(input(speed = 3f, grounded = false), 0.1f))
    }

    @Test
    fun Skate_LandingSidewaysBails() {
        val b = mounted()
        b.step(input(speed = 3f, jump = true))
        val sideways = input(speed = 3f, velocityYaw = Math.toRadians(90.0).toFloat())
        assertEquals("BAIL", b.step(sideways, 0.2f))
        assertEquals("BAIL", b.step(input(), 0.5f))
        assertEquals("IDLE", b.step(input(), cfg.bail.recoverySec))
    }

    @Test
    fun Skate_GrindNeedsAGrindableSurfaceAndSpeedAndEndsOnJump() {
        val b = mounted()
        b.step(input(speed = 3f))
        assertEquals("RIDE", b.step(input(speed = 3f)))
        assertEquals("RIDE", b.step(input(speed = 1f, rail = true)))
        assertEquals("GRIND", b.step(input(speed = 3f, rail = true)))
        assertEquals("AIR", b.step(input(speed = 3f, rail = true, jump = true)))
    }

    @Test
    fun Skate_GrindBailsWhenTooSlow() {
        val b = mounted()
        b.step(input(speed = 3f))
        b.step(input(speed = 3f, rail = true))
        assertEquals("BAIL", b.step(input(speed = 0.2f, rail = true)))
    }

    @Test
    fun Skate_ManualRequiresSpeedAndBailsWhenUnbalanced() {
        val b = mounted()
        b.step(input(speed = 3f))
        assertEquals("RIDE", b.step(input(speed = 1f, manual = true)))
        assertEquals("MANUAL", b.step(input(speed = 3f, manual = true)))
        var state = "MANUAL"
        var t = 0f
        while (state == "MANUAL" && t < 10f) {
            state = b.step(input(speed = 3f, manual = true))
            t += dt
        }
        assertEquals("BAIL", state)
    }

    @Test
    fun Skate_ManualStickCorrectionKeepsBalance() {
        val b = mounted()
        b.step(input(speed = 3f))
        b.step(input(speed = 3f, manual = true))
        repeat(300) {
            val correction = if (b.manualAngle > 0f) 1f else -1f
            b.step(input(speed = 3f, manual = true, stick = Vector2f(0f, correction)))
        }
        assertEquals("MANUAL", b.state)
    }

    @Test
    fun Skate_ReleasingManualReturnsToRide() {
        val b = mounted()
        b.step(input(speed = 3f))
        b.step(input(speed = 3f, manual = true))
        assertEquals("RIDE", b.step(input(speed = 3f)))
    }

    @Test
    fun Skate_SteeringTurnsHeadingAndBrakingSlowsDown() {
        val b = mounted()
        b.step(input(speed = 3f))
        val turn = b.update(input(speed = 3f, stick = Vector2f(1f, 0f)), 0.1f)
        assertTrue(turn.targetYaw < 0f)
        val brake = b.update(input(speed = 3f, stick = Vector2f(0f, -1f)), 0.1f)
        assertTrue(brake.horizontalVelocity.orFail().length() < 3f - cfg.ride.rollingDrag * 0.1f)
    }

    @Test
    fun Skate_UntaggedOrOtherSurfacesAreNotGrindable() {
        val b = mounted()
        b.step(input(speed = 3f))
        assertEquals("RIDE", b.step(input(speed = 3f).copy(groundTag = "SpawnPoint")))
    }

    @Test
    fun Skate_OllieOutOfAGrindDoesNotRelockWhileRising() {
        val b = mounted()
        b.step(input(speed = 3f))
        b.step(input(speed = 3f, rail = true))
        assertEquals("AIR", b.step(input(speed = 3f, rail = true, jump = true)))
        assertEquals("AIR", b.step(input(speed = 3f, grounded = false, rail = true, vertical = 3f)))
        assertEquals("GRIND", b.step(input(speed = 3f, grounded = false, rail = true, vertical = -1f)))
    }

    @Test
    fun Skate_HardLandingBailsAndSoftLandingRides() {
        fun land(fall: Float): String {
            val b = mounted()
            b.step(input(speed = 3f))
            b.step(input(speed = 3f, jump = true))
            b.step(input(speed = 3f, grounded = false, vertical = -fall), cfg.air.minAirTime)
            return b.step(input(speed = 3f, grounded = true, vertical = 0f))
        }
        assertEquals("RIDE", land(cfg.air.bailImpactSpeed - 1f))
        assertEquals("BAIL", land(cfg.air.bailImpactSpeed + 1f))
    }

    @Test
    fun Skate_WritesRidingValuesToTheAnimationController() {
        val b = mounted()
        val params = com.pafoid.skate.engine.animation.graph.AnimParameters()
        b.step(input(speed = 3f))
        b.step(input(speed = 3f, jump = true))
        b.step(input(speed = 3f, grounded = false, vertical = -5f), cfg.air.minAirTime)
        b.step(input(speed = 4f, grounded = true, stick = Vector2f(0.5f, 0f)))
        b.writeAnimationParameters(params)

        assertEquals(4f, params.getFloat("speed"))
        assertEquals(5f, params.getFloat("landImpact"), 1e-5f)
        assertEquals(0.5f, params.getFloat("turn"))
        assertEquals(0f, params.getFloat("airTime"))
        val animation = SkateCharacter.components(cfg).filterIsInstance<com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent>().single()
        assertEquals(cfg.blendTimes, animation.blendTimes)
    }

    @Test
    fun Skate_BrakingDropsOffAGrind_ToTheSteeredSide_ElseInFrontOfTheRider_AndDoesNotLockBack() {
        fun drop(steer: Float, stance: PreferredStance): Vector3f {
            val b = mounted()
            b.skate.preferredStance = stance
            b.step(input(speed = 3f))
            assertEquals("GRIND", b.step(input(speed = 3f, rail = true)))
            val brake = FakeActions(down = setOf(SkateActions.BRAKE), values = mapOf(SkateActions.STEER to steer))
            val onRail = input(speed = 3f, rail = true, velocityYaw = 0f).copy(actions = brake)
            val motion = b.update(onRail, dt)
            assertEquals("AIR", motion.state)
            assertEquals("AIR", b.step(onRail.copy(grounded = false, verticalSpeed = -1f)), "no lock while braking")
            return motion.impulse ?: error("no push off the rail")
        }
        val right = -cfg.grind.dropOffImpulse
        assertEquals(right, drop(1f, PreferredStance.REGULAR).x, 0.1f)
        assertEquals(-right, drop(-1f, PreferredStance.REGULAR).x, 0.1f)
        assertEquals(right, drop(0f, PreferredStance.REGULAR).x, 0.1f)
        assertEquals(-right, drop(0f, PreferredStance.GOOFY).x, 0.1f)
        assertTrue(drop(0f, PreferredStance.GOOFY).y > 0f)
    }

    @Test
    fun Skate_OllieClearsTheDefaultLedgeAtRideHeight() {
        val model = com.pafoid.skate.engine.assets.data.models.`3dModel`(
            skeleton = com.pafoid.skate.engine.assets.data.models.animations.Skeleton(
                com.pafoid.skate.engine.assets.data.models.animations.Bone(0, "root"), 1,
            ),
        )
        val mass = Skater("Skater", model).requireComponent<com.pafoid.skate.engine.ecs.components.RigidBody3D>().mass
        val takeoff = cfg.air.ollieImpulse / mass
        val height = takeoff * takeoff / (2f * 9.81f)
        val ledgeTop = 0.5f

        assertTrue(height > ledgeTop + cfg.mount.rideHeight + 0.1f, "ollie reaches only $height m")
        assertTrue(takeoff < cfg.air.bailImpactSpeed, "landing an ollie on flat ground would bail")
    }
}
