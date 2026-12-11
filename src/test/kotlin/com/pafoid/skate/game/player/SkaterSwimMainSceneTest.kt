package com.pafoid.skate.game.player

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EngineWiring
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterAnimationSystem
import com.pafoid.skate.engine.ecs.systems.CharacterMotionSystem
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.LocomotionSystem
import com.pafoid.skate.engine.ecs.systems.MountFollowSystem
import com.pafoid.skate.engine.ecs.systems.MountSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.RespawnSystem
import com.pafoid.skate.engine.ecs.systems.SwimSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.ecs.systems.TraversalSystem
import com.pafoid.skate.engine.events.MountRecalled
import com.pafoid.skate.engine.events.SwimDived
import com.pafoid.skate.engine.events.SwimSurfaced
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.game.ui.GameUi
import com.pafoid.skate.game.ui.SkateHudSystem
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.SkateGameTemplate
import com.pafoid.skate.templates.TemplateContext
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * GPL-72 (GPL-29 g6): the skater of the Skate template's real MainScene, with real physics and the engine's and skate
 * game's systems as the engine wires them, rides into the swim basin, falls off, treads, dives, surfaces (the breath
 * meter drains and refills), recalls the board into his hand and climbs out onto the coping.
 */
class SkaterSwimMainSceneTest {

    @TempDir
    lateinit var dir: File

    private val dt = 1f / 60f
    private val events = EventSystem()
    private val manager = SystemManager()
    private lateinit var scene: Scene
    private val trace = StringBuilder()

    @AfterEach
    fun tearDown() = manager.destroy()

    private val skater get() = scene.findFirstByName("Skater")!!
    private val board get() = scene.findFirstByName(rider.mountTargetName)!!
    private val input get() = skater.getComponent<InputStateComponent>()!!
    private val swim get() = skater.getComponent<SwimComponent>()!!
    private val rider get() = skater.getComponent<MountRiderComponent>()!!
    private val traversal get() = skater.getComponent<TraversalComponent>()!!
    private val feet: Vector3f get() = skater.getComponent<RigidBody3D>()!!.getWorldPosition()
    private val meter get() = scene.findFirstByName(GameUi.BREATH_NAME)!!
    private val meterShown get() = meter.getComponent<UIElementComponent>()!!.visible
    private val meterFill get() = meter.getComponent<UIProgressBarComponent>()!!.value

    private fun play() {
        NativeLibraryLoader().loadNativeLibrary()
        val engine = mockk<Engine>(relaxed = true)
        val prefabs = PrefabsGenerator(engine, loadAssets = false)
        scene = SkateGameTemplate.buildScenes(TemplateContext(dir, "Game", NewProjectSettings(SkateGameTemplate.ID)), prefabs).single()
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val physics = PhysicsSystem(mockk(relaxed = true), events)
        val respawns = EngineWiring.connectWater(RespawnSystem(), events)
        val states = SkateStateSystem(cameras)
        respawns.addParticipant(states)
        manager.apply {
            addSystem(TransformSystem())
            addSystem(physics)
            addSystem(GroundProbeSystem(physics.groundQueries))
            addSystem(PhysicsFrameSystem(physics))
            addSystem(respawns)
            addSystem(TraversalSystem(cameras, null, physics.queries))
            addSystem(SwimSystem(cameras, null, { physics.waterQueries }, events = events, outOfBreath = { respawns.forceBail(it) }))
            addSystem(LocomotionSystem(cameras))
            addSystem(CharacterAnimationSystem())
            addSystem(CharacterMotionSystem())
            addSystem(MountSystem(events))
            addSystem(MountFollowSystem())
            addSystem(SkateIntentSystem(cameras))
            addSystem(states)
            addSystem(SkateHudSystem(events))
            start()
        }
        // Start on the floor 8 m north of the basin, the board beside him, both facing it (south, -Z).
        listOf(skater to 0f, board to 0.6f).forEach { (go, dx) ->
            go.getComponent<Transform>()!!.apply {
                translation.set(PrefabsGenerator.BASIN_X - 1.5f + dx, if (go === skater) 0.15f else 0.1f, -12f)
                rotation.y = 180f
            }
        }
        manager.loadScene(scene)
        scene.isRunning = true
    }

    private fun frame(each: InputStateComponent.() -> Unit = {}) {
        input.apply {
            jumpPressed = false; crouchPressed = false; mountPressed = false; recallPressed = false
            each()
        }
        manager.update(dt)
        trace.append("${swim.state}/${if (rider.mounted) "riding" else "foot"} feet=${fmt(feet)}\n")
        if (trace.length > 20_000) trace.delete(0, trace.length - 20_000)
    }

    private fun fmt(v: Vector3f) = "(%.2f, %.2f, %.2f)".format(v.x, v.y, v.z)

    /** Runs frames with [each] until [done] or [seconds] pass; fails with the trace otherwise. */
    private fun until(what: String, seconds: Float, each: InputStateComponent.() -> Unit = {}, done: () -> Boolean) {
        repeat((seconds / dt).toInt()) {
            if (done()) return
            frame(each)
        }
        assertTrue(done(), "$what within $seconds s; last frames:\n${trace.takeLast(3000)}")
    }

    @Test
    fun TheSkater_RidesIntoTheBasin_Swims_Dives_Surfaces_RecallsTheBoard_AndClimbsOut() {
        play()
        val dived = mutableListOf<SwimDived>().also { l -> events.subscribe<SwimDived> { l += it } }
        val surfaced = mutableListOf<SwimSurfaced>().also { l -> events.subscribe<SwimSurfaced> { l += it } }
        val recalled = mutableListOf<MountRecalled>().also { l -> events.subscribe<MountRecalled> { l += it } }
        assertEquals(WaterResponse.SWIM, skater.getComponent<PlayerController>()!!.waterResponse, "the skater swims by default")
        repeat(30) { frame() } // settle on the floor

        // Get on the board, facing the basin (south, -Z: the camera's forward), and push off the floor's south edge.
        frame { mountPressed = true }
        until("on the board", 1f) { rider.mounted }
        until("ridden into the basin, fallen off", 8f, each = { moveDirection.set(0f, 1f) }) { !rider.mounted }
        assertTrue(feet.z < PrefabsGenerator.BASIN_NORTH_Z + 0.5f, "fell off over the water: ${fmt(feet)}")

        // In the water: swimming, the board floating behind.
        until("swimming", 3f) { swim.state != SwimState.NONE }
        // Stick released: treading needs no move input (the fall off the board keeps its speed, GPL-80).
        until("treading at the surface", 6f, each = { moveDirection.set(0f, 0f); jumpHeld = true }) { swim.state == SwimState.TREAD }
        assertFalse(rider.mounted)

        // Dive, swimming on (stick forward): the breath meter shows and drains.
        input.moveDirection.set(0f, 1f)
        val divesBefore = dived.size
        val surfacedBefore = surfaced.size
        frame { crouchPressed = true }
        assertEquals(SwimState.DIVE, swim.state)
        until("under water", 2f) { swim.state.underwater && swim.state != SwimState.DIVE }
        repeat(120) { frame() }
        assertTrue(meterShown, "the breath meter shows under water")
        assertTrue(meterFill < 0.95f, "and drains: $meterFill")
        assertEquals(divesBefore + 1, dived.size, "crouch dives (falling in at speed may already have dived in)")

        // Surface: the breath refills and the meter hides.
        until("surfaced", 6f, each = { jumpHeld = true }) { swim.state.atSurface }
        assertEquals(surfacedBefore + 1, surfaced.size)
        until("the meter hides once full", 4f) { !meterShown }

        // Recall the board into the hand while treading.
        frame { recallPressed = true }
        assertTrue(rider.carried, "the board is in his hand")
        assertEquals(1, recalled.size)

        // Swim back north to the coping and jump: he climbs out onto the floor.
        until("at the coping", 10f, each = { moveDirection.set(0f, -1f) }) {
            feet.z > PrefabsGenerator.BASIN_NORTH_Z - 0.7f && swim.state.atSurface
        }
        until("climbing out", 2f, each = { jumpPressed = true }) { traversal.active }
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalState.CLIMB_UP, traversal.state, "straight into the climb-up")
        until("out on the floor", 8f) { !traversal.active }
        assertEquals(SwimState.NONE, swim.state)
        assertEquals(0f, feet.y, 0.15f, "standing on the floor: ${fmt(feet)}")
        assertTrue(feet.z > PrefabsGenerator.BASIN_NORTH_Z, "past the coping: ${fmt(feet)}")
        assertTrue(rider.carried, "still holding the board")
        assertNotNull(board)
    }
}
