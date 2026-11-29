package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.CameraPreset
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * GPL-40d: [MountRiderComponent] data, [MountSystem] placing any rider and its mount (no game behavior), and
 * [RespawnSystem] bailing and respawning a plain on-foot player.
 */
class MountAndRespawnSystemsTest {

    private class FakeHandle(location: Vector3f = Vector3f(), yaw: Float = 0f) : IRigidBodyHandle {
        val location = Vector3f(location)
        val rotation = Quaternionf().rotationY(yaw)
        override val mass = 1f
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
    private val scene = Scene("test").apply { isRunning = true }
    private val offset = Vector3f(0.05f, -0.05f, 0.1f)

    private fun body(handle: FakeHandle, mass: Float = 80f) = RigidBody3D(mass).apply { rawBody = handle }

    // --- MountRiderComponent -----------------------------------------------------------------------------------------

    @Test
    fun MountRider_SavesTheTuningNotTheLiveState() {
        val c = MountRiderComponent(mountTargetName = "Horse", range = 2f, mountOffset = Vector3f(0f, 0.5f, 0.2f), rideHeight = 0.3f, startMounted = true)
        c.mounted = false
        c.mountDistance = 1.2f
        c.mountSpin = Quaternionf().rotateY(1f)
        val json = Serializer().json
        val text = json.encodeToString(Component.serializer(), c)
        val back = json.decodeFromString(Component.serializer(), text) as MountRiderComponent

        assertEquals("Horse", back.mountTargetName)
        assertEquals(2f, back.range)
        assertEquals(Vector3f(0f, 0.5f, 0.2f), back.mountOffset)
        assertEquals(0.3f, back.rideHeight)
        assertTrue(back.mounted, "a rider that starts mounted is on its mount after loading")
        assertTrue(back.mountDistance.isNaN())
        assertNull(back.mountSpin)
        assertFalse("mountDistance" in text || "mountSpin" in text || "\"mounted\"" in text, text)
    }

    @Test
    fun MountRider_ResetGoesBackToTheStartMountedState() {
        val c = MountRiderComponent(startMounted = false).apply { mounted = true; mountSpin = Quaternionf(); mountDistance = 1f }
        c.reset()
        assertFalse(c.mounted)
        assertNull(c.mountSpin)
        assertTrue(c.mountDistance.isNaN())
        assertTrue(MountRiderComponent(startMounted = true).apply { mounted = false; reset() }.mounted)
    }

    @Test
    fun MountRider_CameraFramingFollowsTheModeOnlyWhenEnabled() {
        val c = MountRiderComponent(walkCameraDistance = 4f, walkCameraHeight = 1.4f, rideCameraDistance = 6f, rideCameraHeight = 1f)
        assertNull(c.cameraPreset, "off by default: the camera keeps its own framing")
        c.cameraPresets = true
        assertEquals(CameraPreset(4f, 1.4f), c.cameraPreset)
        c.mounted = true
        assertEquals(CameraPreset(6f, 1f), c.cameraPreset)
    }

    @Test
    fun MountRider_IsARegisteredComponentType() {
        val c = MountRiderComponent()
        assertEquals(ComponentType.MOUNT_RIDER, c.type)
        assertTrue(ComponentType.MOUNT_RIDER.instantiate() is MountRiderComponent)
    }

    // --- MountSystem ---------------------------------------------------------------------------------------------------

    private class MountRig(val rider: GameObject, val riderHandle: FakeHandle, val board: FakeHandle, val system: MountSystem) {
        val component get() = rider.components.filterIsInstance<MountRiderComponent>().first()
    }

    private fun mountRig(target: String = "Board", boardAt: Vector3f = Vector3f(0.5f, 0.06f, 0.8f), boardYaw: Float = 0.7f): MountRig {
        val riderHandle = FakeHandle()
        val boardHandle = FakeHandle(boardAt, boardYaw)
        val rider = GameObject("Rider")
            .addComponent(Transform())
            .addComponent(body(riderHandle))
            .addComponent(MountRiderComponent(mountTargetName = target, mountOffset = Vector3f(offset)))
        scene.addChild(rider)
        scene.addChild(GameObject("Board").addComponent(Transform()).addComponent(body(boardHandle, 2f)))
        return MountRig(rider, riderHandle, boardHandle, MountSystem().also { it.init(scene) })
    }

    @Test
    fun MountSystem_AMountRequestSnapsTheRiderOntoTheDeckAndConsumesIt() {
        val r = mountRig()
        r.component.mounted = true
        val intent = MotionIntent().apply { mount = MountRequest.MOUNT }
        r.rider.addComponent(intent)

        r.system.update(dt)

        assertEquals(0.7f, MotionMath.yawOfRotation(r.riderHandle.rotation), 1e-5f)
        val feet = MountMath.riderFeet(Vector3f(0.5f, 0.06f, 0.8f), 0.7f, offset)
        assertEquals(feet.x, r.riderHandle.location.x, 1e-5f)
        assertEquals(feet.z, r.riderHandle.location.z, 1e-5f)
        assertEquals(MountRequest.NONE, intent.mount, "the request is done once")
        assertTrue(r.board.isKinematic)
        assertEquals(0, r.board.collisionMask)
    }

    @Test
    fun MountSystem_CarriesARiddenMountAtTheFeetAndFreesItAfter() {
        val r = mountRig(boardYaw = 0f)
        r.riderHandle.location.set(3f, 0.1f, -2f)
        r.component.mounted = true
        r.system.update(dt)
        val carried = MountMath.mountPosition(Vector3f(3f, 0.1f, -2f), 0f, offset)
        assertEquals(carried.x, r.board.location.x, 1e-5f)
        assertEquals(carried.y, r.board.location.y, 1e-5f)
        assertEquals(MountMath.MOUNT_LAYER, r.board.collisionLayer)
        assertEquals(0, r.riderHandle.collisionMask and MountMath.MOUNT_LAYER)

        r.component.mounted = false
        r.riderHandle.location.set(10f, 0.1f, 0f)
        r.system.update(dt)
        assertFalse(r.board.isKinematic)
        assertEquals(-1, r.board.collisionMask)
        assertEquals(carried.x, r.board.location.x, 1e-5f, "a free mount stays where it was left")
    }

    @Test
    fun MountSystem_NoTargetNameOrNoSuchObjectDoesNothing() {
        for (name in listOf("", "Missing")) {
            val r = mountRig(target = name)
            r.component.mounted = true
            r.system.update(dt)
            assertFalse(r.board.isKinematic, "'$name' names no mount")
            assertTrue(MountSystem.mountDistance(scene, r.rider, r.component, r.rider.components.filterIsInstance<RigidBody3D>().first()).isNaN())
            scene.children.toList().forEach(scene::removeChild)
        }
    }

    @Test
    fun MountSystem_RunsAfterTheMotionApplierAndBeforeTheBoardFollow() {
        val system = MountSystem()
        assertTrue(CharacterMotionSystem::class in system.runsAfter)
        assertTrue(MountFollowSystem::class in system.runsBefore)
        assertTrue(PhysicsFrameSystem::class in system.runsBefore)
        assertTrue(MountSystem::class in CharacterMotionSystem().runsBefore)
    }

    // --- RespawnSystem -------------------------------------------------------------------------------------------------

    @Test
    fun RespawnSystem_PlainPlayerBailsAfterItsDelayAndRespawnsAtTheSpawnPoint() {
        val handle = FakeHandle(Vector3f(0f, 1f, 0f))
        val locomotion = LocomotionComponent().apply { state = LocomotionState.RUN; speed = 5f }
        val controller = PlayerController(waterResponse = WaterResponse.BAIL, respawnDelay = 0.5f)
        val player = GameObject("Walker").addComponent(Transform()).addComponent(body(handle)).addComponent(controller).addComponent(locomotion)
        scene.addChild(player)
        val spawn = Vector3f(-5f, 1f, 3f)
        scene.addChild(GameObject("Spawn").apply {
            tag = PrefabsGenerator.SPAWN_POINT_TAG
            addComponent(Transform(Vector3f(spawn)).also { it.worldMatrix.translation(spawn).rotateY(1.2f) })
        })
        val system = RespawnSystem().also { it.init(scene) }

        system.update(dt)
        handle.location.set(20f, -0.5f, 0f)
        handle.linearVelocity = Vector3f(6f, 0f, 0f)
        system.onWaterEntered(WaterEntered(GameObject("Pool"), player))
        assertEquals(0.5f, controller.respawnIn, 1e-6f)

        repeat(10) { system.update(dt) }
        assertEquals(20f, handle.location.x, "no respawn before the delay")

        repeat(30) { system.update(dt) }
        assertEquals(spawn, handle.location)
        assertEquals(1.2f, MotionMath.yawOfRotation(handle.rotation), 1e-4f)
        assertEquals(0f, handle.linearVelocity.length())
        assertEquals(LocomotionState.IDLE, locomotion.state)
        assertTrue(controller.respawnIn.isNaN())
    }

    @Test
    fun RespawnSystem_NonePolicyAndStoppedScenesIgnoreWater() {
        val controller = PlayerController(waterResponse = WaterResponse.NONE)
        val player = GameObject("Walker").addComponent(Transform()).addComponent(body(FakeHandle())).addComponent(controller)
        scene.addChild(player)
        val system = RespawnSystem().also { it.init(scene) }
        system.onWaterEntered(WaterEntered(GameObject("Pool"), player))
        assertTrue(controller.respawnIn.isNaN())

        controller.waterResponse = WaterResponse.BAIL
        scene.isRunning = false
        system.onWaterEntered(WaterEntered(GameObject("Pool"), player))
        assertTrue(controller.respawnIn.isNaN(), "the editor (not playing) ignores water")
    }

    @Test
    fun RespawnSystem_ParticipantsSetTheWaitAndAreToldOfTheRespawn() {
        val handle = FakeHandle(Vector3f(0f, 1f, 0f))
        val controller = PlayerController(waterResponse = WaterResponse.BAIL, respawnDelay = 0.5f)
        val player = GameObject("Rider").addComponent(Transform()).addComponent(body(handle)).addComponent(controller)
        scene.addChild(player)
        val bailed = mutableListOf<GameObject>()
        val respawned = mutableListOf<GameObject>()
        val game = object : com.pafoid.skate.engine.gameplay.RespawnParticipant {
            override fun bail(character: GameObject): Float { bailed += character; return 1f }
            override fun respawned(character: GameObject) { respawned += character }
        }
        val system = RespawnSystem().also { it.addParticipant(game); it.addParticipant(game); it.init(scene) }

        system.update(dt)
        system.onWaterEntered(WaterEntered(GameObject("Pool"), player))
        assertEquals(listOf(player), bailed, "asked once, even when added twice")
        assertEquals(1f, controller.respawnIn, 1e-6f, "the longer of the game's bail and the player's delay")

        repeat(70) { system.update(dt) }
        assertEquals(listOf(player), respawned)
    }

    @Test
    fun RespawnSystem_RunsBeforeThePlayersMove() {
        val system = RespawnSystem()
        assertTrue(PlayerMotionSystem::class in system.runsBefore)
        assertTrue(LocomotionSystem::class in system.runsBefore)
    }
}
