package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.CarrySide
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
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.events.MountRecalled
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.skate.input.ControlSchemes
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.engine.gameplay.skills.SkillSlots
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadStarted
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.gameplay.weapons.Weapons
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.FakeRawInput
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.physics3d.water.BuoyancyMode
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MountRecallTest {

    private class Handle(at: Vector3f) : FakeBodyHandle(at, mass = 5f)

    private val dt = 1f / 60f
    private val scene = Scene("recall").apply { isRunning = true }
    private val events = EventSystem()
    private val recalled = mutableListOf<MountRecalled>().also { list -> events.subscribe<MountRecalled> { list += it } }
    private val weaponLibrary = WeaponLibrary().apply {
        define(WeaponSet(listOf(WeaponDefinition("pistol", ammoType = "", magazineSize = 3, drawSeconds = 0f))))
    }
    private val weapons = WeaponSystem(events, { null }, weaponLibrary, CombatSystem(events) { null })
    private val reloads = mutableListOf<WeaponReloadStarted>().also { list ->
        events.subscribe<WeaponReloadStarted> { list += it }
    }
    private val mounts = MountSystem(events, weapons::takesReloadPress)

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

    private val hand get() = Vector3f().also { MountCarry.handPose(player, rider, it, Quaternionf()) }

    private fun recall() {
        input.recallPressed = true
        mounts.update(dt)
        input.recallPressed = false
        repeat(20) { mounts.update(dt) }
    }

    @Test
    fun Recall_OnLand_MovesTheBoardToTheHand_InOneSmoothPath() {
        input.recallPressed = true
        mounts.update(dt)
        input.recallPressed = false
        assertTrue(rider.carried)
        assertTrue(boardHandle.isKinematic, "carried: kinematic")
        assertEquals(0, boardHandle.collisionMask, "and collides with nothing")
        assertEquals(1, recalled.size)
        assertEquals(Vector3f(10f, 0f, 5f), recalled[0].from)
        assertEquals(0f, recalled[0].to.distance(hand), 1e-5f)
        assertTrue(recalled[0].mount === board && recalled[0].rider === player)

        val path = List(16) { boardHandle.location.distance(hand).also { mounts.update(dt) } }
        assertTrue(path.first() in 1f..3f, "far away, only the last metres are seen: ${path.first()} m")
        assertTrue(path.zipWithNext().all { (a, b) -> b <= a && a - b < 0.4f }, "straight to the hand: $path")
        assertEquals(0f, path.last(), 1e-5f, "in the hand (no skeleton: the fallback hand)")

        recall()
        assertEquals(1, recalled.size, "already carried: nothing more")

        player.requireComponent<Transform>().translation.set(3f, 0f, -2f)
        mounts.update(dt)
        assertEquals(0f, boardHandle.location.distance(hand), 1e-5f)
    }

    @Test
    fun TheStancePicksTheHand_WhateverTheSocketSays() {
        fun side() = hand.x
        assertTrue(side() < -0.2f, "no stance: the right hand of the socket")
        val skate = SkateStateComponent()
        player.addComponent(skate)
        assertTrue(side() > 0.2f, "regular: the left hand")
        assertEquals(CarrySide.LEFT, MountCarry.handOf(player, rider))
        skate.preferredStance = PreferredStance.GOOFY
        assertTrue(side() < -0.2f, "goofy: the right hand")
        rider.carrySocket = "back"
        assertEquals(null, MountCarry.handOf(player, rider), "a socket that is not a hand stays")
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
    fun MountFromTheHand_ThrowsTheBoardDownUnderTheFeet_AndKeepsTheSpeed() {
        recall()
        assertEquals(
            0f, mountDistance(scene, player, rider, player.requireComponent<RigidBody3D>()), "carried: always in range",
        )
        assertEquals(MountRequest.MOUNT, MountMath.toggle(false, true, 0f, rider.range))

        riderHandle.linearVelocity.set(0f, 0f, 5f)
        rider.mounted = true // the game applies the toggle (the skater's SkateCharacter)
        player.requireComponent<MotionIntent>().mount = MountRequest.MOUNT
        val start = Vector3f(boardHandle.location)
        mounts.update(dt)
        assertFalse(rider.carried)
        assertTrue(rider.flight.feetOff)
        assertEquals(0f, boardHandle.location.distance(start), 1e-4f, "it leaves from the hand")
        val path = List(30) { mounts.update(dt); Vector3f(boardHandle.location) }
        assertTrue(path.zipWithNext().all { (a, b) -> a.distance(b) < 0.12f }, "no jump: $path")
        assertTrue(path.maxOf { it.z } > 0.4f, "it lands ahead of the feet")
        assertFalse(rider.flight.active)
        assertEquals(0f, boardHandle.location.distance(0f, 0.05f, 0f), 1e-5f, "under the feet, at the mount offset")
        assertEquals(0f, riderHandle.location.length(), 1e-5f, "the rider is not moved")
        assertEquals(5f, riderHandle.linearVelocity.z, "nor stopped")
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
        val board = this.board.requireComponent<RigidBody3D>()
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

    private inner class Devices {
        val raw = FakeRawInput()
        val map = CharacterActions.register(ActionMap()).also(Weapons::bindDefaults)
        private val reader = ActionInputReader(raw, map)
        private val sampler = InputSampleSystem(reader, reader.contexts, map)

        init {
            sampler.init(scene)
            weapons.init(scene)
            frame()
        }

        fun frame(key: Int? = null, button: Int? = null) {
            raw.keys.clear()
            raw.buttons.clear()
            key?.let { raw.keys += it }
            button?.let { raw.buttons += it }
            reader.update()
            sampler.update(dt)
            weapons.update(dt)
            mounts.update(dt)
        }
    }

    /** A pistol with one round gone, so a reload has something to do. */
    private fun arm(on: GameObject = player) =
        WeaponHolderComponent(mutableListOf("pistol"), magazines = mutableMapOf("pistol" to 2))
            .also { on.addComponent(it) }

    @Test
    fun R_WithAWeaponInHand_OnlyReloads_ThenRecallsOnceTheWeaponIsGone() {
        val holder = arm()
        val devices = Devices()

        devices.frame(Keys.R)
        assertEquals(1, reloads.size)
        assertTrue(recalled.isEmpty(), "the board stays where it is")

        devices.frame()
        holder.weapons.clear()
        devices.frame(Keys.R)
        assertEquals(1, reloads.size, "nothing to reload")
        assertEquals(1, recalled.size)
    }

    @Test
    fun R_WithAFullWeaponInHand_DoesNotRecallInstead() {
        arm().magazines["pistol"] = 3
        Devices().frame(Keys.R)
        assertTrue(reloads.isEmpty() && recalled.isEmpty())
    }

    @Test
    fun R_WithTheWeaponOnAChildObject_OnlyReloads() {
        val hands = GameObject("Hands").addComponent(Transform())
        arm(on = hands)
        player.addChild(hands)
        Devices().frame(Keys.R)
        assertEquals(1, reloads.size)
        assertTrue(recalled.isEmpty())
    }

    @Test
    fun R_WithTheWeaponHolderDisabled_Recalls() {
        arm().enabled = false
        Devices().frame(Keys.R)
        assertEquals(1, recalled.size)
        assertTrue(reloads.isEmpty())
    }

    @Test
    fun GamepadY_OrAReloadReboundOffR_RecallsWithAWeaponInHand() {
        arm()
        val devices = Devices()
        devices.frame(button = 3)
        assertEquals(1, recalled.size, "Y does not reload")
        assertTrue(reloads.isEmpty())

        rider.carried = false
        devices.map.rebind(Weapons.RELOAD, 0, ActionBinding.Key('T'.code))
        devices.frame()
        devices.frame(Keys.R)
        assertEquals(2, recalled.size)
        assertTrue(reloads.isEmpty())
    }

    @Test
    fun RecallIsBoundToRAndGamepadY_RIsSharedWithTheReload_YWithTheMountToggle() {
        val map = CharacterActions.register(ActionMap())
        Interaction.bindDefaults(map)
        SkateActions.register(map, ControlSchemes.DEFAULT)
        SkillSlots.bindDefaults(map)
        Combat.bindDefaults(map)
        Weapons.bindDefaults(map)
        val r = ActionBinding.Key(Keys.R).sourceId()
        val y = ActionBinding.GamepadButton(3).sourceId()
        assertEquals(setOf(r, y), map.bindings(CharacterActions.RECALL_MOUNT).map { it.sourceId() }.toSet())
        val usingR = map.definitions().map { it.id }
            .filter { id -> map.bindings(id).any { it.sourceId() == r } }.toSet()
        assertEquals(setOf(CharacterActions.RECALL_MOUNT, Weapons.RELOAD), usingR)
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
