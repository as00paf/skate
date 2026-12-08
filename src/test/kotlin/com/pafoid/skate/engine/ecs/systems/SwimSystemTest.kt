package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.WaterRespawns
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.game.player.SkateGameplay
import com.pafoid.skate.game.player.SkateStateSystem
import com.pafoid.skate.game.player.withSkateComponents
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-67 (GPL-29 g1): `SwimSystem` swims players whose water response is SWIM, with gravity off while they swim. */
class SwimSystemTest {

    private class Handle : IRigidBodyHandle {
        val location = Vector3f()
        private val rotation = Quaternionf()
        override val mass = 70f
        override val linearDamping = 0f
        override val angularDamping = 0f
        override var friction = 0f
        override var restitution = 0f
        override var collisionLayer = 1
        override var collisionMask = -1
        override var isTrigger = false
        override var isKinematic = false
        override var linearVelocity = Vector3f()
        override var angularVelocity = Vector3f()
        override var gravityScale = 1f
        override fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float) {}
        override fun setDamping(linear: Float, angular: Float) {}
        override fun setAngularFactor(factor: Vector3f) {}
        override fun applyCentralForce(force: Vector3f) {}
        override fun applyImpulse(impulse: Vector3f, relPos: Vector3f) {}
        override fun applyTorqueImpulse(torque: Vector3f) {}
        override fun applyForce(force: Vector3f, relPos: Vector3f) {}
        override fun getLocation(out: Vector3f): Vector3f = out.set(location)
        override fun setLocation(location: Vector3f) { this.location.set(location) }
        override fun getRotation(out: Quaternionf): Quaternionf = out.set(rotation)
        override fun setRotation(rotation: Quaternionf) { this.rotation.set(rotation) }
    }

    private val dt = 1f / 60f
    private val scene = Scene("swim").apply { isRunning = true }
    private val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }

    // A 4 m deep pool, surface at y = 0, its current flowing +X at 0.5 m/s.
    private val pool = GameObject("Pool").addComponent(Transform())
        .addComponent(WaterComponent(sizeX = 40f, sizeZ = 40f, depth = 4f, waves = mutableListOf()).apply { flowVelocity.set(0.5f, 0f) })
    private val queries = WaterQueries().also { it.refresh(listOf(pool), null) }
    private val swim = SwimSystem(cameras, null, { queries }, { 0f })
    private val systems = listOf(swim, LocomotionSystem(cameras, null), CharacterMotionSystem())

    private fun swimmer(response: WaterResponse = WaterResponse.SWIM, feetY: Float = -1.5f, gravity: Float = 1.3f): Pair<GameObject, Handle> {
        val handle = Handle().apply { location.set(0f, feetY, 0f) }
        val go = GameObject("Swimmer")
            .addComponent(Transform())
            .addComponent(RigidBody3D(70f).apply { rawBody = handle; gravityScale = gravity })
            .addComponent(InputStateComponent())
            .addComponent(GroundStateComponent().apply { ground = GroundInfo(found = true, distance = 0f, grounded = true, walkable = true) })
            .addComponent(PlayerController(waterResponse = response))
            .addComponent(LocomotionComponent())
            .addComponent(FootIkComponent())
            .addComponent(SwimComponent())
        scene.addChild(go)
        systems.forEach { it.init(scene) }
        return go to handle
    }

    private fun frames(n: Int) = repeat(n) { systems.forEach { it.update(dt) } }

    @Test
    fun ChestDeep_Treads_WithGravityOff_FootIkSuspended_AndTheTreadClip() {
        val (go, handle) = swimmer()
        frames(1)
        val c = go.getComponent<SwimComponent>()!!
        assertEquals(SwimState.TREAD, c.state)
        assertEquals(0f, handle.gravityScale, "no gravity while swimming")
        assertEquals(1.3f, c.savedGravityScale, "the body's own scale is kept")
        assertTrue(go.getComponent<FootIkComponent>()!!.suspended)
        val animation = go.getComponent<CharacterAnimationComponent>()!!
        assertEquals("TREAD", animation.requestedState)
        assertEquals("swim_tread", animation.clip)
        assertTrue(SwimSystem.SWIM_SPEED in animation.floats && SwimSystem.SWIM_PITCH in animation.floats)
        assertFalse(go.getComponent<MotionIntent>()!!.pending, "the motion system applied the swim")
    }

    @Test
    fun Underwater_TheStickSwimsAlongTheCamera_AndTheFlowCarries() {
        val (go, handle) = swimmer(feetY = -3f)
        val camera = CameraComponent().apply { camForward.set(0f, -0.6f, -0.8f) }
        every { cameras.camera } returns camera
        go.getComponent<InputStateComponent>()!!.moveDirection.set(0f, 1f)
        frames(120)
        val c = go.getComponent<SwimComponent>()!!
        assertEquals(SwimState.UNDER_SWIM, c.state)
        val v = handle.linearVelocity
        assertEquals(-0.6f * c.underSpeed, v.y, 1e-3f, "down along the view: the vertical velocity reaches the body")
        assertEquals(-0.8f * c.underSpeed, v.z, 1e-3f)
        assertEquals(0.5f, v.x, 1e-3f, "carried by the current")
        assertTrue(go.getComponent<CharacterAnimationComponent>()!!.floats[SwimSystem.SWIM_PITCH]!! < -20f)
    }

    @Test
    fun LeavingTheWater_RestoresGravity_AndFootIk() {
        val (go, handle) = swimmer()
        frames(2)
        handle.location.y = 0f // stepped out onto the shore: feet at the surface
        frames(1)
        val c = go.getComponent<SwimComponent>()!!
        assertEquals(SwimState.NONE, c.state)
        assertEquals(1.3f, handle.gravityScale)
        assertTrue(c.savedGravityScale.isNaN())
        assertFalse(go.getComponent<FootIkComponent>()!!.suspended)
    }

    @Test
    fun BailAndNonePolicies_DoNotSwim() {
        for (response in listOf(WaterResponse.NONE, WaterResponse.BAIL)) {
            val (go, handle) = swimmer(response)
            frames(2)
            assertEquals(SwimState.NONE, go.getComponent<SwimComponent>()!!.state, "$response")
            assertEquals(1.3f, handle.gravityScale)
            scene.removeChild(go)
        }
    }

    @Test
    fun SwimPolicy_DoesNotBail_BailDoes_NoneIgnores() {
        var bails = 0
        val bail = { bails++; 0f }
        assertFalse(WaterRespawns.enter(PlayerController(waterResponse = WaterResponse.SWIM), bail))
        assertFalse(WaterRespawns.enter(PlayerController(waterResponse = WaterResponse.NONE), bail))
        assertEquals(0, bails)
        assertTrue(WaterRespawns.enter(PlayerController(waterResponse = WaterResponse.BAIL), bail))
        assertEquals(1, bails)
    }

    @Test
    fun ASwimmingSkater_IsMovedByTheSwim_NotByTheSkateState() {
        SkateGameplay.register()
        val skate = SkateStateSystem(cameras)
        val (go, handle) = swimmer()
        go.withSkateComponents()
        val all = listOf(swim, skate, LocomotionSystem(cameras, null), CharacterMotionSystem())
        all.forEach { it.init(scene) }
        repeat(3) { all.forEach { it.update(dt) } }
        assertEquals("TREAD", go.getComponent<CharacterAnimationComponent>()!!.requestedState)
        assertEquals("TREAD", go.getComponent<MotionIntent>()!!.state)
        assertEquals(0f, handle.gravityScale)
    }

    @Test
    fun OutOfBreath_BailsAndRespawnsOnce_WithBreathEvents_AndBreathRefills() {
        val events = com.pafoid.skate.engine.core.EventSystem()
        val breaths = mutableListOf<com.pafoid.skate.engine.events.BreathChanged>()
        events.subscribe<com.pafoid.skate.engine.events.BreathChanged> { breaths += it }
        val respawns = RespawnSystem()
        var bails = 0
        respawns.addParticipant(object : com.pafoid.skate.engine.gameplay.RespawnParticipant {
            override fun bail(character: GameObject): Float { bails++; return 0f }
            override fun respawned(character: GameObject) {}
        })
        val breathing = SwimSystem(cameras, null, { queries }, { 0f }, events, outOfBreath = { respawns.forceBail(it) })
        val spawn = GameObject("Spawn").addComponent(Transform(Vector3f(0f, 5f, 0f)).also { it.worldMatrix.translation(0f, 5f, 0f) })
        spawn.tag = com.pafoid.skate.engine.assets.prefab.PrefabsGenerator.SPAWN_POINT_TAG
        scene.addChild(spawn)
        val (go, handle) = swimmer(feetY = -3f) // head under
        go.getComponent<PlayerController>()!!.respawnDelay = 0.5f
        val c = go.getComponent<SwimComponent>()!!.apply { breathSeconds = 1f; breathWarning = 0.3f }
        val chain = listOf(respawns, breathing, LocomotionSystem(cameras, null), CharacterMotionSystem())
        chain.forEach { it.init(scene) }

        repeat(30) { chain.forEach { it.update(dt) } }
        assertEquals(0.5f, c.breathFraction, 0.02f, "drains with the head under")
        assertEquals(0, bails)
        repeat(40) { chain.forEach { it.update(dt) } }
        assertEquals(1, bails, "out of breath: one bail, though the breath stays empty")
        assertEquals(0f, breaths.last { it.fraction < 1f }.fraction, "the empty event")

        val steps = breaths.map { it.fraction }.takeWhile { it > 0f }
        assertTrue(steps.size >= 55, "an event every frame, each at least 1 %: ${steps.size}")
        assertTrue(steps.zipWithNext().all { (a, b) -> a - b in 0.0099f..0.03f }, "1 % steps")
        assertFalse(breaths.first { it.fraction < 0.3f }.fraction < 0.25f, "the warning comes right below 30 %")
        assertTrue(breaths.first { it.fraction < 0.3f }.warning)
        assertFalse(breaths.first().warning)

        repeat(40) { chain.forEach { it.update(dt) } }
        assertEquals(5f, handle.location.y, 1e-4f, "respawned at the spawn point")
        assertEquals(1, bails, "once")
        assertEquals(1f, c.breathFraction, "breath refilled on respawn")
        assertEquals(1f, breaths.last().fraction, "the HUD hears it is full again")
    }

    @Test
    fun SwimComponent_IsRegisteredAndSerializable() {
        assertTrue(ComponentType.SWIM.instantiate() is SwimComponent)
        assertEquals(ComponentType.SWIM, SwimComponent().type)
        assertEquals("swim_under_idle", SwimComponent().animationOf(SwimState.UNDER_IDLE))
        assertNull(SwimComponent().animationOf(SwimState.NONE))
    }

    // --- GPL-69: into and out of the water ----------------------------------------------------------------------------

    private class Recorder {
        val events = com.pafoid.skate.engine.core.EventSystem()
        val dived = mutableListOf<com.pafoid.skate.engine.events.SwimDived>()
        val surfaced = mutableListOf<com.pafoid.skate.engine.events.SwimSurfaced>()
        val splashes = mutableListOf<Vector3f>()
        init {
            events.subscribe<com.pafoid.skate.engine.events.SwimDived> { dived += it }
            events.subscribe<com.pafoid.skate.engine.events.SwimSurfaced> { surfaced += it }
        }
    }

    /** A swim chain publishing to [r]; [move] integrates the body's velocity each frame (no physics world here). */
    private fun chain(r: Recorder, handle: Handle, move: Boolean): (Int) -> Unit {
        val all = listOf(SwimSystem(cameras, null, { queries }, { 0f }, r.events, splash = { r.splashes += it }),
            LocomotionSystem(cameras, null), CharacterMotionSystem())
        all.forEach { it.init(scene) }
        return { n -> repeat(n) {
            all.forEach { it.update(dt) }
            if (move) handle.location.fma(dt, handle.linearVelocity)
        } }
    }

    @Test
    fun RunningJumpIntoDeepWater_DivesIn_OneDivedEvent_OneSplash_AndEndsUnderwater() {
        val r = Recorder()
        val (go, handle) = swimmer(feetY = -0.1f) // the feet just in
        handle.linearVelocity.set(0f, -3f, 5f)
        val run = chain(r, handle, move = true)
        run(1)
        val c = go.getComponent<SwimComponent>()!!
        assertEquals(SwimState.DIVE_IN, c.state)
        assertEquals("swim_dive_in", go.getComponent<CharacterAnimationComponent>()!!.clip)
        assertEquals(0f, handle.gravityScale)
        run(90)
        assertTrue(c.state.underwater, "ends under water: ${c.state}, feet ${handle.location}")
        assertTrue(handle.location.z > 2f, "went forward along the run: ${handle.location}")
        assertEquals(1, r.dived.size)
        assertTrue(r.dived.single().diveIn)
        assertEquals(1, r.splashes.size, "one splash, on entering")
        assertEquals(0f, r.splashes.single().y, 1e-4f, "on the surface")
        assertTrue(r.surfaced.isEmpty())
    }

    @Test
    fun DivingAndSurfacing_PublishOnce_WithoutSplashes() {
        val r = Recorder()
        val (go, handle) = swimmer(feetY = -3f) // under
        val run = chain(r, handle, move = false)
        run(5)
        handle.location.y = -1.5f // the head comes out
        run(60)
        val c = go.getComponent<SwimComponent>()!!
        assertEquals(SwimState.TREAD, c.state)
        assertEquals(1, r.surfaced.size)
        go.getComponent<InputStateComponent>()!!.crouchPressed = true
        run(5)
        assertEquals(1, r.dived.size)
        assertFalse(r.dived.single().diveIn)
        assertTrue(r.splashes.isEmpty(), "entering and leaving slowly does not splash")
    }

    @Test
    fun LeavingTheWaterFast_Splashes_SlowlyDoesNot() {
        val r = Recorder()
        val (go, handle) = swimmer()
        val run = chain(r, handle, move = false)
        run(2)
        handle.location.y = -0.2f
        run(1)
        assertEquals(SwimState.NONE, go.getComponent<SwimComponent>()!!.state, "walked out")
        assertTrue(r.splashes.isEmpty())
        handle.location.y = -1.5f
        run(1)
        handle.location.y = -0.2f
        handle.linearVelocity.set(4f, 0f, 0f)
        run(1)
        assertEquals(1, r.splashes.size, "thrown out fast")
    }
}
