package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ActionValue
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.systems.APPEARANCE_PREFIX
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.MountFollowSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.RagdollSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.cloth.ClothSolver
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

private const val DT = 1f / 60f

class MainSceneJacketClothTest {
    private val dir: File = createTempDirectory("main-jacket").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }

    @AfterEach
    fun cleanup() {
        world.destroy()
        runCatching { dir.deleteRecursively() }
    }

    private inner class Ride {
        val scene: Scene
        val skater: GameObject
        val character: SkateCharacter
        val input: InputStateComponent
        val state: SkateStateComponent
        val chain: CharacterSystemsChain
        private val cloths = ClothSystem()
        private val systems: List<(Float) -> Unit>
        private val at = Vector3f()
        private val other = Vector3f()
        var farthest = 0f
        var stretch = 0f

        init {
            val physics = PhysicsSystem(debug, physics3d = world)
            val running = listOf(GameObjectManager(), TransformSystem(), physics)
            scene = DiskSceneRig(dir, RepoSkaterAssets().manager()).load(running = running)
            skater = scene.children.single { it.name == SkateGameTemplate.SKATER_NAME }
            val probe = GroundProbeSystem(physics.groundQueries)
            val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
            chain = CharacterSystemsChain(cameras).init(scene)
            val jacket = AssimpLoader(mockk(relaxed = true), RepoSkaterAssets.keepingVao())
                .loadModel("assets/Models/skate_jacket.glb")
            val items = ItemDatabase().also { ItemSets.load(it, null) }
            val clothes = AppearanceSystem(EventSystem(), items) { path ->
                jacket.takeIf { path == EngineDefaults.Models.SKATE_JACKET }
            }
            val follow = MountFollowSystem()
            val transforms = TransformSystem()
            val animation = AnimationSystem()
            val ragdolls = RagdollSystem()
            val footIk = FootIkSystem(physics.groundQueries)
            listOf(probe, clothes, follow, transforms, animation, ragdolls, footIk, cloths).forEach { it.init(scene) }
            scene.start()
            scene.isRunning = true
            systems = listOf(
                physics::fixedUpdate, probe::fixedUpdate, clothes::update, chain::update, animation::update,
                ragdolls::update, follow::update, transforms::update, footIk::update, cloths::update,
            )
            character = checkNotNull(SkateCharacter.of(skater)) { "not a skater" }
            input = checkNotNull(skater.getComponent<InputStateComponent>()) { "no input" }
            state = checkNotNull(skater.getComponent<SkateStateComponent>()) { "no skate state" }
        }

        fun cloth(): ClothComponent {
            val garment = skater.children.single { it.name == APPEARANCE_PREFIX + SkateGameTemplate.JACKET_SLOT }
            return checkNotNull(garment.getComponent<ClothComponent>()) { "the jacket has no cloth" }
        }

        fun solver(): ClothSolver = checkNotNull(cloths.solverOf(cloth())) { "the jacket is not simulated" }

        fun frames(count: Int, before: () -> Unit = {}) = repeat(count) {
            before()
            scene.getComponent<EnvironmentComponent>()?.runtime?.step(DT, running = true, animateInEditor = false)
            systems.forEach { it(DT) }
            look()
        }

        private fun look() {
            val solver = solver()
            for (i in 0 until solver.particleCount) {
                solver.renderPosition(i, at)
                assertTrue(at.isFinite, "particle $i is at $at in ${state.state}")
                farthest = maxOf(farthest, at.distance(solver.target(i, other)))
            }
            val edges = solver.topology.edges
            for (e in 0 until edges.count) {
                if (edges.compliance[e] != solver.profile.stretchCompliance) continue
                solver.position(edges.indices[e * 2], at)
                solver.position(edges.indices[e * 2 + 1], other)
                stretch = maxOf(stretch, at.distance(other) / edges.restLength[e])
            }
        }

        fun press(id: String, down: Boolean, edge: String? = null) {
            @Suppress("UNCHECKED_CAST")
            val sampled = InputStateComponent::class.java.getDeclaredField("sampled").apply { isAccessible = true }
                .get(input) as HashMap<String, ActionValue>
            val action = sampled.getOrPut(id) { ActionValue() }
            for (field in listOf("down", "pressed", "released")) {
                ActionValue::class.java.getDeclaredField(field).apply { isAccessible = true }
                    .setBoolean(action, if (field == "down") down else field == edge)
            }
        }
    }

    @Test
    fun MainScene_JacketStaysWhole_RidingInATrickAndInABail() {
        val ride = Ride()
        ride.frames(30)
        ride.character.mounted = true
        ride.frames(20)
        ride.input.moveDirection.set(0f, 1f)
        ride.frames(70)
        assertTrue(ride.cloth().simulating)
        assertTrue(ride.farthest > 0.02f, "speed and wind move the jacket: ${ride.farthest} m")

        ride.input.moveDirection.set(0f, 0f)
        ride.frames(1) { ride.press(SkateActions.OLLIE, down = true, edge = "pressed") }
        ride.frames(18) { ride.press(SkateActions.OLLIE, down = true) }
        ride.frames(1) { ride.press(SkateActions.OLLIE, down = false, edge = "released") }
        ride.frames(2) { ride.press(SkateActions.OLLIE, down = false) }
        ride.frames(1) { ride.press(SkateActions.FLIP, down = true, edge = "pressed") }
        ride.frames(70) { ride.press(SkateActions.FLIP, down = false) }
        assertEquals(TrickType.KICKFLIP, ride.character.lastLandedTrick)

        assertTrue(ride.chain.respawns.forceBail(ride.skater))
        ride.frames(10)
        assertEquals(SkateState.BAIL, ride.state.state)
        ride.frames(120)

        val limit = ride.cloth().profile.maxDistanceBottom
        assertTrue(ride.farthest <= limit + 0.001f, "a particle went ${ride.farthest} m from its place")
        assertTrue(ride.stretch < 1.8f, "the cloth stretched ${ride.stretch} times")
    }
}
