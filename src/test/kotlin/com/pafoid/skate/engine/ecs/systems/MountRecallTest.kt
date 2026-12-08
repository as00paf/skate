package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EngineWiring
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.events.MountRecalled
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.water.BuoyancyMode
import com.pafoid.skate.game.player.SkateGameplay
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-71 (GPL-29 §6B): the board is recalled into the hand, carried, mounted from the hand, dropped by a bail. */
class MountRecallTest {

    private class Handle(at: Vector3f) : IRigidBodyHandle {
        val location = Vector3f(at)
        val rotation = Quaternionf()
        override val mass = 5f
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
    private val scene = Scene("recall").apply { isRunning = true }
    private val events = EventSystem()
    private val recalled = mutableListOf<MountRecalled>().also { list -> events.subscribe<MountRecalled> { list += it } }
    private val puffs = mutableListOf<Vector3f>()
    private val mounts = MountSystem(events) { puffs += it }

    private val boardHandle = Handle(Vector3f(10f, 0f, 5f))
    private val board = GameObject("Board").addComponent(Transform(Vector3f(10f, 0f, 5f)))
        .addComponent(RigidBody3D(5f).apply { rawBody = boardHandle })
    private val riderHandle = Handle(Vector3f())
    private val rider = MountRiderComponent(mountTargetName = "Board", range = 1.5f, mountOffset = Vector3f(0f, 0.05f, 0f))
    private val input = InputStateComponent()
    private val controller = PlayerController(waterResponse = WaterResponse.BAIL)
    private val player = GameObject("Rider").addComponent(Transform()).addComponent(RigidBody3D(70f).apply { rawBody = riderHandle })
        .addComponent(rider).addComponent(input).addComponent(MotionIntent()).addComponent(controller)
        .addComponent(GroundStateComponent().apply { ground = GroundInfo(found = true, distance = 0f, grounded = true, walkable = true) })

    init {
        scene.addChild(board)
        scene.addChild(player)
        mounts.init(scene)
    }

    private val hand get() = Vector3f(MountCarry.FALLBACK_HAND).add(player.getComponent<Transform>()!!.translation)

    private fun recall() {
        input.recallPressed = true
        mounts.update(dt)
        input.recallPressed = false
    }

    @Test
    fun Recall_OnLand_PutsTheBoardInTheHand_OnceWithAPuffAtBothEnds() {
        recall()
        assertTrue(rider.carried)
        assertEquals(0f, boardHandle.location.distance(hand), 1e-5f, "in the hand (no skeleton: the fallback hand)")
        assertTrue(boardHandle.isKinematic, "carried: kinematic")
        assertEquals(0, boardHandle.collisionMask, "and collides with nothing")
        assertEquals(listOf(Vector3f(10f, 0f, 5f), hand), puffs)
        assertEquals(1, recalled.size)
        assertEquals(Vector3f(10f, 0f, 5f), recalled[0].from)
        assertTrue(recalled[0].mount === board && recalled[0].rider === player)

        recall()
        assertEquals(1, recalled.size, "already carried: nothing more")

        // Walking: the board follows the hand.
        player.getComponent<Transform>()!!.translation.set(3f, 0f, -2f)
        mounts.update(dt)
        assertEquals(0f, boardHandle.location.distance(hand), 1e-5f)
    }

    @Test
    fun Recall_DoesNothingWhileRiding() {
        rider.mounted = true
        recall()
        assertFalse(rider.carried)
        assertTrue(recalled.isEmpty())
    }

    @Test
    fun SharedButton_MountsInRange_RecallsOutOfRange() {
        assertFalse(MountMath.recall(pressed = true, mounted = false, carried = false, togglePressed = true, distance = 1f, range = 1.5f),
            "Y near the board gets on it")
        assertTrue(MountMath.recall(pressed = true, mounted = false, carried = false, togglePressed = true, distance = 9f, range = 1.5f),
            "Y far from it recalls it")
        assertTrue(MountMath.recall(pressed = true, mounted = false, carried = false, togglePressed = false, distance = 1f, range = 1.5f),
            "R recalls even near it")
        assertFalse(MountMath.recall(pressed = true, mounted = false, carried = true, togglePressed = false, distance = 0f, range = 1.5f))
        assertFalse(MountMath.recall(pressed = false, mounted = false, carried = false, togglePressed = false, distance = 9f, range = 1.5f))
    }

    @Test
    fun MountFromTheHand_DropsTheBoardUnderTheFeet_AndRides() {
        recall()
        assertEquals(0f, mountDistance(scene, player, rider, player.getComponent<RigidBody3D>()!!), "carried: always in range")
        assertEquals(MountRequest.MOUNT, MountMath.toggle(false, true, 0f, rider.range))

        riderHandle.location.set(2f, 0f, 1f)
        rider.mounted = true // the game applies the toggle (the skater's SkateCharacter)
        player.getComponent<MotionIntent>()!!.mount = MountRequest.MOUNT
        mounts.update(dt)
        assertFalse(rider.carried)
        assertEquals(0f, boardHandle.location.distance(2f, 0.05f, 1f), 1e-5f, "under the feet, at the mount offset")
        assertEquals(0f, riderHandle.location.distance(2f, 0f, 1f), 1e-5f, "the rider stays where it stood")
        assertTrue(boardHandle.isKinematic, "ridden")
    }

    @Test
    fun ABail_DropsTheCarriedBoardWhereThePlayerIs() {
        val respawns = RespawnSystem().also { it.init(scene) }
        recall()
        controller.waterResponse = WaterResponse.BAIL
        respawns.onWaterEntered(WaterEntered(GameObject("Pool"), player))
        assertFalse(rider.carried)
        assertFalse(boardHandle.isKinematic, "a free body again")
        assertEquals(-1, boardHandle.collisionMask)
        val dropped = Vector3f(boardHandle.location)
        repeat(10) { mounts.update(dt) }
        assertEquals(dropped, boardHandle.location, "left where it fell")
    }

    @Test
    fun ARespawn_LeavesADistantBoardWhereItIs() {
        val respawns = RespawnSystem().also { it.init(scene) }
        controller.respawnDelay = 0f
        respawns.update(dt) // remembers the start pose
        riderHandle.location.set(30f, -1f, 0f)
        respawns.onWaterEntered(WaterEntered(GameObject("Pool"), player))
        repeat(3) { respawns.update(dt); mounts.update(dt) }
        assertEquals(0f, riderHandle.location.length(), 1e-5f, "the player is back at its start")
        assertEquals(Vector3f(10f, 0f, 5f), boardHandle.location, "the board is not")
    }

    @Test
    fun RidingIntoDeepWater_DropsTheRiderOff_TheBoardFloatsAndStaysUntilRecalled_ThenSwimsAlongInTheHand() {
        val pool = GameObject("Pool").addComponent(Transform())
            .addComponent(WaterComponent(sizeX = 60f, sizeZ = 60f, depth = 4f, waves = mutableListOf()))
        val queries = WaterQueries().also { it.refresh(listOf(pool), null) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val swim = SwimSystem(cameras, null, { queries }, { 0f }).also { it.init(scene) }
        val swimmer = SwimComponent()
        player.addComponent(swimmer)
        controller.waterResponse = WaterResponse.SWIM
        swim.init(scene)
        rider.mounted = true
        riderHandle.location.set(0f, -1.6f, 0f) // rode off a dock: chest deep
        boardHandle.location.set(0f, -1.55f, 0f)

        swim.update(dt)
        assertFalse(rider.mounted, "dropped off")
        assertEquals(SwimState.TREAD, swimmer.state, "treads at once")
        mounts.update(dt)
        val board = this.board.getComponent<RigidBody3D>()!!
        assertFalse(boardHandle.isKinematic, "a free body")
        assertEquals(BuoyancyMode.AUTO, board.buoyancy, "the water's buoyancy makes it float")
        val left = Vector3f(boardHandle.location)
        repeat(60) { swim.update(dt); mounts.update(dt) }
        assertTrue(swimmer.state != SwimState.NONE, "swimming")
        assertEquals(left, boardHandle.location, "the board stays where it fell")

        recall()
        assertTrue(rider.carried, "recalled while swimming")
        assertEquals(0f, boardHandle.location.distance(hand), 1e-5f)
        repeat(30) { swim.update(dt); mounts.update(dt) }
        assertTrue(rider.carried, "it swims along in the hand")
        assertTrue(boardHandle.isKinematic)
    }

    @Test
    fun RecallIsBoundToRAndGamepadY_RIsFree_YIsSharedOnlyWithTheMountToggle() {
        val map = CharacterActions.register(ActionMap())
        EngineWiring.registerInteraction()
        SkateGameplay.register()
        ActionPresets.applyTo(map)
        val r = ActionBinding.Key(Keys.R).sourceId()
        val y = ActionBinding.GamepadButton(3).sourceId()
        assertEquals(setOf(r, y), map.bindings(CharacterActions.RECALL_MOUNT).map { it.sourceId() }.toSet())
        val usingR = map.definitions().filter { d -> map.bindings(d.id).any { it.sourceId() == r } }.map { it.id }
        assertEquals(listOf(CharacterActions.RECALL_MOUNT), usingR)
        val usingY = map.definitions().filter { d -> map.bindings(d.id).any { it.sourceId() == y } }.map { it.id }.toSet()
        assertEquals(setOf(CharacterActions.TOGGLE_MOUNT, CharacterActions.RECALL_MOUNT), usingY)
    }

    @Test
    fun CarriedIsLiveState_TheCarryTuningIsSaved() {
        rider.carried = true
        rider.reset()
        assertFalse(rider.carried)
        assertEquals("rightHand", MountRiderComponent().carrySocket)
    }
}
