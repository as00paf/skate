package com.pafoid.skate.game.player

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.templates.createDefaultScenes
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.SchemaMigrations
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.systems.FlickSystem
import com.pafoid.skate.engine.ecs.systems.FlickRestoreSystem
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.FlickComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * GPL-40h on the human's path: a new project's MainScene is saved at the current scene schema with the Skater as plain
 * ECS components (no behavior id or config path), decoded from disk and played on real Bullet physics. The skater
 * walks from its input state, then gets on the board and pushes off, through the real character systems.
 */
class MainScenePlayTest {

    private val dir: File = kotlin.io.path.createTempDirectory("gpl40h").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }
    private val serializer = Serializer()

    @AfterEach
    fun cleanup() {
        world.destroy()
        runCatching { dir.deleteRecursively() }
    }

    private lateinit var sceneManager: SceneManager

    private fun saveMainScene(physics: PhysicsSystem, systems: SystemManager): String {
        val logger = LoggerService()
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
            every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
            every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        }
        sceneManager = SceneManager(assets, EventSystem(), serializer, systems, logger)
        val engine = mockk<Engine>(relaxed = true).also {
            every { it.assetsManager } returns assets
            every { it.sceneManager } returns sceneManager
            every { it.logger } returns logger
        }
        val scenesDir = File(dir, "Scenes")
        PrefabsGenerator(engine).apply { projectAssetsDir = File(dir, "Assets").path + File.separator }.createDefaultScenes(serializer, scenesDir)
        sceneManager.closeAllScenes()
        listOf(GameObjectManager(), TransformSystem(), physics).forEach { systems.addSystem(it) }
        systems.start()
        return File(scenesDir, "${PrefabsGenerator.DEFAULT_SCENE}.scene").readText()
    }

    private fun horizontal(go: GameObject): Vector3f = go.getComponent<RigidBody3D>()!!.getWorldPosition().mul(1f, 0f, 1f)

    @Test
    fun MainScene_LoadsAtTheCurrentSchema_AndTheSkaterMovesOnPlay() {
        SkateGameplay.register()
        val physics = PhysicsSystem(debug, physics3d = world)
        val systems = SystemManager()
        val text = saveMainScene(physics, systems)

        val root = serializer.json.parseToJsonElement(text).jsonObject
        assertEquals(FileKind.SCENE.currentSchema, root[SchemaMigrations.SCHEMA_KEY]!!.jsonPrimitive.int)
        assertFalse(text.contains("behaviorId"), "PlayerController saves no behavior id any more")
        assertFalse(text.contains("configPath"), "PlayerController saves no config path any more")

        val scene: Scene = serializer.decodeFile<Scene?>(FileKind.SCENE, text)!!.also { sceneManager.openScenes(listOf(it)) }
        val skater = scene.children.single { it.name == "Skater" }
        listOf(
            InputStateComponent::class, PlayerController::class, GroundStateComponent::class, LocomotionComponent::class,
            MountRiderComponent::class, SkateStateComponent::class, SkateComboComponent::class,
            SkateTrickInputComponent::class, CharacterAnimationComponent::class, FootIkComponent::class,
        ).forEach { type -> assertNotNull(skater.components.firstOrNull { type.isInstance(it) }, "the saved Skater has a ${type.simpleName}") }

        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)
        scene.start()
        scene.isRunning = true
        val dt = 1f / 60f
        fun frames(n: Int) = repeat(n) {
            physics.fixedUpdate(dt)
            probe.fixedUpdate(dt)
            chain.update(dt)
        }
        val input = skater.getComponent<InputStateComponent>()!!

        frames(30) // lands and settles at the spawn
        val start = horizontal(skater)
        input.moveDirection.set(0f, 0.4f)
        frames(40)
        val onFoot = skater.getComponent<LocomotionComponent>()!!.state
        assertTrue(onFoot == LocomotionState.WALK || onFoot == LocomotionState.RUN, "walking: $onFoot")
        val walked = horizontal(skater).distance(start)
        assertTrue(walked > 0.3f, "the skater walks on Play: $walked m")

        input.moveDirection.set(0f, 0f)
        frames(60)
        skater.skater.mounted = true
        val mounted = horizontal(skater)
        input.moveDirection.set(0f, 1f)
        frames(60)
        val riding = skater.getComponent<SkateStateComponent>()!!.state
        assertTrue(riding == SkateState.PUSH || riding == SkateState.RIDE, "riding after pushing: $riding")
        val rolled = horizontal(skater).distance(mounted)
        assertTrue(rolled > 1f, "the skater pushes off on the board: $rolled m")
    }

    @Test
    fun MainScene_BoardFlickIsTunedAndTheFirstPersonCameraStepsWhileWalking() {
        SkateGameplay.register()
        val physics = PhysicsSystem(debug, physics3d = world)
        val text = saveMainScene(physics, SystemManager())
        val scene: Scene = serializer.decodeFile<Scene?>(FileKind.SCENE, text)!!.also { sceneManager.openScenes(listOf(it)) }
        val skater = scene.children.single { it.name == "Skater" }

        // GPL-46: the pop and trick flicks are saved with the skater, at their defaults, for the inspector to tune.
        val tricks = skater.getComponent<SkateStateComponent>()!!.tricks
        assertEquals(DEFAULT_POP_FLICK, tricks.popFlick)
        assertEquals(DEFAULT_TRICK_FLICK, tricks.trickFlick)

        val camera = scene.children.single { it.name == PrefabsGenerator.CAMERA_FIRST_PERSON }
        val flick = camera.getComponent<FlickComponent>()
        assertNotNull(flick, "the first-person camera reuses the flick as a step")
        assertEquals("Skater", flick!!.characterName)

        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)
        val restore = FlickRestoreSystem().also { it.init(scene) }
        val flicks = FlickSystem().also { it.init(scene) }
        scene.start()
        scene.isRunning = true
        val dt = 1f / 60f
        val eye = camera.getComponent<Transform>()!!.translation
        val rest = Vector3f(eye)
        var highest = 0f
        fun frames(n: Int) = repeat(n) {
            restore.update(dt)
            assertEquals(rest, eye, "last frame's step is taken off before anything reads the camera")
            physics.fixedUpdate(dt)
            probe.fixedUpdate(dt)
            chain.update(dt)
            flicks.update(dt)
            highest = maxOf(highest, eye.y - rest.y)
        }
        frames(30)
        assertEquals(0f, highest, "standing: no step")
        skater.getComponent<InputStateComponent>()!!.moveDirection.set(0f, 0.4f)
        frames(60)
        assertTrue(highest > 0.5f * flick.profile.lift, "walking: the camera rises by up to ${flick.profile.lift} m, saw $highest")
    }

    @Test
    fun MainScene_ALandingRaisesTheGroundsParticles_ThroughTheRealGroundAndSurfaceQueries() {
        SkateGameplay.register()
        val physics = PhysicsSystem(debug, physics3d = world)
        val text = saveMainScene(physics, SystemManager())
        val scene: Scene = serializer.decodeFile<Scene?>(FileKind.SCENE, text)!!.also { sceneManager.openScenes(listOf(it)) }
        val skater = scene.children.single { it.name == "Skater" }
        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)
        val surfaces = physics.surfaceQueries
        // GPL-66: wired as SkateGameplay.install wires it.
        val particles = SkateSurfaceParticlesSystem(physics.groundQueries, { hit -> synchronized(surfaces) { surfaces.surfaceOf(hit) } })
            .also { it.init(scene) }
        scene.start()
        scene.isRunning = true
        val dt = 1f / 60f
        repeat(60) {
            physics.fixedUpdate(dt)
            probe.fixedUpdate(dt)
            chain.update(dt)
        }
        skater.skater.mounted = true
        val skate = skater.getComponent<SkateStateComponent>()!!
        skate.state = SkateState.AIR
        particles.update(dt)
        skate.state = SkateState.RIDE
        skate.landingImpact = 5f
        particles.update(dt)

        val burst = particles.started.single()
        assertEquals(SkateSurfaceParticles.Kind.LANDING, burst.kind)
        val feet = skater.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
        assertTrue(burst.point.distance(feet.x, burst.point.y, feet.z) < 1f, "under the skater: ${burst.point} vs $feet")
        assertTrue(kotlin.math.abs(burst.point.y - feet.y) < 1.5f, "on the ground: ${burst.point} vs $feet")
        assertTrue(burst.emitter.burstCount > 0, "the MainScene ground (${burst.surface}) raises particles")
        assertTrue(scene.children.any { it.name == "SurfaceParticles:${burst.surface}" }, "the burst is in the scene")
    }
}
