package com.pafoid.skate.templates.showcase

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.OsmSamples
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshSource
import com.pafoid.skate.engine.assets.cpumesh.ModelCpuMeshes
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.defaults.clips.MixamoParkourClips
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SpatialAudio
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverState
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraControlSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.DebrisSystem
import com.pafoid.skate.engine.ecs.systems.DestructionSystem
import com.pafoid.skate.engine.ecs.systems.EnvironmentSystem
import com.pafoid.skate.engine.ecs.systems.FlyInput
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SkateSurfaceSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.ecs.systems.TrailStampSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.environment.WindCycle
import com.pafoid.skate.engine.events.DestructibleDamaged
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.gameplay.vehicle.VehicleDriverSystem
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.engine.net.LoopbackPredictionSystem
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackendFallback
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.destruction.RuntimeFractureService
import com.pafoid.skate.engine.physics3d.jolt.JoltPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.MapTransform
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiInputFrame
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiMapSystem
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.createWithShowcase
import com.pafoid.skate.templates.editorEngine
import com.pafoid.skate.templates.pathEchoAssets
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestMethodOrder
import java.io.File
import java.util.Properties

private const val DT = 1f / 60f
private const val PLAY_FRAMES = 300 // 5 s
private const val PARTICLE_SAMPLE_FRAME = 30 // 0.5 s
private const val NETCODE_WARMUP_FRAMES = 120 // connect, spawn and first snapshots
private const val FOCUS_FRAMES = 240
private const val FLOOR_TOP = 0f
private const val SETTLED_SPEED = 0.05f

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
open class FeatureShowcaseSmokeTest {

    protected open val backend: PhysicsBackend get() = PhysicsBackend.BULLET

    private val dir: File = kotlin.io.path.createTempDirectory("showcase-smoke").toFile()
    private val serializer = Serializer()
    private val logger = LoggerService()
    private val events = EventSystem()
    private val systems = SystemManager()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val assets = pathEchoAssets().also {
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = 1 } }
    }
    private val sceneManager = SceneManager(assets, events, serializer, systems, logger)

    private val al = FakeAudioBackend()
    private val audioEngine = AudioEngine(logger, al.backend)

    private var pointer = UiInputFrame()
    private val pauseMenu = PauseMenuSystem(setFrozen = { systems.paused = it })
    private lateinit var world: IPhysics3D
    private val fallbacks = mutableListOf<PhysicsBackendFallback>()
    private var appliedBackend: PhysicsBackend? = null
    private lateinit var physics: PhysicsSystem
    private lateinit var destruction: DestructionSystem
    private val fractured = mutableListOf<Fractured>()
    private val damaged = mutableListOf<DestructibleDamaged>()
    private lateinit var scene: Scene
    private val start = mutableMapOf<String, Vector3f>()

    private val heights = mutableMapOf<String, MutableList<Float>>()
    private val rotations = mutableMapOf<String, MutableList<Vector3f>>()
    private val animationTimes = mutableListOf<Float>()
    private val particleCounts = mutableMapOf<String, Int>()
    private val netcodeErrors = mutableListOf<Float>()
    private val netcodeLags = mutableListOf<Float>()
    private val watersEntered = mutableListOf<Pair<String, String>>()

    private fun obj(name: String): GameObject = scene.demoObjects().singleOrNull { it.name == name }
        ?: error("'$name' missing from the showcase: ${scene.demoObjects().map { it.name }}")

    private fun area(label: String) = scene.demoObjects()
        .filter { it.name.startsWith("[$label] ") && it.name !in setOf("[$label] Pad", "[$label] Floor label") }

    private fun Transform.pos() = Vector3f(translation)

    @BeforeAll
    fun createProjectLoadShowcaseAndPlay() {
        NativeLibraryLoader().loadNativeLibrary()
        world = Physics3DFactory.create(debug, backend) { fallbacks += it }
        physics = PhysicsSystem(debug, events, physics3d = world)
        val cameraManager = CameraManager(events)
        val debris = DebrisSystem()
        destruction = DestructionSystem(events, queries = { physics.queries }, debris = debris,
            fractureService = RuntimeFractureService(executor = { it.run() }))
        listOf(
            GameObjectManager(), TransformSystem(), cameraManager, EnvironmentSystem(),
            TerrainSystem({ error(it) }), TerrainStreamingSystem(executor = { it.run() }),
            AudioSystem(audioEngine, logger, assets, cameraManager),
            VehicleDriverSystem(physics::teleport), physics, PhysicsFrameSystem(physics),
            TrailStampSystem(physics.queries, physics.surfaceQueries, events),
            destruction, debris,
            AnimationSystem(), ParticleSystem(), LoopbackPredictionSystem(),
            AppearanceSystem(events, ItemDatabase().also { ItemSets.load(it, null) }) { assets.loadModel(it) },
            CameraControlSystem { FlyInput() },
            UiMapSystem(),
            UiLayoutSystem(screen = { UiScreenSize(1920, 1080) }),
            pauseMenu,
            UiInputSystem { pointer }.also { it.onPause = pauseMenu::open },
        ).forEach { systems.addSystem(it) }
        systems.start()

        val engine = editorEngine(assets, sceneManager, serializer, events, logger, systems)

        val project = try {
            ProjectManager(engine).createWithShowcase(engine, serializer, "Smoke", dir, NewProjectSettings(physicsBackend = backend))
        } finally {
            appliedBackend = Physics3DFactory.defaultBackend
            Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
        }
        assertTrue(project.isSuccess, project.exceptionOrNull()?.toString())
        assertTrue(File(dir, "Smoke/Scenes/${FeatureShowcase.SCENE_NAME}.scene").exists())
        scene = sceneManager.openScenes.single { it.name == FeatureShowcase.SCENE_NAME }
        sceneManager.switchScene(scene)

        scene.demoObjects().forEach { go -> go.getComponent<Transform>()?.let { start[go.name] = it.pos() } }
        val root = File(dir, "Smoke")
        val paths = AssetPaths().apply { projectRoot = root }
        ModelCpuMeshes.source = CpuMeshSource.forRegistry(AssetRegistry(root), paths)
        events.subscribe<Fractured> { fractured += it }
        events.subscribe<DestructibleDamaged> { damaged += it }
        events.subscribe<WaterEntered> { watersEntered += it.water.name to it.body.name }
        repeat(PLAY_FRAMES) { i -> frame(); sample(i) }
    }

    @AfterAll
    fun cleanup() {
        runCatching { systems.destroy() }
        runCatching { world.destroy() }
        ModelCpuMeshes.source = CpuMeshSource.NONE
        runCatching { dir.deleteRecursively() }
    }

    private fun frame(input: UiInputFrame = UiInputFrame(pointer.pointerX, pointer.pointerY)) {
        pointer = input
        systems.update(DT)
        scene.isRunning = true
    }

    private fun sample(frame: Int) {
        scene.demoObjects().forEach { go ->
            val t = go.getComponent<Transform>() ?: return@forEach
            if (go.getComponent<RigidBody3D>() != null) {
                heights.getOrPut(go.name) { mutableListOf() }.add(t.pos().y)
                rotations.getOrPut(go.name) { mutableListOf() }.add(Vector3f(t.rotation))
            }
        }
        scene.demoObjects().firstNotNullOfOrNull { it.getComponent<Animator>() }
            ?.let { animationTimes.add(it.currentTime) }
        if (frame >= NETCODE_WARMUP_FRAMES) {
            val server = obj(FeatureShowcase.NETCODE_SERVER).requireComponent<Transform>().pos()
            netcodeErrors += obj(FeatureShowcase.NETCODE_PREDICTED).requireComponent<Transform>().pos().distance(server)
            val interpolated = obj(FeatureShowcase.NETCODE_INTERPOLATED).requireComponent<Transform>().pos()
            netcodeLags += interpolated.distance(server)
        }
        if (frame == PARTICLE_SAMPLE_FRAME) {
            area("Particles").forEach { go ->
                go.getComponent<ParticleEmitter>()?.let { particleCounts[go.name] = it.runtime.pool.count }
            }
        }
    }

    @Test
    @Order(0)
    fun Showcase_Backend_PlaysOnTheProjectsBackendWithoutFallingBack() {
        assertEquals(backend, appliedBackend, "opening the project applies its physics backend")
        assertTrue(fallbacks.isEmpty(), "the factory fell back: $fallbacks")
        val expected = if (backend == PhysicsBackend.JOLT) JoltPhysics3D::class else BulletPhysics3D::class
        assertEquals(expected, world::class)
    }

    @Test
    @Order(1)
    fun Showcase_Particles_EveryEmitterHasLiveParticlesAfterHalfASecond() {
        val emitters = area("Particles").filter { it.getComponent<ParticleEmitter>() != null }
        assertEquals(7, emitters.size, "particle emitters: ${emitters.map { it.name }}")
        val dead = emitters.filter { (particleCounts[it.name] ?: 0) == 0 }.map { it.name }
        assertTrue(dead.isEmpty(), "emitters with no live particles 0.5 s into Play: $dead ($particleCounts)")
        val looping = emitters.filter { it.name != "[Particles] Sparks" }
        assertTrue(
            looping.all { it.requireComponent<ParticleEmitter>().runtime.pool.count > 0 },
            "looping emitters stopped",
        )
    }

    @Test
    @Order(2)
    fun Showcase_Physics_DynamicBodiesFallAndSettleWithoutFallingThrough() {
        val bodies = area("Physics").filter { it.getComponent<RigidBody3D>()?.let { b -> b.bodyType == BodyType.Dynamic } == true }
        assertTrue(bodies.size >= 7, "dynamic bodies: ${bodies.map { it.name }}")
        bodies.forEach { go ->
            val body = go.requireComponent<RigidBody3D>()
            assertNotNull(body.rawBody, "${go.name} has no physics body")
            val y = go.requireComponent<Transform>().pos().y
            assertTrue(y > FLOOR_TOP, "${go.name} fell through the floor: y=$y")
        }
        val tower = bodies.filter { it.name.startsWith(FeatureShowcase.SOLVER_TOWER) }
        assertEquals(FeatureShowcase.SOLVER_TOWER_BOXES, tower.size)
        val towerTop = FeatureShowcase.SOLVER_TOWER + (FeatureShowcase.SOLVER_TOWER_BOXES - 1)
        val towerDrift = Vector3f(obj(towerTop).requireComponent<Transform>().pos()).sub(start.getValue(towerTop))
        assertTrue(towerDrift.y > -1.5f && kotlin.math.hypot(towerDrift.x, towerDrift.z) < 0.5f, "the solver tower fell: $towerDrift")
        val stack = bodies.filter { it.name.startsWith("[Physics] Box_") }
        assertEquals(5, stack.size)
        val topStart = start.getValue("[Physics] Box_4").y
        val topNow = obj("[Physics] Box_4").requireComponent<Transform>().pos().y
        assertTrue(topNow < topStart - 0.05f, "the box stack never dropped: $topStart -> $topNow")
        stack.forEach { go ->
            val speed = go.requireComponent<RigidBody3D>().linearVelocity.length()
            assertTrue(speed < SETTLED_SPEED, "${go.name} has not settled: $speed m/s")
        }
        val ball = obj("[Physics] Ball")
        assertTrue(
            ball.requireComponent<Transform>().pos().y < start.getValue("[Physics] Ball").y - 3f,
            "ball never fell",
        )
    }

    @Test
    @Order(2)
    fun Showcase_Physics_RagdollGoesLimpFromTheSavedScene() {
        val ragdoll = obj(FeatureShowcase.RAGDOLL).requireComponent<RagdollComponent>()
        assertTrue(ragdoll.bonesBuilt && ragdoll.boneBodies.isNotEmpty(), "no ragdoll bones were built from the saved scene")
        assertEquals(FeatureShowcase.RAGDOLL_AFTER_SECONDS, ragdoll.ragdollAfterSeconds)
        assertEquals(RagdollState.RAGDOLL, ragdoll.state, "the ragdoll never went limp")
        ragdoll.boneBodies.forEach { (name, body) ->
            assertFalse(body.isKinematic, "bone $name is still kinematic")
            val y = body.getLocation(Vector3f()).y
            assertTrue(y.isFinite() && y > FLOOR_TOP - 0.3f, "bone $name fell through the floor: y=$y")
        }
    }

    @Test
    @Order(2)
    fun Showcase_Nature_PropsFloatInThePoolAtTheirDensity() {
        val surface = obj(FeatureShowcase.POOL).requireComponent<Transform>().pos().y
        val crates = FeatureShowcase.CRATE_DENSITIES.map { (suffix, _) -> FeatureShowcase.crateName(suffix) }
        (crates + FeatureShowcase.BALL + FeatureShowcase.LOG).forEach { name ->
            val ys = heights.getValue(name)
            assertNotNull(obj(name).requireComponent<RigidBody3D>().rawBody, "$name has no physics body")
            assertTrue(ys.min() < start.getValue(name).y - 0.3f, "$name never dropped into the water: ${ys.min()}")
            val y = ys.takeLast(60).average().toFloat()
            assertTrue(y in surface - 0.5f..surface + 0.4f, "$name is not floating at the surface ($surface): y=$y")
            val early = ys.subList(60, 180)
            val late = ys.takeLast(60)
            assertTrue(late.max() - late.min() < 0.5f * (early.max() - early.min()), "$name is not settling: ${early.min()}..${early.max()} then ${late.min()}..${late.max()}")
        }
        val (light, medium, heavy) = crates.map { heights.getValue(it).takeLast(60).average() }
        assertTrue(light > medium && medium > heavy, "crates should ride higher the lighter they are: $light, $medium, $heavy")
    }

    @Test
    @Order(2)
    fun Showcase_Nature_EveryPropLandingInThePoolFiresWaterEntered() {
        val props = FeatureShowcase.CRATE_DENSITIES.map { (suffix, _) -> FeatureShowcase.crateName(suffix) } + FeatureShowcase.BALL + FeatureShowcase.LOG
        props.forEach { name ->
            assertTrue(FeatureShowcase.POOL to name in watersEntered, "$name never entered the pool: $watersEntered")
        }
    }

    @Test
    @Order(3)
    fun Showcase_Joints_HingePendulumAndConeTwistLampSwing() {
        listOf("[Joints] HingePendulum", "[Joints] ConeTwistLamp").forEach { name ->
            assertNotNull(obj(name).getComponent<JointComponent>(), "$name lost its joint")
            val samples = rotations.getValue(name)
            val swing = samples.maxOf { a -> samples.maxOf { b -> a.distance(b) } }
            assertTrue(swing > 20f, "$name barely moved: ${swing} degrees of rotation range")
            val drop = start.getValue(name).y - heights.getValue(name).min()
            assertTrue(drop < 2f, "$name fell off its joint: dropped $drop m")
        }
    }

    @Test
    @Order(3)
    fun Showcase_Joints_SliderBlockDropsToItsLowerLimit() {
        val slider = obj("[Joints] SliderBlock").requireComponent<Transform>().pos()
        val sliderStart = start.getValue("[Joints] SliderBlock")
        assertEquals(sliderStart.y - 2f, slider.y, 0.1f, "slider block should rest at its lower limit")
        assertEquals(sliderStart.x, slider.x, 0.05f, "slider left its rail")
        assertEquals(sliderStart.z, slider.z, 0.05f, "slider left its rail")
    }

    @Test
    @Order(4)
    fun Showcase_Vehicle_CarDropsAndRestsOnItsSuspension() {
        val car = obj("[Vehicle] Car")
        val vehicle = car.requireComponent<VehicleComponent>()
        val y = car.requireComponent<Transform>().pos().y
        assertTrue(y < start.getValue("[Vehicle] Car").y, "car never dropped: y=$y")
        assertTrue(y > 0.3f, "car body sits on (or under) the floor instead of its wheels: y=$y")
        assertEquals(4, vehicle.wheelStates.size)
        assertTrue(vehicle.wheelStates.all { it.grounded }, "not every wheel touches the ground")
        val speed = car.requireComponent<RigidBody3D>().linearVelocity.length()
        assertTrue(speed < SETTLED_SPEED, "car still moving at $speed m/s")
        val last = heights.getValue("[Vehicle] Car").takeLast(30)
        assertTrue(last.max() - last.min() < 0.01f, "car still bouncing over the last half second: $last")
    }

    @Test
    @Order(4)
    fun Showcase_Vehicle_TheComputerDrivenCarGoesRoundItsTrack() {
        val driver = obj(ShowcaseDriver.CAR).requireComponent<VehicleDriverComponent>()
        val place = "${driver.state}, lap ${driver.lap}, ${driver.distance} m"
        assertEquals(VehicleDriverState.DRIVING, driver.state, place)
        assertTrue(driver.lap > 0 || driver.distance > 10f, place)
    }

    @Test
    @Order(5)
    fun Showcase_Animation_CharacterClipTimeAdvancesInPlay() {
        val animator = obj("[Animation] Character").requireComponent<Animator>()
        assertNotNull(animator.currentAnimation, "clip not restored from disk (missing file under Assets?)")
        assertTrue(animator.isPlaying)
        assertEquals(PLAY_FRAMES, animationTimes.size)
        assertTrue(animationTimes.zipWithNext().all { (a, b) -> b > a }, "animation time stalled")
        assertEquals(PLAY_FRAMES * DT, animationTimes.last(), 0.05f)
    }

    @Test
    @Order(30)
    fun Showcase_Destruction_DroppedCratesBreakByStrength() {
        val weak = fractured.singleOrNull { it.target.name == FeatureShowcase.DESTRUCTION_CRATE_WEAK } ?: error("the weak crate did not break: $fractured")
        assertEquals(DestructionMode.SHATTER, weak.mode, "shattered, not removed (no CPU mesh?)")
        assertTrue(weak.pieces >= 4, "into runtime pieces: ${weak.pieces}")
        assertEquals("crate", weak.surface)
        listOf(FeatureShowcase.DESTRUCTION_CRATE_MEDIUM, FeatureShowcase.DESTRUCTION_CRATE_STRONG).forEach { name ->
            assertTrue(fractured.none { it.target.name == name }, "$name holds")
            assertFalse(obj(name).requireComponent<DestructibleComponent>().broken)
        }
        assertTrue(damaged.any { it.target.name == FeatureShowcase.DESTRUCTION_CRATE_MEDIUM }, "the medium crate cracked")
        assertTrue(damaged.none { it.target.name == FeatureShowcase.DESTRUCTION_CRATE_STRONG }, "the strong crate took nothing")
    }

    @Test
    @Order(31)
    fun Showcase_Destruction_TheBarrelExplodes() {
        val barrel = obj(FeatureShowcase.DESTRUCTION_BARREL)
        val center = barrel.requireComponent<Transform>().pos()
        val strong = obj(FeatureShowcase.DESTRUCTION_CRATE_STRONG)
        val before = strong.requireComponent<Transform>().pos()
        val radius = FeatureShowcase.BARREL_EXPLOSION_RADIUS
        assertTrue(before.distance(center) < radius, "the strong crate is inside the blast: ${before.distance(center)} m")
        assertTrue(
            obj(FeatureShowcase.DESTRUCTION_CRATE_MEDIUM).requireComponent<Transform>().pos().distance(center) > radius,
            "the medium crate is not",
        )
        val damagedBefore = damaged.size

        assertTrue(destruction.breakNow(barrel, center))
        repeat(30) { frame() }

        assertEquals(DestructionMode.REMOVE, fractured.single { it.target.name == FeatureShowcase.DESTRUCTION_BARREL }.mode)
        assertTrue(scene.demoObjects().none { it.name == FeatureShowcase.DESTRUCTION_BARREL }, "the barrel is gone")
        val hits = damaged.drop(damagedBefore)
        val onStrong = hits.filter { it.target === strong }
        assertTrue(onStrong.isNotEmpty() && onStrong.all { it.type == "explosion" }, "the blast dents the strong crate: $hits")
        assertTrue(fractured.none { it.target === strong }, "and does not break it")
        assertTrue(hits.none { it.target.name == FeatureShowcase.DESTRUCTION_CRATE_MEDIUM }, "the medium crate is out of reach")
        val after = strong.requireComponent<Transform>().pos()
        val pushed = Vector3f(after).sub(before).also { it.y = 0f }
        val away = Vector3f(before).sub(center).also { it.y = 0f }.normalize()
        assertTrue(pushed.dot(away) > 0.3f, "thrown away from the barrel: moved $pushed")
    }

    @Test
    @Order(32)
    fun Showcase_Destruction_EveryPropBreaks() {
        val names = listOf(FeatureShowcase.DESTRUCTION_CRATE_MEDIUM, FeatureShowcase.DESTRUCTION_CRATE_STRONG, FeatureShowcase.DESTRUCTION_GLASS,
            FeatureShowcase.DESTRUCTION_STATUE) +
            (1..FeatureShowcase.DESTRUCTION_FENCE_PANELS).map { "${FeatureShowcase.DESTRUCTION_FENCE_PREFIX}$it" }
        names.map(::obj).forEach { prop ->
            val at = prop.requireComponent<Transform>().pos()
            assertTrue(destruction.breakNow(prop, at), "${prop.name} accepts the break")
        }
        repeat(30) { frame() }
        names.forEach { name ->
            val e = fractured.singleOrNull { it.target.name == name } ?: error("$name did not break: ${fractured.map { it.target.name }}")
            assertEquals(DestructionMode.SHATTER, e.mode, name)
            assertTrue(e.pieces >= 2, "$name: ${e.pieces} pieces")
        }
        val statue = fractured.single { it.target.name == FeatureShowcase.DESTRUCTION_STATUE }
        assertTrue(statue.pieces >= 4, "the statue is cut into at least 4 pieces: ${statue.pieces} (seed ${statue.seed})")
        assertTrue(scene.demoObjects().any { it.name.startsWith(FeatureShowcase.DESTRUCTION_STATUE) && it.name.endsWith("(remains)") },
            "the statue's base stays: ${scene.demoObjects().map { it.name }.filter { it.startsWith("[Destruction]") }}")
    }

    @Test
    @Order(5)
    fun Showcase_Gameplay_WalkerStandsOnItsCharacterBody() {
        val walker = obj(FeatureShowcase.WALKER)
        val body = walker.getComponent<CharacterBody3D>() ?: error("the Walker lost its character body on save/load")
        assertNull(walker.getComponent<RigidBody3D>(), "no rigid body beside the character body")
        assertNotNull(body.rawCharacter, "the physics world holds the Walker's character")
        val feet = body.getWorldPosition()
        val spawn = start.getValue(FeatureShowcase.WALKER)
        assertEquals(0f, feet.y, 0.06f, "on the floor, not through it: $feet")
        assertEquals(spawn.x, feet.x, 0.05f, "stood still")
        assertEquals(spawn.z, feet.z, 0.05f, "stood still")
        assertEquals(InputSource.NONE, walker.requireComponent<InputStateComponent>().source)
    }

    @Test
    @Order(5)
    fun Showcase_Netcode_PredictionStaysOnTheServerWhileTheRemoteCopyLags() {
        val demo = obj("[Netcode] Session").requireComponent<LoopbackPredictionComponent>()
        assertNotNull(demo.session, "no session in Play (model '${demo.modelId}' not registered?)")
        val session = demo.session.orFail()
        assertEquals(FeatureShowcase.NETCODE_LATENCY_MS, session.latencyMs)
        val server = obj(FeatureShowcase.NETCODE_SERVER).requireComponent<Transform>().pos()
        assertTrue(server.distance(start.getValue(FeatureShowcase.NETCODE_SERVER)) > 0.5f, "server skater did not move: $server")
        assertEquals(0, session.predicting.predictor.orFail().correctionCount)
        assertTrue(netcodeErrors.max() < 1f, "prediction off the server by ${netcodeErrors.max()} m")
        assertTrue(netcodeLags.average() > 0.3f, "interpolated copy does not lag: ${netcodeLags.average()} m")
    }

    @Test
    @Order(6)
    fun Showcase_Audio_EmitterStreamsThroughTheDevice_WithItsGainFollowingTheListener() {
        val sources = area("Audio").filter { it.getComponent<AudioComponent>() != null }
        assertEquals(listOf("[Audio] Emitter3D"), sources.map { it.name })
        val go = sources.single()
        val audio = go.requireComponent<AudioComponent>()
        val clip = File(audio.soundFilePath)
        assertTrue(clip.isFile && clip.length() > 44, "${go.name} clip missing on disk: $clip")
        assertTrue(audio.isPlaying, "playOnAwake did not start the emitter")

        val at = go.requireComponent<Transform>().worldMatrix.getTranslation(Vector3f())
        val source = al.playing.singleOrNull { it.position.distance(at) < 1e-4f }
            ?: error("no playing device source at the emitter $at: ${al.playing.map { it.position }}")
        assertFalse(source.relative, "a 3D emitter is positional")
        assertTrue(al.uploads.isNotEmpty() && al.uploads.none { it.stereo }, "the MP3 streams downmixed to mono")
        fun expected() = audio.volume * SpatialAudio.attenuation(
            audio.attenuationModel, source.position.distance(al.listenerPosition), audio.minDistance, audio.maxDistance, audio.rolloff,
        )
        val camera = obj("Camera").requireComponent<Transform>()
        assertEquals(camera.worldMatrix.getTranslation(Vector3f()), al.listenerPosition, "the listener is the camera")
        assertEquals(expected(), source.gain, 1e-5f, "gain from the overview")

        val home = Vector3f(camera.translation)
        try {
            val gains = listOf(12f, 3f, 0.5f).map { d ->
                camera.translation.set(at).add(0f, 0f, d)
                repeat(2) { al.playQueued(source.id); frame() }
                assertEquals(expected(), source.gain, 1e-5f, "gain at $d m")
                source.gain
            }
            assertTrue(gains.zipWithNext().all { (a, b) -> b > a }, "closer is louder: $gains")
            assertEquals(audio.volume, gains.last(), 1e-5f, "inside the min distance: the full volume")
            assertTrue(source.isPlaying, "still streaming")
        } finally {
            camera.translation.set(home)
            frame()
        }
        assertTrue(al.sources.values.all { it.gain in 0f..1f }, "gains: ${al.sources.values.map { it.gain }}")
    }

    @Test
    @Order(7)
    fun Showcase_UiLegend_EveryButtonIsBoundAndFliesTheCameraToItsArea() {
        val canvas = overlay()
        val scale = canvas.requireComponent<UICanvasComponent>().scale
        val focus = obj("Camera").requireComponent<CameraFocusComponent>()
        val camera = obj("Camera").requireComponent<Transform>()
        val zoneOf = ShowcaseLayout.ZONES.associateBy(FeatureShowcase::zoneFocusKey) +
            ShowcaseLayout.PLACEMENTS.associate { it.area to it.zone }
        (zoneOf.keys + FeatureShowcase.OVERVIEW).forEach { key ->
            zoneOf[key]?.let { showOnlyLegendZone(canvas, it) }
            frame()
            val button = canvas.getAllChildren().single { it.name == FeatureShowcase.focusButtonName(key) }
            assertNotNull(
                button.requireComponent<UIButtonComponent>().onClick,
                "${button.name} is not bound to a camera target",
            )
            val target = focus.targets.single { it.buttonName == button.name }
            val rect = button.requireComponent<UIElementComponent>().rect
            val x = (rect.x + rect.w / 2f) * scale
            val y = (rect.y + rect.h / 2f) * scale
            frame(UiInputFrame(x, y))
            frame(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
            frame(UiInputFrame(x, y, pointerDown = false, pointerReleased = true))
            repeat(FOCUS_FRAMES) { frame() }
            assertTrue(camera.translation.distance(target.position) < 0.05f,
                "after clicking ${button.name} the camera is at ${camera.translation}, expected ${target.position}")
        }
    }

    @Test
    @Order(8)
    fun Showcase_PauseMenu_EscFreezesThePlayingSceneAndResumes() {
        val animator = obj("[Animation] Character").requireComponent<Animator>()
        val emitter = area("Particles").first { it.getComponent<ParticleEmitter>()?.runtime?.pool?.count ?: 0 > 0 }
            .requireComponent<ParticleEmitter>()
        val pendulum = obj("[Joints] HingePendulum").requireComponent<Transform>()

        frame(UiInputFrame(cancel = true, pause = true))
        assertTrue(pauseMenu.isOpen, "Esc did not open the pause menu")
        assertTrue(systems.paused)
        val time = animator.currentTime
        val particles = emitter.runtime.pool.count
        val swing = Vector3f(pendulum.rotation)
        repeat(60) { frame() }
        assertEquals(time, animator.currentTime, "animation advanced while paused")
        assertEquals(particles, emitter.runtime.pool.count, "particles changed while paused")
        assertEquals(swing, pendulum.rotation, "physics moved while paused")

        frame(UiInputFrame(cancel = true, pause = true))
        assertTrue(!pauseMenu.isOpen && !systems.paused, "Esc did not resume")
        repeat(10) { frame() }
        assertEquals(time + 10 * DT, animator.currentTime, 1e-3f, "animation did not continue from where it paused")
    }

    @Test
    @Order(10)
    fun Showcase_Map_ShowsTheCameraLive_AndOpensAndClosesTheFullMap() {
        val camera = obj("Camera").requireComponent<Transform>()
        val canvas = overlay()
        val minimap = canvas.getAllChildren().single { it.name == FeatureShowcase.MINIMAP }
        frame()
        val mini = minimap.rect()
        val youMini = minimap.children.single { it.name == "You" }.rect()
        assertEquals(mini.centerX, youMini.centerX, 0.5f, "the minimap is centred on the camera")
        assertEquals(mini.centerY, youMini.centerY, 0.5f)

        val mapCanvas = obj(FeatureShowcase.MAP_CANVAS).requireComponent<UICanvasComponent>()
        assertTrue(!mapCanvas.visible)
        click(canvas, FeatureShowcase.MAP_BUTTON)
        assertTrue(mapCanvas.visible, "the Map button did not open the full map")
        val full = obj(FeatureShowcase.MAP_CANVAS).children.single { it.name == "FullMap" }
        repeat(2) { frame() }
        val rect = full.rect()
        val t = MapTransform(FeatureShowcase.MAP_WORLD, rect.w, rect.h)
        val you = full.children.single { it.name == "You" }.rect()
        assertEquals(rect.x + t.toMapX(camera.translation.x), you.centerX, 0.5f)
        assertEquals(rect.y + t.toMapY(camera.translation.z), you.centerY, 0.5f)
        assertMapNamesApart(full)

        frame(UiInputFrame(cancel = true, pause = true))
        assertTrue(!mapCanvas.visible, "Esc did not close the full map")
        assertTrue(!pauseMenu.isOpen, "Esc closed the map, it must not also open the pause menu")
    }

    private fun assertMapNamesApart(map: GameObject) {
        val tables = listOf("", "_fr").map { locale ->
            Properties().apply { File("assets/Data/strings/game/showcase$locale.properties").reader().use(::load) }
        }
        val names = FeatureShowcase.AREAS.map { area ->
            val at = map.children.single { it.name == FeatureShowcase.mapLabelName(area) }.rect()
            val longest = tables.maxOf { it.getProperty("showcase.map.${area.key}").length }
            val width = longest * FeatureShowcase.MAP_LABEL_FONT * 0.5f
            area.key to UiRectF(at.centerX - width / 2f, at.y, width, at.h)
        }
        val pads = FeatureShowcase.AREAS.map { area ->
            area.key to map.children.single { it.name == "Area_${area.key}" }.rect()
        }
        fun UiRectF.meets(o: UiRectF) = x < o.right - 1f && o.x < right - 1f && y < o.bottom - 1f && o.y < bottom - 1f
        val clashes = names.flatMapIndexed { i, (key, name) ->
            val onPads = pads.filter { it.second.meets(name) }.map { "$key on pad ${it.first}" }
            onPads + names.drop(i + 1).filter { it.second.meets(name) }.map { "$key on ${it.first}" }
        }
        assertEquals(emptyList<String>(), clashes, "map names that cover a pad or another name")
        val frame = map.rect()
        assertTrue(names.all { (_, r) -> r.x >= frame.x && r.right <= frame.right && r.bottom <= frame.bottom })
    }

    @Test
    @Order(11)
    fun Showcase_Wind_CycleButtonStepsTheSceneWind() {
        val env = scene.requireComponent<EnvironmentComponent>()
        val canvas = overlay()
        val seen = mutableListOf(WindCycle.stepOf(env))
        repeat(WindCycle.Step.entries.size) {
            click(canvas, FeatureShowcase.WIND_TOGGLE_BUTTON)
            seen += WindCycle.stepOf(env)
        }
        assertEquals(WindCycle.Step.entries.toSet(), seen.toSet(), "steps seen: $seen")
        assertEquals(seen.first(), seen.last(), "a full cycle comes back to the start")
    }

    @Test
    @Order(2)
    fun Showcase_City_HoldsTheGeneratedCityPrefabAndShowsItsAttribution() {
        val city = obj(FeatureShowcase.CITY)
        val instance = city.getComponent<PrefabInstance>()
        assertNotNull(instance, "the city is not a prefab instance")
        val prefabs = File(dir, "Smoke/Assets/Prefabs").listFiles().orEmpty().filter { it.extension == "prefab" }.map { it.name }
        assertTrue(prefabs.any { it != File(FeatureShowcase.PREFAB_FILE).name }, "no generated city prefab in the project: $prefabs")
        assertTrue(instance.orFail().prefabId.isNotBlank())
        val parts = city.getAllChildren()
        assertTrue(parts.count { it.getComponent<RenderComponent>() != null } >= 2, "the city has no render parts")
        val bodies = parts.mapNotNull { it.getComponent<RigidBody3D>() }
        assertTrue(bodies.isNotEmpty() && bodies.all { it.bodyType == BodyType.Static }, "the city defines no static colliders")
        assertTrue(bodies.all { it.rawBody != null }, "city colliders missing from the physics world: " +
            parts.filter { it.getComponent<RigidBody3D>()?.rawBody == null && it.getComponent<RigidBody3D>() != null }.map { it.name })
        val cityParts = parts.toSet() + city
        val centre = FeatureShowcase.CITY_CENTER
        val hits = (-20..20).flatMap { i -> (-20..20).mapNotNull { k ->
            val from = Vector3f(centre).add(i * 6f, 60f, k * 6f)
            physics.groundQueries.raycast(from, Vector3f(from).sub(0f, 70f, 0f), ALL_LAYERS, null)?.takeIf { it.gameObject in cityParts }
        } }
        assertTrue(hits.size > 1000, "rays over the city miss it: ${hits.size}")
        assertTrue(hits.any { it.point.y > 10f }, "the city's colliders are flat: ${hits.maxOf { it.point.y }}")
        val t = city.requireComponent<Transform>()
        assertEquals(FeatureShowcase.CITY_SCALE, t.scale.x, 1e-6f)
        assertEquals(centre.x, t.translation.x, 1e-4f)
        assertEquals(centre.z, t.translation.z, 1e-4f)
        assertEquals(FeatureShowcase.CITY_Y, t.translation.y, 1e-4f, "the city's ground stands above the outskirts' top")
        assertNotNull(obj(FeatureShowcase.CITY_OUTSKIRTS).getComponent<RigidBody3D>())
        val generator = CityGenerator(File(dir, "Smoke"), serializer)
        val snapshots = File(dir, "Smoke/Assets/Data").listFiles().orEmpty().filter(CityGenerator::isSnapshot)
        assertEquals(1, snapshots.size, "one city snapshot: $snapshots")
        assertEquals(
            FeatureShowcase.CITY_LAYER_STEP.toDouble(),
            generator.lastOptions(snapshots.single()).orFail().layerStep,
            1e-6,
        )

        val label = overlay().getAllChildren().single { it.name == FeatureShowcase.CITY_ATTRIBUTION }
        val text = label.requireComponent<UITextComponent>()
        assertEquals("showcase.city.attribution", text.key)
        assertEquals(listOf(OsmSamples.BARCELONA_MACBA.name, CityGenerator.ATTRIBUTION), text.args)
        assertTrue(label.requireComponent<UIElementComponent>().visible)
    }

    private fun overlay() = scene.demoObjects().single {
        it.name == FeatureShowcase.OVERLAY_CANVAS && it.getComponent<UICanvasComponent>() != null &&
            !UiFactory.isScreen(it)
    }

    private fun GameObject.rect() = requireComponent<UIElementComponent>().rect

    private fun click(canvas: GameObject, name: String) {
        val scale = canvas.requireComponent<UICanvasComponent>().scale
        val rect = canvas.getAllChildren().single { it.name == name }.rect()
        val x = (rect.x + rect.w / 2f) * scale
        val y = (rect.y + rect.h / 2f) * scale
        frame(UiInputFrame(x, y))
        frame(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
        frame(UiInputFrame(x, y, pointerDown = false, pointerReleased = true))
    }

    @Test
    @Order(2)
    fun Showcase_City_IsReachableOnFootFromTheCityPad() {
        val pad = FeatureShowcase.AREAS.single { it.key == "city" }.center
        val strip = FeatureShowcase.FLOOR_FAR_EDGE + 1f
        val causeway = FeatureShowcase.CITY_CAUSEWAY_X
        val street = FeatureShowcase.CITY_CENTER.z + FeatureShowcase.CITY_HALF_DEPTH - 10f
        val route = listOf(Vector3f(pad.x, 0f, pad.z), Vector3f(pad.x, 0f, strip), Vector3f(causeway, 0f, strip), Vector3f(causeway, 0f, street))
        route.zipWithNext().forEach { (a, b) ->
            val steps = (a.distance(b) / 0.5f).toInt()
            for (i in 0..steps) {
                val p = Vector3f(a).lerp(b, i / steps.toFloat())
                val from = Vector3f(p.x, 3f, p.z)
                val under = physics.groundQueries.raycast(from, Vector3f(from).sub(0f, 4f, 0f), ALL_LAYERS, null)
                assertNotNull(under, "no ground under (${p.x}, ${p.z}) on the way to the city")
                assertEquals(
                    0f,
                    under.orFail().point.y,
                    0.15f,
                    "the ground at (${p.x}, ${p.z}) is not walkable (${under.gameObject?.name})",
                )
            }
            for (y in listOf(0.5f, 1.7f)) {
                val blocked = physics.groundQueries.raycast(Vector3f(a.x, y, a.z), Vector3f(b.x, y, b.z), ALL_LAYERS, null)
                assertNull(blocked, "${blocked?.gameObject?.name} blocks the walk from $a to $b at ${blocked?.point}")
            }
        }
    }

    @Test
    @Order(12)
    fun Showcase_Terrain_StreamsRocksAndABallLandsOnTheMound() {
        val terrain = obj(FeatureShowcase.TERRAIN).requireComponent<TerrainComponent>()
        val runtime = terrain.runtime
        assertTrue(runtime.streamed, "the showcase terrain streams")
        assertEquals(4, runtime.chunks.size, "resident chunks")
        val rest = obj(FeatureShowcase.TERRAIN_BALL).requireComponent<Transform>().pos()
        val terrainAt = start.getValue(FeatureShowcase.TERRAIN)
        val away = Vector3f(rest).sub(terrainAt).setComponent(1, 0f).length()
        assertTrue(away < 4f * FeatureShowcase.TERRAIN_SIZE && rest.y > -1f, "the ball rolled away to $rest ($away m from the terrain)")
        assertTrue(physics.terrainColliderBodyCount > 0, "no heightfield collider streamed around the ball")
        val rockRule = terrain.biomes.single().scatter.indexOfFirst { it.material == EngineDefaults.Materials.ROCK }
        val rocks = runtime.chunks.sumOf { c -> c.scatter.count { it.rule == rockRule } }
        assertTrue(rocks > 0, "no grey rocks scattered")

        val ball = start.getValue(FeatureShowcase.TERRAIN_BALL)
        val origin = start.getValue(FeatureShowcase.TERRAIN)
        val ground = runtime.heightField.orFail().heightAt(ball.x - origin.x, ball.z - origin.z) + origin.y
        assertTrue(ground > 0.8f, "the mound under the ball is only $ground m high")
        val landing = heights.getValue(FeatureShowcase.TERRAIN_BALL).take((0.9f / DT).toInt()).min()
        assertTrue(landing > ground + 0.3f - 0.2f, "the ball went through the terrain: lowest y $landing, ground $ground")
    }

    @Test
    @Order(13)
    fun Showcase_Animation_EachTraversalStatePlaysItsOwnClip() {
        val states = MixamoParkourClips.SPECS.filter { it.state != null }
        val own = MixamoParkourClips.OWN_STATE_CLIPS
        val ladderClipWithIk = setOf(TraversalState.POLE.name, TraversalComponent.POLE_SLIDE)
        val ownClip = TraversalComponent.DEFAULT_ANIMATIONS.keys - ladderClipWithIk
        assertEquals(ownClip, states.map { it.state }.toSet() + own.keys, "every state but the pole's has its own clip")
        val walker = obj(FeatureShowcase.WALKER)
        val requests = walker.requireComponent<TraversalComponent>().animations
        val clips = walker.requireComponent<Animator>().animations.map { it.path.replace('\\', '/') }
        fun assertWalkerPlays(file: String, state: String) {
            val request = requests.getValue(state)
            val found = clips.find { File(it).nameWithoutExtension.contains(request, ignoreCase = true) }
            assertTrue(found != null && found.endsWith(file), "the Walker plays $file for $state: $found")
        }
        for ((state, clip) in FeatureShowcase.PARKOUR_STATE_CLIPS) {
            val animator = obj(FeatureShowcase.PARKOUR_STATE_PREFIX + state).requireComponent<Animator>()
            val path = animator.currentAnimation.orFail().path.replace('\\', '/')
            assertTrue(path.endsWith(clip.substringAfter(':')), "$state: $path")
        }
        states.forEach { assertWalkerPlays(it.file, it.state.orFail()) }
        own.forEach { (state, clip) -> assertWalkerPlays(File(clip).name, state) }
        val ladder = states.single { it.state == TraversalState.LADDER.name }
        ladderClipWithIk.forEach { assertWalkerPlays(ladder.file, it) }
    }

    @Test
    @Order(17)
    fun Showcase_Terrain_IslandKeepsItsRampPadAndRerollsDeterministically() {
        val island = obj(FeatureShowcase.ISLAND).requireComponent<TerrainComponent>()
        assertEquals(96f, island.effectiveSize())
        assertEquals(3, island.biomes.size, "biomes: ${island.biomes.map { it.name }}")
        assertFalse(island.runtime.streamed, "the island keeps every chunk resident")
        val origin = start.getValue(FeatureShowcase.ISLAND)
        assertTrue(origin.z + 48f < FeatureShowcase.FLOOR_CENTER.z - FeatureShowcase.FLOOR_HALF.z, "the island overlaps the floor: $origin")

        fun heightAt(x: Float, z: Float) = island.runtime.heightField.orFail().heightAt(x, z)
        val padX = FeatureShowcase.ISLAND_PAD_X
        val padZ = FeatureShowcase.ISLAND_PAD_Z
        assertEquals(FeatureShowcase.ISLAND_PAD_HEIGHT, heightAt(padX, padZ), 0.05f, "pad height")

        val ramp = obj(FeatureShowcase.ISLAND_RAMP).requireComponent<Transform>().pos().sub(origin)
        assertTrue(kotlin.math.abs(ramp.x - padX) < 4f && kotlin.math.abs(ramp.z - padZ) < 6f, "the ramp is off its pad: $ramp")
        assertEquals(FeatureShowcase.ISLAND_PAD_HEIGHT, heightAt(ramp.x, ramp.z), 0.05f, "ground under the ramp")
        assertTrue(ramp.y >= FeatureShowcase.ISLAND_PAD_HEIGHT - 0.01f, "the ramp sinks into its pad: $ramp")

        val probes = listOf(0f to 0f, 12f to -14f, -6f to -20f, 20f to 6f)
        val before = probes.map { (x, z) -> heightAt(x, z) }
        fun rebuild() = repeat(30) { frame() } // past the 0.25 s rebuild debounce
        assertEquals(FeatureShowcase.REROLL_BUTTON, island.rerollButton)
        val offset = island.seedOffset
        click(overlay(), FeatureShowcase.REROLL_BUTTON)
        assertEquals(offset + 1, island.seedOffset, "the Reroll button did not reroll the island")
        rebuild()
        val rerolled = probes.map { (x, z) -> heightAt(x, z) }
        assertTrue(rerolled.zip(before).any { (a, b) -> kotlin.math.abs(a - b) > 0.05f }, "reroll kept the ground: $before")
        assertEquals(FeatureShowcase.ISLAND_PAD_HEIGHT, heightAt(padX, padZ), 0.05f, "pad height after reroll")
        island.seedOffset--
        rebuild()
        assertEquals(before, probes.map { (x, z) -> heightAt(x, z) }, "the same seed must give the same island")
    }

    @Test
    @Order(18)
    fun Showcase_Surfaces_EveryGroundResolvesToItsSurface_AndTheSkaterWaitsBesideItsBoard() {
        val pad = FeatureShowcase.AREAS.single { it.key == "surfaces" }.center
        fun surfaceUnder(x: Float, z: Float): Pair<String, Float> {
            val from = Vector3f(pad).add(x, 3f, z)
            val hit = physics.groundQueries.raycast(from, Vector3f(from).sub(0f, 4f, 0f), ALL_LAYERS, null) ?: error("nothing under ($x, $z)")
            return synchronized(physics.surfaceQueries) { physics.surfaceQueries.surfaceOf(hit).id } to hit.point.y
        }
        val patchZ = FeatureShowcase.SURFACE_FAR_Z + FeatureShowcase.SURFACE_PATCH_SIZE / 2f
        assertEquals("sand", surfaceUnder(FeatureShowcase.SAND_PIT_X, patchZ).first)
        assertEquals("ice", surfaceUnder(FeatureShowcase.ICE_PATCH_X, patchZ).first, "the sheen over the ice has no collider")
        val slopeZ = FeatureShowcase.SURFACE_FAR_Z + FeatureShowcase.SNOW_SLOPE_SIZE / 2f
        val (ridge, ridgeY) = surfaceUnder(FeatureShowcase.SNOW_SLOPE_X, slopeZ + FeatureShowcase.SNOW_RIDGE_Z)
        assertEquals("snow", ridge)
        assertEquals(FeatureShowcase.SURFACE_LIFT + FeatureShowcase.SNOW_RIDGE_HEIGHT, ridgeY, 0.05f, "the ridge")
        val (foot, footY) = surfaceUnder(FeatureShowcase.SNOW_SLOPE_X, slopeZ - 4f)
        assertEquals("snow", foot)
        assertTrue(footY < FeatureShowcase.SURFACE_LIFT + 0.1f, "the slope runs down to the ground toward -Z: $footY")

        FeatureShowcase.SURFACE_LANES.forEachIndexed { i, id ->
            val x = FeatureShowcase.SURFACE_LANES_X + (i + 0.3f) * FeatureShowcase.SURFACE_LANE_WIDTH
            assertEquals(id, surfaceUnder(x, -4f).first, FeatureShowcase.surfaceLane(id))
        }
        assertEquals(PrefabsGenerator.GRINDABLE_TAG, obj(FeatureShowcase.COPING_LEDGE).tag, "the board can lock onto the coping")
        val coping = obj(FeatureShowcase.COPING_LEDGE).requireComponent<Transform>().pos().sub(pad)
        assertEquals("coping", surfaceUnder(coping.x, coping.z).first)
        val startX = FeatureShowcase.SURFACE_LANES_X + FeatureShowcase.SURFACE_LANES.size * FeatureShowcase.SURFACE_LANE_WIDTH / 2f
        assertEquals("concrete", surfaceUnder(startX, FeatureShowcase.SURFACE_START_Z).first, "the start line is the floor")

        val skater = obj(FeatureShowcase.SURFACES_SKATER)
        val board = obj(FeatureShowcase.SURFACES_BOARD)
        assertEquals(FeatureShowcase.SURFACES_BOARD, skater.requireComponent<MountRiderComponent>().mountTargetName)
        assertEquals(
            InputSource.NONE,
            skater.requireComponent<InputStateComponent>().source,
            "waits for Local, like the Walker",
        )
        listOf(skater, board).forEach { go ->
            assertEquals(BodyType.Dynamic, go.requireComponent<RigidBody3D>().bodyType)
            val y = go.requireComponent<Transform>().pos().y
            assertTrue(y > FLOOR_TOP - 0.05f && y < 1f, "${go.name} is not resting on the floor: y=$y")
        }
        val skaterAt = skater.requireComponent<Transform>().pos()
        assertTrue(skaterAt.distance(board.requireComponent<Transform>().pos()) < skater.requireComponent<MountRiderComponent>().range,
            "the board is within mount range")
        assertEquals(
            FeatureShowcase.SURFACES_SKATER,
            obj(FeatureShowcase.SURFACES_CAMERA).requireComponent<FollowCameraComponent>().targetName,
        )
        val cycle = obj(FeatureShowcase.CAMERA_CYCLE).requireComponent<CameraCycleComponent>()
        assertTrue(FeatureShowcase.SURFACES_CAMERA in cycle.cameraNames)
    }

    @Test
    @Order(18)
    fun Showcase_Surfaces_SledsLeaveTrailsOnTheSnowMeshThatAsksOnly() {
        val pad = FeatureShowcase.AREAS.single { it.key == "surfaces" }.center
        val z = pad.z + ShowcaseSnowMeshes.MIDDLE_Z
        fun grooves(meshX: Float) = listOf(-ShowcaseSnowMeshes.SLED_X, ShowcaseSnowMeshes.SLED_X).map { sledX ->
            (-10..10).maxOf { scene.meshTrails.store.depthAt(pad.x + meshX + sledX + it * 0.05f, z) }
        }
        val meshes = listOf(ShowcaseSnowMeshes.WITH_TRAILS, ShowcaseSnowMeshes.WITHOUT_TRAILS)
        meshes.flatMap { mesh -> List(2) { ShowcaseSnowMeshes.sledName(mesh, it) } }.forEach { sled ->
            assertTrue(obj(sled).requireComponent<Transform>().pos().z > z + 1f, "$sled slid to the foot")
        }
        val pressed = grooves(ShowcaseSnowMeshes.WITH_TRAILS_X)
        assertTrue(pressed.all { it > 0.03f }, "grooves of both sleds: $pressed")
        assertEquals(listOf(0f, 0f), grooves(ShowcaseSnowMeshes.WITHOUT_TRAILS_X))
    }

    @Test
    @Order(19)
    fun Showcase_Surfaces_TheSkatersProbeReadsEachGround_OnFootAndOnTheBoard() {
        val pad = FeatureShowcase.AREAS.single { it.key == "surfaces" }.center
        val skater = obj(FeatureShowcase.SURFACES_SKATER)
        val boardObject = obj(FeatureShowcase.SURFACES_BOARD)
        val character = SkateCharacter.of(skater) ?: error("the Surfaces skater has no skate components")
        val probe = SkateSurfaceSystem(physics.groundQueries, physics.surfaceQueries).also { it.init(scene) }
        val patchZ = FeatureShowcase.SURFACE_FAR_Z + FeatureShowcase.SURFACE_PATCH_SIZE / 2f
        val slopeZ = FeatureShowcase.SURFACE_FAR_Z + FeatureShowcase.SNOW_SLOPE_SIZE / 2f + FeatureShowcase.SNOW_RIDGE_Z
        val ridgeY = FeatureShowcase.SURFACE_LIFT + FeatureShowcase.SNOW_RIDGE_HEIGHT
        val grounds = listOf(
            Triple(FeatureShowcase.SAND_PIT_X, patchZ, FeatureShowcase.SURFACE_LIFT) to "sand",
            Triple(FeatureShowcase.ICE_PATCH_X, patchZ, FeatureShowcase.SURFACE_LIFT) to "ice",
            Triple(FeatureShowcase.SNOW_SLOPE_X, slopeZ, ridgeY) to "snow",
        ) + FeatureShowcase.SURFACE_LANES.mapIndexed { i, id ->
            Triple(FeatureShowcase.SURFACE_LANES_X + (i + 0.5f) * FeatureShowcase.SURFACE_LANE_WIDTH, -4f, FeatureShowcase.SURFACE_LIFT) to id
        }
        val feetAt = Vector3f(skater.requireComponent<Transform>().translation)
        val boardAt = Vector3f(boardObject.requireComponent<Transform>().translation)
        try {
            grounds.forEach { (p, id) ->
                listOf(0f, 0.3f).forEach { dx ->
                    skater.setWorldPose(Vector3f(pad).add(p.first + dx, p.third, p.second), skater.worldRotation)
                    probe.update(DT)
                }
                assertEquals(id, character.skate.groundSurface?.id, "on foot at $p")
            }
            assertEquals(FeatureShowcase.SURFACES_BOARD, character.rider.mountTargetName)
            character.mounted = true
            grounds.reversed().forEach { (p, id) ->
                listOf(0f, 0.3f).forEach { dx ->
                    val at = Vector3f(pad).add(p.first + dx, p.third + 0.06f, p.second)
                    boardObject.setWorldPose(at, boardObject.worldRotation)
                    probe.update(DT)
                }
                assertEquals(id, character.skate.groundSurface?.id, "on the board at $p")
            }
        } finally {
            character.mounted = false
            skater.requireComponent<Transform>().translation.set(feetAt)
            boardObject.requireComponent<Transform>().translation.set(boardAt)
        }
    }
}
