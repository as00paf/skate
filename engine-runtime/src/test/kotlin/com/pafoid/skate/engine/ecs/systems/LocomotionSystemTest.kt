package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.events.Teleported
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.skate.player.skater
import com.pafoid.skate.engine.gameplay.skate.player.withSkateComponents
import com.pafoid.skate.engine.gameplay.weapons.AimDefinition
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

class LocomotionSystemTest {

    private class FakeHandle : FakeBodyHandle(mass = 1f) {
        val impulses = mutableListOf<Vector3f>()
        override fun applyImpulse(impulse: Vector3f, relPos: Vector3f) { impulses += Vector3f(impulse) }
    }

    private val dt = 1f / 60f
    private val scene = Scene("test").apply { isRunning = true }
    private val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
    private val chain = CharacterSystemsChain(cameras)

    private fun character(controller: PlayerController = PlayerController(), locomotion: LocomotionComponent? = LocomotionComponent()): Pair<GameObject, FakeHandle> {
        val handle = FakeHandle()
        val go = GameObject("Walker")
            .addComponent(Transform())
            .addComponent(RigidBody3D(80f).apply { rawBody = handle })
            .addComponent(InputStateComponent())
            .addComponent(GroundStateComponent().apply { ground = GroundInfo(found = true, distance = 0f, grounded = true, walkable = true) })
            .addComponent(controller)
        locomotion?.let { go.addComponent(it) }
        scene.addChild(go)
        return go to handle
    }

    @Test
    fun Walker_WithoutBehavior_WalksForwardThroughTheIntent() {
        val (go, body) = character()
        chain.init(scene)
        val input = go.requireComponent<InputStateComponent>()
        input.moveDirection.set(0f, 0.65f)
        repeat(60) { chain.update(dt) }

        val locomotion = go.requireComponent<LocomotionComponent>()
        assertEquals(LocomotionState.WALK, locomotion.state)
        assertEquals(locomotion.walkSpeed, locomotion.speed, 1e-3f)
        assertTrue(body.linearVelocity.z < -2f, "walks toward the camera's forward (-Z): ${body.linearVelocity}")
        assertFalse(go.requireComponent<MotionIntent>().pending, "the applier consumed the intent")
    }

    @Test
    fun Walker_WithItsWeaponUp_NeverRuns_AndWalksSlower() {
        val controller = PlayerController()
        val (go, body) = character(controller)
        chain.init(scene)
        val input = go.requireComponent<InputStateComponent>()
        input.moveDirection.set(0f, 1f)
        input.sprintPressed = true
        repeat(60) { chain.update(dt) }
        val locomotion = go.requireComponent<LocomotionComponent>()
        assertEquals(LocomotionState.RUN, locomotion.state)

        controller.sights.update(AimDefinition(seconds = 0f, moveScale = 0.5f), held = true, dt = dt)
        repeat(60) { chain.update(dt) }
        assertEquals(LocomotionState.WALK, locomotion.state)
        assertEquals(locomotion.walkSpeed * 0.5f, body.linearVelocity.length(), 0.02f)
    }

    @Test
    fun AiWalker_WorldAxesMove_WalksTheSameWayWhateverTheCamera() {
        fun walkWith(camera: CameraComponent): Vector3f {
            val scene = Scene("ai").apply { isRunning = true }
            val manager = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns camera }
            val chain = CharacterSystemsChain(manager)
            val handle = FakeHandle()
            val input = InputStateComponent(source = com.pafoid.skate.engine.ecs.components.InputSource.AI)
            scene.addChild(
                GameObject("Enemy")
                    .addComponent(Transform())
                    .addComponent(RigidBody3D(80f).apply { rawBody = handle })
                    .addComponent(input)
                    .addComponent(GroundStateComponent().apply { ground = GroundInfo(found = true, distance = 0f, grounded = true, walkable = true) })
                    .addComponent(PlayerController())
                    .addComponent(LocomotionComponent()),
            )
            chain.init(scene)
            repeat(60) { input.driveAi(0f, 0.65f); chain.update(dt) }
            return Vector3f(handle.linearVelocity)
        }

        val ahead = walkWith(CameraComponent())
        val turned = walkWith(CameraComponent().apply { camForward.set(1f, 0f, 0f); camRight.set(0f, 0f, 1f) })
        assertTrue(ahead.z > 2f, "walks toward world +Z: $ahead")
        assertEquals(ahead.x, turned.x, 1e-4f)
        assertEquals(ahead.z, turned.z, 1e-4f)
    }

    @Test
    fun Walker_AnimatesThroughItsAnimationComponent() {
        val (go, _) = character()
        val animator = com.pafoid.skate.engine.ecs.components.Animator(
            animations = listOf("idle", "walking").map { com.pafoid.skate.engine.assets.data.models.animations.Animation(it, emptyList(), 1f, "$it.fbx") }.toMutableList(),
        )
        go.addComponent(animator)
        chain.init(scene)
        go.requireComponent<InputStateComponent>().moveDirection.set(0f, 0.4f)
        repeat(60) { chain.update(dt) }

        val animation = go.requireComponent<com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent>()
        assertEquals("WALK", animation.state)
        assertEquals("walking", animator.currentAnimation?.name)
    }

    @Test
    fun Walker_AimPitch_IsForwardedToTheCombatLayer_AfterTheRequestClearsTheFloats() {
        val controller = PlayerController()
        val (go, _) = character(controller)
        chain.init(scene)
        chain.update(dt)
        val animation = go.requireComponent<com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent>()
        assertFalse(com.pafoid.skate.engine.animation.CombatAnimation.AIM_PITCH in animation.floats, "no aim: no pitch")
        controller.aimPitch = 30f
        chain.update(dt)
        assertEquals(30f, animation.floats[com.pafoid.skate.engine.animation.CombatAnimation.AIM_PITCH])
        controller.aimPitch = Float.NaN
        chain.update(dt)
        assertFalse(com.pafoid.skate.engine.animation.CombatAnimation.AIM_PITCH in animation.floats)
    }

    @Test
    fun Walker_JumpLeavesAtTheSpeedForItsHeight_UnderTheScenesGravity_WithNoImpulse() {
        scene.addComponent(ScenePhysicsComponent(gravity = Vector3f(0f, -20f, 0f)))
        val (go, body) = character(locomotion = LocomotionComponent(jumpHeight = 1.25f))
        chain.init(scene)
        val input = go.requireComponent<InputStateComponent>()
        input.jumpPressed = true
        input.jumpHeld = true
        chain.update(dt)
        input.jumpPressed = false
        repeat(3) { chain.update(dt) }
        assertEquals(sqrt(2f * 20f * 1.25f), body.linearVelocity.y, 1e-3f)
        assertTrue(body.impulses.isEmpty())
    }

    @Test
    fun TuningEdits_ApplyOnTheNextFrame() {
        val (go, body) = character()
        chain.init(scene)
        val locomotion = go.requireComponent<LocomotionComponent>()
        locomotion.walkSpeed = 1f
        locomotion.acceleration = 1000f
        go.requireComponent<InputStateComponent>().moveDirection.set(0f, 0.65f)
        repeat(3) { chain.update(dt) }
        assertEquals(1f, -body.linearVelocity.z, 1e-3f)
    }

    @Test
    fun NoLocomotionComponent_NoBehavior_DoesNotMove() {
        val (go, body) = character(locomotion = null)
        chain.init(scene)
        go.requireComponent<InputStateComponent>().moveDirection.set(0f, 1f)
        repeat(10) { chain.update(dt) }
        assertEquals(0f, body.linearVelocity.length())
    }

    @Test
    fun Skater_WalksWithItsOwnLocomotionComponent_AndLocomotionSystemLeavesItToTheSkateSystem() {
        val (go, body) = character(PlayerController(), LocomotionComponent(walkSpeed = 1.5f, acceleration = 1000f))
        go.withSkateComponents()
        chain.init(scene)
        go.requireComponent<InputStateComponent>().moveDirection.set(0f, 0.65f)
        repeat(5) { chain.update(dt) }

        val locomotion = go.requireComponent<LocomotionComponent>()
        assertSame(locomotion, go.skater.locomotion, "the skater walks with the entity's component")
        assertEquals(LocomotionState.WALK, locomotion.state)
        assertEquals(1.5f, -body.linearVelocity.z, 1e-3f, "tuned on the component, not the config file")
    }

    @Test
    fun Skater_MountedIsDrivenByTheSkateSystems_NotByLocomotion() {
        val (go, body) = character(PlayerController(), LocomotionComponent(acceleration = 1000f))
        go.withSkateComponents()
        go.skater.mounted = true
        chain.init(scene)
        go.requireComponent<InputStateComponent>().moveDirection.set(0f, 1f)
        repeat(40) { chain.update(dt) }

        assertEquals(com.pafoid.skate.engine.gameplay.skate.player.SkateState.PUSH, go.skater.skate.state, "the riding state is on the component")
        assertTrue(body.linearVelocity.z > 0f, "rolls along the board's heading (+Z): ${body.linearVelocity}")
        assertEquals(
            LocomotionState.IDLE, go.requireComponent<LocomotionComponent>().state, "locomotion did not step it",
        )
    }

    @Test
    fun PendingIntent_WrittenByAnotherSystem_IsLeftAlone() {
        val (go, _) = character()
        chain.init(scene)
        go.requireComponent<InputStateComponent>().moveDirection.set(0f, 1f)
        val intent = CharacterInputs.intentOf(go)
        intent.set(com.pafoid.skate.engine.gameplay.CharacterMotion("DRIVE", org.joml.Vector3f(5f, 0f, 0f)))

        chain.locomotion.update(dt)

        assertEquals("DRIVE", intent.state)
        assertEquals(5f, intent.velocity.x)
    }

    @Test
    fun Registration_LocomotionAndIntentAreComponentTypes() {
        assertTrue(ComponentRegistry.entry(LocomotionComponent::class)?.create?.invoke() is LocomotionComponent)
        assertTrue(ComponentRegistry.entry(MotionIntent::class)?.create?.invoke() is MotionIntent)
        assertTrue(ComponentRegistry.isRegistered(LocomotionComponent::class))
        assertTrue(ComponentRegistry.isRegistered(MotionIntent::class))
    }

    @Test
    fun StoppedScene_DoesNothing() {
        val (go, body) = character()
        val manager = SystemManager().apply { chain.systems.forEach(::addSystem); start(); loadScene(scene) }
        scene.isRunning = false
        go.requireComponent<InputStateComponent>().moveDirection.set(0f, 1f)
        manager.update(dt)
        assertEquals(0f, body.linearVelocity.length())
    }

    @Test
    fun PlacedJustAboveTheGround_DoesNotFallOntoIt_ButFallsFromHigherUp_AndOnceItHasStood() {
        val (go, _) = character()
        chain.init(scene)
        val ground = go.requireComponent<GroundStateComponent>()
        val locomotion = go.requireComponent<LocomotionComponent>()
        ground.ground = GroundInfo(found = true, distance = 0.15f)
        repeat(20) { chain.update(dt) }
        assertEquals(LocomotionState.IDLE, locomotion.state, "dropping the last centimetres")

        ground.settled = true
        repeat(20) { chain.update(dt) }
        assertEquals(LocomotionState.AIR, locomotion.state, "it had stood before")

        ground.reset()
        locomotion.reset()
        ground.ground = GroundInfo(found = false)
        repeat(20) { chain.update(dt) }
        assertEquals(LocomotionState.AIR, locomotion.state, "no ground near")
    }

    @Test
    fun Teleported_StandsStillAtOnce() {
        val events = EventSystem()
        val (go, _) = character()
        val system = LocomotionSystem(cameras, null, events).also { it.init(scene) }
        val locomotion = go.requireComponent<LocomotionComponent>()
        val stick = go.requireComponent<InputStateComponent>().moveDirection.set(0f, 1f)
        repeat(30) {
            system.update(dt)
            go.getComponent<MotionIntent>()?.pending = false
        }
        assertTrue(locomotion.speed > 1f)
        stick.zero()
        events.publish(Teleported(go))
        system.update(dt)
        assertEquals(0f, locomotion.speed)
        assertEquals(LocomotionState.IDLE, locomotion.state)
    }

    @Test
    fun Running_AndLanding_MakeNoisesAisHear() {
        val events = EventSystem()
        val noises = ArrayList<NoiseEvent>()
        events.subscribe<NoiseEvent> { noises += it }
        val (go, _) = character()
        val system = LocomotionSystem(cameras, null, events).also { it.init(scene) }
        val locomotion = go.requireComponent<LocomotionComponent>()
        val ground = go.requireComponent<GroundStateComponent>()
        fun frame() {
            system.update(dt)
            go.getComponent<MotionIntent>()?.pending = false
        }
        go.requireComponent<InputStateComponent>().moveDirection.set(0f, 1f)
        repeat(30) { frame() }
        assertEquals(LocomotionState.RUN, locomotion.state)
        noises.clear()
        repeat(60) { frame() }
        assertTrue(noises.size in 2..3, "one stride heard every 0.4 s: ${noises.size}")
        assertTrue(noises.all { it.loudness == 6f && it.source === go })

        noises.clear()
        ground.ground = GroundInfo(found = false, distance = 5f, grounded = false, walkable = false)
        repeat(40) { frame() }
        assertEquals(LocomotionState.AIR, locomotion.state)
        noises.clear()
        repeat(30) { frame() }
        assertTrue(noises.isEmpty(), "silent in the air")
        go.requireComponent<InputStateComponent>().moveDirection.set(0f, 0f)
        ground.ground = GroundInfo(found = true, distance = 0f, grounded = true, walkable = true)
        repeat(3) { frame() }
        assertEquals(listOf(8f), noises.map { it.loudness }, "one landing")

        noises.clear()
        locomotion.landNoise = 0f
        locomotion.runNoise = 0f
        go.requireComponent<InputStateComponent>().moveDirection.set(0f, 1f)
        repeat(60) { frame() }
        assertTrue(noises.isEmpty(), "silenced")
    }

    @Test
    fun Skater_OnFoot_JumpsAsFastAsAnyWalker() {
        fun framesToLaunch(skates: Boolean): Int {
            val (go, body) = character()
            if (skates) go.withSkateComponents()
            CharacterSystemsChain(cameras).init(scene).let { systems ->
                go.requireComponent<InputStateComponent>().jumpPressed = true
                return (1..10).first { systems.update(dt); body.linearVelocity.y > 1f }
            }
        }
        assertEquals(framesToLaunch(skates = false), framesToLaunch(skates = true))
    }
}
