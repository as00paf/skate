package com.pafoid.skate.templates.showcase

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.OsmSamples
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.animation.graph.Blend1DDef
import com.pafoid.skate.engine.animation.graph.animationControllerFromJson
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshSource
import com.pafoid.skate.engine.assets.cpumesh.ModelCpuMeshes
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.defaults.clips.MixamoParkourClips
import com.pafoid.skate.engine.assets.defaults.clips.MixamoSwimClips
import com.pafoid.skate.engine.assets.defaults.clips.ParkourClips
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.ReverbPreset
import com.pafoid.skate.engine.audio.SpatialAudio
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AppearanceComponent
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.AudioListener
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.HeldWeaponComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.InputContextComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.NonPickable
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ReverbZone
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataTypes
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.TakeControlComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPickupComponent
import com.pafoid.skate.engine.ecs.components.WeaponPoseComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.systems.APPEARANCE_PREFIX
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
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.environment.WindCycle
import com.pafoid.skate.engine.events.DestructibleDamaged
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.gameplay.weapons.ImpactEffects
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.engine.net.LoopbackPredictionSystem
import com.pafoid.skate.engine.net.NetworkIdentity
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
import com.pafoid.skate.engine.render.marks.HoleTexture
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.render.post.PostProcessResolver
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.ui.CurrencyWidget
import com.pafoid.skate.engine.ui.MapTransform
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.QuestJournalWidget
import com.pafoid.skate.engine.ui.QuestTrackerWidget
import com.pafoid.skate.engine.ui.ShopWidget
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIListComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiInputFrame
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiMapSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.WeaponSamples
import com.pafoid.skate.templates.createWithShowcase
import com.pafoid.skate.templates.editorEngine
import com.pafoid.skate.templates.pathEchoAssets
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

private const val DT = 1f / 60f
private const val PLAY_FRAMES = 300 // 5 s
private const val PARTICLE_SAMPLE_FRAME = 30 // 0.5 s
private const val NETCODE_WARMUP_FRAMES = 120 // connect, spawn and first snapshots
private const val FOCUS_FRAMES = 240
private const val FLOOR_TOP = 0f
private const val SETTLED_SPEED = 0.05f

/**
 * Fakes only replace what needs a GPU, a window or a sound card: model/texture loading ([AssetsManager]), the debug
 * line renderer and the OpenAL calls ([FakeAudioBackend] under a real [AudioEngine]).
 *
 * Adding a demo area (GameEngine.md rule 8): add a `Showcase_<Area>_<Effect>` test below that asserts what the human
 * would see in Play. See docs/samples.md.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
open class FeatureShowcaseSmokeTest {

    protected open val backend: PhysicsBackend get() = PhysicsBackend.BULLET

    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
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

    // No sound card in CI. The mixer, voice manager and streaming are real, so the fake's sources carry the gains a
    // device would get.
    private val al = FakeAudioBackend()
    private val audioEngine = AudioEngine(logger, al.backend)

    private var pointer = UiInputFrame()
    private val pauseMenu = PauseMenuSystem(setFrozen = { systems.paused = it })
    private lateinit var world: IPhysics3D
    /** A Jolt run that fell back to Bullet would pass for the wrong reason. */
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
    /** `AudioSystem` splashes on `WaterEntered`. */
    private val watersEntered = mutableListOf<Pair<String, String>>()

    private fun obj(name: String): GameObject = scene.demoObjects().singleOrNull { it.name == name }
        ?: error("'$name' missing from the showcase: ${scene.demoObjects().map { it.name }}")

    private fun area(label: String) = scene.demoObjects()
        .filter { it.name.startsWith("[$label] ") && it.name !in setOf("[$label] Pad", "[$label] Floor label") }

    // Demo objects are top-level, so local is world.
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
            // Terrain before physics, as in Engine; chunks stream on the calling thread so the test is deterministic.
            TerrainSystem({ error(it) }), TerrainStreamingSystem(executor = { it.run() }),
            AudioSystem(audioEngine, logger, assets, cameraManager),
            physics, PhysicsFrameSystem(physics),
            // Runtime fractures run on the calling thread so a break's pieces arrive within the step, whatever the
            // host's load.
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
            // Opening the project sets the factory's backend; the injected world is never replaced, and GlobalStateGuard
            // wants it back on Bullet
            appliedBackend = Physics3DFactory.defaultBackend
            Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
        }
        assertTrue(project.isSuccess, project.exceptionOrNull()?.toString())
        assertTrue(File(dir, "Smoke/Scenes/${FeatureShowcase.SCENE_NAME}.scene").exists())
        scene = sceneManager.openScenes.single { it.name == FeatureShowcase.SCENE_NAME }
        sceneManager.switchScene(scene)

        scene.demoObjects().forEach { go -> go.getComponent<Transform>()?.let { start[go.name] = it.pos() } }
        // The editor reads models' CPU meshes from the open project; a loaded scene's absolute model paths resolve
        // through it.
        ModelCpuMeshes.source = CpuMeshSource.forRegistry(AssetRegistry(File(dir, "Smoke")))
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

    /** As Engine.updateRunningState with runtimePlaying. */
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
            val server = obj(FeatureShowcase.NETCODE_SERVER).getComponent<Transform>()!!.pos()
            netcodeErrors += obj(FeatureShowcase.NETCODE_PREDICTED).getComponent<Transform>()!!.pos().distance(server)
            netcodeLags += obj(FeatureShowcase.NETCODE_INTERPOLATED).getComponent<Transform>()!!.pos().distance(server)
        }
        if (frame == PARTICLE_SAMPLE_FRAME) {
            area("Particles").forEach { go -> particleCounts[go.name] = go.getComponent<ParticleEmitter>()!!.runtime.pool.count }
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
        assertEquals(4, emitters.size, "particle emitters: ${emitters.map { it.name }}")
        val dead = emitters.filter { (particleCounts[it.name] ?: 0) == 0 }.map { it.name }
        assertTrue(dead.isEmpty(), "emitters with no live particles 0.5 s into Play: $dead ($particleCounts)")
        val looping = emitters.filter { it.name != "[Particles] Sparks" }
        assertTrue(looping.all { it.getComponent<ParticleEmitter>()!!.runtime.pool.count > 0 }, "looping emitters stopped")
    }

    @Test
    @Order(2)
    fun Showcase_Physics_DynamicBodiesFallAndSettleWithoutFallingThrough() {
        val bodies = area("Physics").filter { it.getComponent<RigidBody3D>()?.let { b -> b.bodyType == BodyType.Dynamic } == true }
        assertTrue(bodies.size >= 7, "dynamic bodies: ${bodies.map { it.name }}")
        bodies.forEach { go ->
            val body = go.getComponent<RigidBody3D>()!!
            assertNotNull(body.rawBody, "${go.name} has no physics body")
            val y = go.getComponent<Transform>()!!.pos().y
            assertTrue(y > FLOOR_TOP, "${go.name} fell through the floor: y=$y")
        }
        val tower = bodies.filter { it.name.startsWith(FeatureShowcase.SOLVER_TOWER) }
        assertEquals(FeatureShowcase.SOLVER_TOWER_BOXES, tower.size)
        // It collapses at 1 solver iteration (SolverIterationsStackTest)
        val towerTop = FeatureShowcase.SOLVER_TOWER + (FeatureShowcase.SOLVER_TOWER_BOXES - 1)
        val towerDrift = Vector3f(obj(towerTop).getComponent<Transform>()!!.pos()).sub(start.getValue(towerTop))
        assertTrue(towerDrift.y > -1.5f && kotlin.math.hypot(towerDrift.x, towerDrift.z) < 0.5f, "the solver tower fell: $towerDrift")
        val stack = bodies.filter { it.name.startsWith("[Physics] Box_") }
        assertEquals(5, stack.size)
        val topStart = start.getValue("[Physics] Box_4").y
        val topNow = obj("[Physics] Box_4").getComponent<Transform>()!!.pos().y
        assertTrue(topNow < topStart - 0.05f, "the box stack never dropped: $topStart -> $topNow")
        stack.forEach { go ->
            val speed = go.getComponent<RigidBody3D>()!!.linearVelocity.length()
            assertTrue(speed < SETTLED_SPEED, "${go.name} has not settled: $speed m/s")
        }
        val ball = obj("[Physics] Ball")
        assertTrue(ball.getComponent<Transform>()!!.pos().y < start.getValue("[Physics] Ball").y - 3f, "ball never fell")
    }

    @Test
    @Order(2)
    fun Showcase_Physics_RagdollGoesLimpFromTheSavedScene() {
        val ragdoll = obj(FeatureShowcase.RAGDOLL).getComponent<RagdollComponent>()!!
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
        val surface = obj(FeatureShowcase.POOL).getComponent<Transform>()!!.pos().y
        val crates = FeatureShowcase.CRATE_DENSITIES.map { (suffix, _) -> FeatureShowcase.crateName(suffix) }
        (crates + FeatureShowcase.BALL + FeatureShowcase.LOG).forEach { name ->
            val ys = heights.getValue(name)
            assertNotNull(obj(name).getComponent<RigidBody3D>()!!.rawBody, "$name has no physics body")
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

    /** Bullet's slider limits run the other way, so the [-2, 0] travel range pins the block at its start. */
    @Test
    @Order(3)
    fun Showcase_Joints_SliderBlockDropsToItsLowerLimit() {
        val slider = obj("[Joints] SliderBlock").getComponent<Transform>()!!.pos()
        val sliderStart = start.getValue("[Joints] SliderBlock")
        assertEquals(sliderStart.y - 2f, slider.y, 0.1f, "slider block should rest at its lower limit")
        assertEquals(sliderStart.x, slider.x, 0.05f, "slider left its rail")
        assertEquals(sliderStart.z, slider.z, 0.05f, "slider left its rail")
    }

    @Test
    @Order(4)
    fun Showcase_Vehicle_CarDropsAndRestsOnItsSuspension() {
        val car = obj("[Vehicle] Car")
        val vehicle = car.getComponent<VehicleComponent>()!!
        val y = car.getComponent<Transform>()!!.pos().y
        assertTrue(y < start.getValue("[Vehicle] Car").y, "car never dropped: y=$y")
        assertTrue(y > 0.3f, "car body sits on (or under) the floor instead of its wheels: y=$y")
        assertEquals(4, vehicle.wheelStates.size)
        assertTrue(vehicle.wheelStates.all { it.grounded }, "not every wheel touches the ground")
        val speed = car.getComponent<RigidBody3D>()!!.linearVelocity.length()
        assertTrue(speed < SETTLED_SPEED, "car still moving at $speed m/s")
        val last = heights.getValue("[Vehicle] Car").takeLast(30)
        assertTrue(last.max() - last.min() < 0.01f, "car still bouncing over the last half second: $last")
    }

    /**
     * The saved scene keeps each cube's player; with no gamepad (CI) neither moves. The script runs in `areas/coop`
     * and FeatureShowcaseCoopTest.
     */
    @Test
    @Order(4)
    fun Showcase_Coop_TwoCubesBoundToPlayersOneAndTwo_StayPutWithoutPads() {
        FeatureShowcase.COOP_CUBES.forEachIndexed { player, name ->
            val cube = obj(name)
            val input = cube.getComponent<InputStateComponent>()!!
            assertEquals(InputSource.LOCAL, input.source, name)
            assertEquals(player, input.player, name)
            assertEquals(start.getValue(name), cube.getComponent<Transform>()!!.pos(), "$name moved without a gamepad")
        }
        obj(FeatureShowcase.COOP_SIGN)
        val script = obj(FeatureShowcase.COOP_STATION).getComponent<ScriptComponent>()!!
        assertEquals(FeatureShowcase.COOP_SCRIPT, File(script.path).name, script.path)
    }

    /**
     * The saved scene keeps both racers replicated with their Racer fields; with no Start press they wait on the start
     * line and the panel stays hidden. The race runs in `areas/online` and FeatureShowcaseOnlineTest.
     */
    @Test
    @Order(4)
    fun Showcase_Online_RacersWaitOnTheStartLine_UntilARaceStarts() {
        FeatureShowcase.ONLINE_RACERS.forEach { name ->
            val racer = obj(name)
            assertNotNull(racer.getComponent<NetworkIdentity>(), "$name replicates")
            val data = racer.getComponent<ScriptDataComponent>()!!
            assertEquals(FeatureShowcase.ONLINE_RACER_TYPE, ScriptDataTypes.nameOf(data.typeId), name)
            assertEquals(0.0, (data.values["finishMs"] as Number).toDouble(), name)
            assertEquals(start.getValue(name), racer.getComponent<Transform>()!!.pos(), "$name moved without a race")
        }
        obj(FeatureShowcase.ONLINE_SIGN)
        val panel = obj(FeatureShowcase.ONLINE_CANVAS).getComponent<UICanvasComponent>()!!
        assertTrue(!panel.visible, "the panel opened by itself")
        val script = obj(FeatureShowcase.ONLINE_STATION).getComponent<ScriptComponent>()!!
        assertEquals(FeatureShowcase.ONLINE_SCRIPT, File(script.path).name, script.path)
    }

    /**
     * The room declares a counter (goal 3) and a one-shot in the project's `game.achievements`, which decodes and
     * validates; its stars, trophy case, hidden list and script are in the scene. The actions run in
     * `areas/achievements`.
     */
    @Test
    @Order(4)
    fun Showcase_Achievements_RoomHasACounterAOneShotAndAList() {
        val set = AchievementSet.decode(File(dir, "Smoke/Assets/Data/${AchievementSet.FILE_NAME}").readText())
        assertEquals(emptyList<String>(), set.validate())
        val goals = set.achievements.associate { it.id to it.goal }
        assertEquals(FeatureShowcase.ACHIEVEMENTS_STAR_GOAL, goals[FeatureShowcase.ACHIEVEMENTS_STARS])
        assertEquals(1, goals[FeatureShowcase.ACHIEVEMENTS_TROPHY])
        FeatureShowcase.ACHIEVEMENTS_STARS_NAMES.forEach { obj(it) }
        obj(FeatureShowcase.ACHIEVEMENTS_TROPHY_CASE)
        obj(FeatureShowcase.ACHIEVEMENTS_SIGN)
        val canvas = obj(FeatureShowcase.ACHIEVEMENTS_CANVAS)
        FeatureShowcase.ACHIEVEMENTS_ROWS.forEach { row ->
            assertNotNull(canvas.getAllChildren().single { it.name == row }.getComponent<UITextComponent>(), row)
        }
        assertTrue(!canvas.getComponent<UICanvasComponent>()!!.visible, "the list opened by itself")
        val script = obj(FeatureShowcase.ACHIEVEMENTS_STATION).getComponent<ScriptComponent>()!!
        assertEquals(FeatureShowcase.ACHIEVEMENTS_SCRIPT, File(script.path).name, script.path)
        assertTrue(FeatureShowcase.inputActions().actions.any { it.id == FeatureShowcase.ACHIEVEMENTS_STAR_ACTION })
    }

    /** The station declares stats, pads, the hidden readout and the script; the actions run in `areas/stats`. */
    @Test
    @Order(4)
    fun Showcase_Stats_StationHasStatsPadsAndAReadout() {
        val stats = obj(FeatureShowcase.STATS_STATION).getComponent<StatsComponent>()!!
        assertEquals(FeatureShowcase.STATS_LINES, stats.stats)
        assertEquals(2f, stats.set.value(FeatureShowcase.STATS_DAMAGE))
        listOf(FeatureShowcase.STATS_SPEED_PAD, FeatureShowcase.STATS_STRENGTH_PAD, FeatureShowcase.STATS_CLEAR_PAD,
            FeatureShowcase.STATS_SIGN).forEach { obj(it) }
        val canvas = obj(FeatureShowcase.STATS_CANVAS)
        FeatureShowcase.STATS_ROWS.forEach { row ->
            assertNotNull(canvas.getAllChildren().single { it.name == row }.getComponent<UITextComponent>(), row)
        }
        assertTrue(!canvas.getComponent<UICanvasComponent>()!!.visible, "the readout opened by itself")
        val script = obj(FeatureShowcase.STATS_STATION).getComponent<ScriptComponent>()!!
        assertEquals(FeatureShowcase.STATS_SCRIPT, File(script.path).name, script.path)
        assertTrue(FeatureShowcase.inputActions().actions.any { it.id == FeatureShowcase.STATS_SPEED_ACTION })
    }

    /** The station, orbs, pads, hidden journal and tracker and the script exist; the actions run in `areas/quests`. */
    @Test
    @Order(4)
    fun Showcase_Quests_StationHasOrbsPadsJournalAndTracker() {
        obj(FeatureShowcase.QUESTS_STATION)
        (FeatureShowcase.QUESTS_ORB_NAMES + listOf(FeatureShowcase.QUESTS_DELIVERY_PAD,
            FeatureShowcase.QUESTS_FINALE_PAD, FeatureShowcase.QUESTS_SIGN)).forEach { obj(it) }
        val canvas = obj(FeatureShowcase.QUESTS_CANVAS)
        val journal = canvas.getAllChildren().single { it.tag == QuestJournalWidget.NAME }
        assertNotNull(journal.getComponent<UIListComponent>())
        assertTrue(!canvas.getComponent<UICanvasComponent>()!!.visible, "the journal opened by itself")
        val tracker = obj(FeatureShowcase.QUESTS_TRACKER_CANVAS)
        assertEquals(QuestTrackerWidget.NAME, tracker.tag)
        assertTrue(!tracker.getComponent<UICanvasComponent>()!!.visible, "the tracker opened by itself")
        val script = obj(FeatureShowcase.QUESTS_STATION).getComponent<ScriptComponent>()!!
        assertEquals(FeatureShowcase.QUESTS_SCRIPT, File(script.path).name, script.path)
        assertTrue(FeatureShowcase.inputActions().actions.any { it.id == FeatureShowcase.QUESTS_START_ACTION })
    }

    @Test
    @Order(4)
    fun Showcase_Currency_StationHasCoinsMerchantShopAndHud() {
        val station = obj(FeatureShowcase.CURRENCY_STATION)
        assertNotNull(station.getComponent<InventoryComponent>())
        assertEquals(FeatureShowcase.CURRENCY_SCRIPT, File(station.getComponent<ScriptComponent>()!!.path).name)
        (FeatureShowcase.CURRENCY_COIN_NAMES + listOf(FeatureShowcase.CURRENCY_MERCHANT, FeatureShowcase.CURRENCY_SIGN))
            .forEach { obj(it) }
        val canvas = obj(FeatureShowcase.CURRENCY_CANVAS)
        assertTrue(canvas.getAllChildren().any { it.tag == ShopWidget.NAME })
        assertTrue(!canvas.getComponent<UICanvasComponent>()!!.visible, "the shop opened by itself")
        val hud = obj(FeatureShowcase.CURRENCY_HUD_CANVAS)
        assertEquals(CurrencyWidget.NAME, hud.tag)
        assertTrue(!hud.getComponent<UICanvasComponent>()!!.visible, "the balance opened by itself")
        assertTrue(FeatureShowcase.inputActions().actions.any { it.id == FeatureShowcase.CURRENCY_BUY_ACTION })
    }

    @Test
    fun Showcase_Weapons_RangeHasPlayerPickupsAndTargetsAndTheWeaponSetIsValid() {
        val player = obj(FeatureShowcase.WEAPONS_PLAYER)
        assertEquals(listOf(WeaponSamples.PISTOL), player.getComponent<WeaponHolderComponent>()!!.weapons)
        assertNotNull(player.getComponent<TakeControlComponent>())
        val arms = player.children.single { it.name == WeaponSamples.ARMS }
        assertEquals(true, arms.getComponent<WeaponPoseComponent>()?.firstPerson)
        val held = arms.children.mapNotNull { it.getComponent<HeldWeaponComponent>()?.weaponId }.toSet()
        assertEquals(WeaponSamples.weaponSet().weapons.map { it.id }.toSet(), held)
        FeatureShowcase.WEAPONS_GUARDS.keys.forEach { name ->
            assertNotNull(obj(name).getComponent<WeaponPoseComponent>(), name)
            assertEquals(1, obj(name).children.count { it.getComponent<HeldWeaponComponent>() != null }, name)
        }
        val eyes = obj(FeatureShowcase.WEAPONS_CAMERA).getComponent<FirstPersonCameraComponent>()!!
        assertEquals(FeatureShowcase.WEAPONS_PLAYER, eyes.targetName)
        val offered = FeatureShowcase.WEAPONS_PICKUP_NAMES.map { obj(it).getComponent<WeaponPickupComponent>()!! }
        val guns = setOf(WeaponSamples.RIFLE, WeaponSamples.SHOTGUN, WeaponSamples.LAUNCHER)
        assertEquals(guns, offered.map { it.weaponId }.filter { it.isNotEmpty() }.toSet())
        FeatureShowcase.WEAPONS_MORE_PICKUPS.forEach { (id, name) ->
            assertEquals(id, obj(name).getComponent<WeaponPickupComponent>()?.weaponId)
        }
        val bare = obj(FeatureShowcase.WEAPONS_CRATE_NAMES.first())
        assertNull(bare.getComponent<HealthComponent>(), "the first crate is a prop without health")
        assertEquals(40f, bare.getComponent<DestructibleComponent>()?.integrity, "two pistol shots")
        assertEquals(SurfaceTypes.WOOD.id, bare.getComponent<RenderComponent>()?.material?.surface)
        assertEquals(true, obj(FeatureShowcase.WEAPONS_BARREL).getComponent<DestructibleComponent>()?.explodes)
        (FeatureShowcase.WEAPONS_CRATE_NAMES.drop(1) + FeatureShowcase.WEAPONS_DUMMY_NAMES).forEach {
            assertNotNull(obj(it).getComponent<HealthComponent>(), it)
        }
        obj(FeatureShowcase.WEAPONS_BACKSTOP)
        val panels = FeatureShowcase.WEAPONS_PANEL_SURFACES.map { obj(FeatureShowcase.weaponsPanel(it)) }
        assertEquals(
            listOf(HoleTexture.WOOD, HoleTexture.METAL, HoleTexture.CONCRETE),
            panels.map { ImpactEffects.of(SurfaceQueries.surfaceOfMesh(it).id).hole },
        )
        assertTrue(panels.all { it.getComponent<RigidBody3D>()?.bodyType == BodyType.Static }, "they keep holes")
        val ammo = WeaponSamples.AMMO_ITEMS.map { it.id }.toSet()
        assertEquals(emptyList<String>(), WeaponSamples.weaponSet().validate { it in ammo })
    }

    @Test
    fun Showcase_Currency_DefinitionsAreValidAndTheHatIsAffordableFromTheCoins() {
        val currencies = FeatureShowcase.currencySet()
        val shops = FeatureShowcase.shopSet()
        assertEquals(emptyList<String>(), currencies.validate())
        assertEquals(emptyList<String>(), shops.validate())
        assertEquals(currencies, CurrencySet.decode(currencies.encode()))
        assertEquals(shops, ShopSet.decode(shops.encode()))
        val price = shops.shops.single().entries.single().price.getValue(FeatureShowcase.CURRENCY_COINS)
        assertTrue(price <= FeatureShowcase.CURRENCY_COIN_NAMES.size * FeatureShowcase.CURRENCY_COIN_VALUE)
    }

    @Test
    fun Showcase_Quests_DefinitionsAreValidAndFinaleFollowsTheOrbHunt() {
        val set = FeatureShowcase.questSet()
        assertEquals(emptyList<String>(), set.validate())
        assertEquals(set, QuestSet.decode(set.encode()))
        val finale = set.quests.single { it.id == FeatureShowcase.QUESTS_FINALE }
        assertEquals(listOf(FeatureShowcase.QUESTS_ORBS), finale.requires)
        assertTrue(finale.autoStart)
    }

    @Test
    @Order(5)
    fun Showcase_Animation_CharacterClipTimeAdvancesInPlay() {
        val animator = obj("[Animation] Character").getComponent<Animator>()!!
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
            assertFalse(obj(name).getComponent<DestructibleComponent>()!!.broken)
        }
        assertTrue(damaged.any { it.target.name == FeatureShowcase.DESTRUCTION_CRATE_MEDIUM }, "the medium crate cracked")
        assertTrue(damaged.none { it.target.name == FeatureShowcase.DESTRUCTION_CRATE_STRONG }, "the strong crate took nothing")
    }

    @Test
    @Order(31)
    fun Showcase_Destruction_TheBarrelExplodes() {
        val barrel = obj(FeatureShowcase.DESTRUCTION_BARREL)
        val center = barrel.getComponent<Transform>()!!.pos()
        val strong = obj(FeatureShowcase.DESTRUCTION_CRATE_STRONG)
        val before = strong.getComponent<Transform>()!!.pos()
        val radius = FeatureShowcase.BARREL_EXPLOSION_RADIUS
        assertTrue(before.distance(center) < radius, "the strong crate is inside the blast: ${before.distance(center)} m")
        assertTrue(obj(FeatureShowcase.DESTRUCTION_CRATE_MEDIUM).getComponent<Transform>()!!.pos().distance(center) > radius, "the medium crate is not")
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
        val after = strong.getComponent<Transform>()!!.pos()
        val pushed = Vector3f(after).sub(before).also { it.y = 0f }
        val away = Vector3f(before).sub(center).also { it.y = 0f }.normalize()
        assertTrue(pushed.dot(away) > 0.3f, "thrown away from the barrel: moved $pushed")
    }

    /** "Break now" in the inspector calls the same service. */
    @Test
    @Order(32)
    fun Showcase_Destruction_EveryPropBreaks() {
        val names = listOf(FeatureShowcase.DESTRUCTION_CRATE_MEDIUM, FeatureShowcase.DESTRUCTION_CRATE_STRONG, FeatureShowcase.DESTRUCTION_GLASS,
            FeatureShowcase.DESTRUCTION_STATUE) +
            (1..FeatureShowcase.DESTRUCTION_FENCE_PANELS).map { "${FeatureShowcase.DESTRUCTION_FENCE_PREFIX}$it" }
        names.forEach { name -> assertTrue(destruction.breakNow(obj(name), obj(name).getComponent<Transform>()!!.pos()), "$name accepts the break") }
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
        assertEquals(InputSource.NONE, walker.getComponent<InputStateComponent>()!!.source)
    }

    @Test
    @Order(5)
    fun Showcase_Netcode_PredictionStaysOnTheServerWhileTheRemoteCopyLags() {
        val demo = obj("[Netcode] Session").getComponent<LoopbackPredictionComponent>()!!
        assertNotNull(demo.session, "no session in Play (model '${demo.modelId}' not registered?)")
        val session = demo.session!!
        assertEquals(FeatureShowcase.NETCODE_LATENCY_MS, session.latencyMs)
        val server = obj(FeatureShowcase.NETCODE_SERVER).getComponent<Transform>()!!.pos()
        assertTrue(server.distance(start.getValue(FeatureShowcase.NETCODE_SERVER)) > 0.5f, "server skater did not move: $server")
        assertEquals(0, session.predicting.predictor!!.correctionCount)
        // Ahead of the server by the inputs in flight at most (~0.25 s at 3 m/s), never corrected.
        assertTrue(netcodeErrors.max() < 1f, "prediction off the server by ${netcodeErrors.max()} m")
        assertTrue(netcodeLags.average() > 0.3f, "interpolated copy does not lag: ${netcodeLags.average()} m")
    }

    /** The source's gain is the component's volume (0.6) times the distance attenuation from the camera's listener. */
    @Test
    @Order(6)
    fun Showcase_Audio_EmitterStreamsThroughTheDevice_WithItsGainFollowingTheListener() {
        val sources = area("Audio").filter { it.getComponent<AudioComponent>() != null }
        assertEquals(listOf("[Audio] Emitter3D"), sources.map { it.name })
        val go = sources.single()
        val audio = go.getComponent<AudioComponent>()!!
        val clip = File(audio.soundFilePath)
        assertTrue(clip.isFile && clip.length() > 44, "${go.name} clip missing on disk: $clip")
        assertTrue(audio.isPlaying, "playOnAwake did not start the emitter")

        val at = go.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
        val source = al.playing.singleOrNull { it.position.distance(at) < 1e-4f }
            ?: error("no playing device source at the emitter $at: ${al.playing.map { it.position }}")
        assertFalse(source.relative, "a 3D emitter is positional")
        assertTrue(al.uploads.isNotEmpty() && al.uploads.none { it.stereo }, "the MP3 streams downmixed to mono")
        fun expected() = audio.volume * SpatialAudio.attenuation(
            audio.attenuationModel, source.position.distance(al.listenerPosition), audio.minDistance, audio.maxDistance, audio.rolloff,
        )
        val camera = obj("Camera").getComponent<Transform>()!!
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
        // The pool's water ambience is the other voice.
        assertTrue(al.sources.values.all { it.gain in 0f..1f }, "gains: ${al.sources.values.map { it.gain }}")
    }

    @Test
    @Order(7)
    fun Showcase_UiLegend_EveryButtonIsBoundAndFliesTheCameraToItsArea() {
        val canvas = overlay()
        val scale = canvas.getComponent<UICanvasComponent>()!!.scale
        val focus = obj("Camera").getComponent<CameraFocusComponent>()!!
        val camera = obj("Camera").getComponent<Transform>()!!
        val zoneOf = ShowcaseLayout.ZONES.associateBy(FeatureShowcase::zoneFocusKey) +
            ShowcaseLayout.PLACEMENTS.associate { it.area to it.zone }
        // Back to the overview at the end, so every click moves the camera.
        (zoneOf.keys + FeatureShowcase.OVERVIEW).forEach { key ->
            zoneOf[key]?.let { showOnlyLegendZone(canvas, it) }
            frame()
            val button = canvas.getAllChildren().single { it.name == FeatureShowcase.focusButtonName(key) }
            assertNotNull(button.getComponent<UIButtonComponent>()!!.onClick, "${button.name} is not bound to a camera target")
            val target = focus.targets.single { it.buttonName == button.name }
            val rect = button.getComponent<UIElementComponent>()!!.rect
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
        val animator = obj("[Animation] Character").getComponent<Animator>()!!
        val emitter = area("Particles").first { it.getComponent<ParticleEmitter>()?.runtime?.pool?.count ?: 0 > 0 }
            .getComponent<ParticleEmitter>()!!
        val pendulum = obj("[Joints] HingePendulum").getComponent<Transform>()!!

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
        val camera = obj("Camera").getComponent<Transform>()!!
        val canvas = overlay()
        val minimap = canvas.getAllChildren().single { it.name == FeatureShowcase.MINIMAP }
        frame()
        val mini = minimap.rect()
        val youMini = minimap.children.single { it.name == "You" }.rect()
        assertEquals(mini.centerX, youMini.centerX, 0.5f, "the minimap is centred on the camera")
        assertEquals(mini.centerY, youMini.centerY, 0.5f)

        val mapCanvas = obj(FeatureShowcase.MAP_CANVAS).getComponent<UICanvasComponent>()!!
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

        frame(UiInputFrame(cancel = true, pause = true))
        assertTrue(!mapCanvas.visible, "Esc did not close the full map")
        assertTrue(!pauseMenu.isOpen, "Esc closed the map, it must not also open the pause menu")
    }

    @Test
    @Order(11)
    fun Showcase_Wind_CycleButtonStepsTheSceneWind() {
        val env = scene.getComponent<EnvironmentComponent>()!!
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
        assertTrue(instance!!.prefabId.isNotBlank())
        val parts = city.getAllChildren()
        assertTrue(parts.count { it.getComponent<RenderComponent>() != null } >= 2, "the city has no render parts")
        // The city's static colliders sit on its nested chunks; PhysicsSystem builds bodies for nested objects too.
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
        val t = city.getComponent<Transform>()!!
        assertEquals(FeatureShowcase.CITY_SCALE, t.scale.x, 1e-6f)
        assertEquals(centre.x, t.translation.x, 1e-4f)
        assertEquals(centre.z, t.translation.z, 1e-4f)
        assertEquals(FeatureShowcase.CITY_Y, t.translation.y, 1e-4f, "the city's ground stands above the outskirts' top")
        assertNotNull(obj(FeatureShowcase.CITY_OUTSKIRTS).getComponent<RigidBody3D>())
        // The project's city was generated with the showcase's layer step, kept in its snapshot's .meta.
        val generator = CityGenerator(File(dir, "Smoke"), serializer)
        val snapshots = File(dir, "Smoke/Assets/Data").listFiles().orEmpty().filter(CityGenerator::isSnapshot)
        assertEquals(1, snapshots.size, "one city snapshot: $snapshots")
        assertEquals(FeatureShowcase.CITY_LAYER_STEP.toDouble(), generator.lastOptions(snapshots.single())!!.layerStep, 1e-6)

        val label = overlay().getAllChildren().single { it.name == FeatureShowcase.CITY_ATTRIBUTION }
        val text = label.getComponent<UITextComponent>()!!
        assertEquals("showcase.city.attribution", text.key)
        assertEquals(listOf(OsmSamples.BARCELONA_MACBA.name, CityGenerator.ATTRIBUTION), text.args)
        assertTrue(label.getComponent<UIElementComponent>()!!.visible)
    }

    private fun overlay() = scene.demoObjects().single {
        it.name == FeatureShowcase.OVERLAY_CANVAS && it.getComponent<UICanvasComponent>() != null &&
            !UiFactory.isScreen(it)
    }

    private fun GameObject.rect() = getComponent<UIElementComponent>()!!.rect

    private fun click(canvas: GameObject, name: String) {
        val scale = canvas.getComponent<UICanvasComponent>()!!.scale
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
                assertEquals(0f, under!!.point.y, 0.15f, "the ground at (${p.x}, ${p.z}) is not walkable (${under.gameObject?.name})")
            }
            for (y in listOf(0.5f, 1.7f)) {
                val blocked = physics.groundQueries.raycast(Vector3f(a.x, y, a.z), Vector3f(b.x, y, b.z), ALL_LAYERS, null)
                assertNull(blocked, "${blocked?.gameObject?.name} blocks the walk from $a to $b at ${blocked?.point}")
            }
        }
    }
    @Test
    @Order(9)
    fun Showcase_MaterialAsset_SkmatIsInTheProjectAndLoadedWithTheScene() {
        val rc = obj("[Materials] Asset").getComponent<RenderComponent>()!!
        val file = File(rc.materialPath!!)
        assertEquals(File(dir, "Smoke/Assets/${FeatureShowcase.ASSET_MATERIAL_DIR}").canonicalFile, file.parentFile.canonicalFile)
        assertTrue(file.isFile, "${file.path} was not written")
        val expected = FeatureShowcase.ASSET_MATERIAL.toMaterial { null }
        assertEquals(expected.baseColor, rc.material!!.baseColor)
        assertEquals(expected.roughnessFactor, rc.material!!.roughnessFactor)
    }

    @Test
    @Order(12)
    fun Showcase_Terrain_StreamsRocksAndABallLandsOnTheMound() {
        val terrain = obj(FeatureShowcase.TERRAIN).getComponent<TerrainComponent>()!!
        val runtime = terrain.runtime
        assertTrue(runtime.streamed, "the showcase terrain streams")
        assertEquals(4, runtime.chunks.size, "resident chunks")
        // Colliders follow the physics ring around the ball, so the ball must come to rest near the terrain
        val rest = obj(FeatureShowcase.TERRAIN_BALL).getComponent<Transform>()!!.pos()
        val terrainAt = start.getValue(FeatureShowcase.TERRAIN)
        val away = Vector3f(rest).sub(terrainAt).setComponent(1, 0f).length()
        assertTrue(away < 4f * FeatureShowcase.TERRAIN_SIZE && rest.y > -1f, "the ball rolled away to $rest ($away m from the terrain)")
        assertTrue(physics.terrainColliderBodyCount > 0, "no heightfield collider streamed around the ball")
        val rockRule = terrain.biomes.single().scatter.indexOfFirst { it.material == EngineDefaults.Materials.ROCK }
        val rocks = runtime.chunks.sumOf { c -> c.scatter.count { it.rule == rockRule } }
        assertTrue(rocks > 0, "no grey rocks scattered")

        val ball = start.getValue(FeatureShowcase.TERRAIN_BALL)
        val origin = start.getValue(FeatureShowcase.TERRAIN)
        val ground = runtime.heightField!!.heightAt(ball.x - origin.x, ball.z - origin.z) + origin.y
        assertTrue(ground > 0.8f, "the mound under the ball is only $ground m high")
        // Free fall reaches the floor (y = 0.3) in about 1.05 s; within 0.9 s it must have stopped on the mound.
        val landing = heights.getValue(FeatureShowcase.TERRAIN_BALL).take((0.9f / DT).toInt()).min()
        assertTrue(landing > ground + 0.3f - 0.2f, "the ball went through the terrain: lowest y $landing, ground $ground")
    }

    @Test
    @Order(13)
    fun Showcase_Animation_BlendTreeControllerIsInTheProject() {
        val animator = obj(FeatureShowcase.BLEND_CHARACTER).getComponent<Animator>()!!
        val file = File(animator.controllerPath!!)
        assertEquals(File(dir, "Smoke/Assets/Animations/${FeatureShowcase.BLEND_CONTROLLER}").canonicalFile, file.canonicalFile)
        val asset = animationControllerFromJson(file.readText())
        assertEquals(emptyList<String>(), asset.issues(setOf("walking", "running")))
        val tree = asset.motions.getValue(asset.states.single { it.name == asset.defaultState }.motion) as Blend1DDef
        assertEquals(FeatureShowcase.BLEND_PARAMETER, tree.parameter)
        assertEquals(listOf("walking", "running"), tree.children.map { it.motion.clipNames().single() })
    }

    @Test
    @Order(13)
    fun Showcase_Animation_IkWeightCurveClipIsInTheProject() {
        val character = obj(FeatureShowcase.IK_CURVE_CHARACTER)
        val file = File(dir, "Smoke/Assets/Animations/${FeatureShowcase.IK_CURVE_CLIP}")
        assertEquals(file.canonicalFile, File(character.getComponent<Animator>()!!.animations.single().path).canonicalFile)
        val curve = com.pafoid.skate.engine.animation.edit.SkAnimFormat.decode(file.readText()).ikCurves.single()
        assertEquals(FeatureShowcase.IK_CURVE_CHAIN, curve.chain)
        assertTrue(curve.keys.any { it.weight == 0f } && curve.keys.any { it.weight == 1f }, "the weight goes on and off: ${curve.keys}")
        val chain = character.getComponent<IkSetup>()!!.chains.single()
        assertEquals(FeatureShowcase.IK_CURVE_CHAIN to FeatureShowcase.IK_CURVE_TARGET, chain.name to chain.target)
        assertNotNull(obj(FeatureShowcase.IK_CURVE_TARGET).getComponent<IkTarget>())
    }

    /** The walk itself is covered by RootMotionRealAssetsTest. */
    @Test
    @Order(13)
    fun Showcase_Animation_RootMotionCharactersLoadTheirSettings() {
        assertEquals(com.pafoid.skate.engine.animation.RootMotionSettings(enabled = true), obj(FeatureShowcase.ROOT_MOTION_IN_PLACE).getComponent<Animator>()!!.rootMotion)
        assertEquals(com.pafoid.skate.engine.animation.RootMotionSettings(enabled = true, applyToObject = true), obj(FeatureShowcase.ROOT_MOTION_APPLIED).getComponent<Animator>()!!.rootMotion)
    }

    /** The bake itself is covered by RootMotionRealAssetsTest. */
    @Test
    @Order(13)
    fun Showcase_Animation_WarpCharacterAndMarker() {
        assertEquals(com.pafoid.skate.engine.animation.RootMotionSettings(enabled = true, applyToObject = true), obj(FeatureShowcase.WARP_CHARACTER).getComponent<Animator>()!!.rootMotion)
        val marker = obj(FeatureShowcase.WARP_TARGET).getComponent<com.pafoid.skate.engine.ecs.components.WarpTarget>()!!
        assertEquals(com.pafoid.skate.engine.ecs.components.WarpTarget(FeatureShowcase.WARP_WINDOW, FeatureShowcase.WARP_CHARACTER), marker)
    }

    @Test
    @Order(13)
    fun Showcase_Animation_HipsAndChainCharacterLoadsItsChains() {
        val chains = obj(FeatureShowcase.HIPS_CHAIN_CHARACTER).getComponent<com.pafoid.skate.engine.ecs.components.IkSetup>()!!.chains
        assertEquals(listOf(com.pafoid.skate.engine.ecs.components.IkChainKind.HIPS, com.pafoid.skate.engine.ecs.components.IkChainKind.CHAIN), chains.map { it.kind })
        assertEquals(listOf(FeatureShowcase.HIPS_TARGET, FeatureShowcase.LEAN_TARGET), chains.map { it.target })
        chains.forEach { obj(it.target).getComponent<com.pafoid.skate.engine.ecs.components.IkTarget>()!! }
    }

    @Test
    @Order(13)
    fun Showcase_Animation_ParkourClipCharactersPlayTheShippedClips() {
        for (spec in ParkourClips.SPECS) {
            val animator = obj(FeatureShowcase.PARKOUR_PREFIX + spec.source).getComponent<Animator>()!!
            val path = animator.currentAnimation!!.path.replace('\\', '/')
            assertTrue(path.endsWith("Animations/Parkour/${spec.file}"), "the engine clip (a reference, or the file it resolves to): $path")
            assertTrue(animator.currentAnimation!!.duration > 0f, "loaded: $path")
        }
        val warp = File(dir, "Smoke/Assets/Animations/${FeatureShowcase.WARP_CLIP}")
        assertEquals(listOf(FeatureShowcase.WARP_WINDOW), com.pafoid.skate.engine.animation.edit.SkAnimFormat.decode(warp.readText()).warpWindows.map { it.name })
        assertEquals(warp.canonicalFile, File(obj(FeatureShowcase.WARP_CHARACTER).getComponent<Animator>()!!.currentAnimation!!.path).canonicalFile)
    }

    /** The Animator matches the first clip whose name holds the state's request. */
    @Test
    @Order(13)
    fun Showcase_Animation_EachTraversalStatePlaysItsOwnClip() {
        val states = MixamoParkourClips.SPECS.filter { it.state != null }
        assertEquals(TraversalComponent.DEFAULT_ANIMATIONS.keys, states.map { it.state }.toSet(), "every traversal state has a clip")
        val walker = obj(FeatureShowcase.WALKER)
        val requests = walker.getComponent<TraversalComponent>()!!.animations
        val clips = walker.getComponent<Animator>()!!.animations
        for (spec in states) {
            if (spec.state in FeatureShowcase.PARKOUR_STATE_ROW) {
                val path = obj(FeatureShowcase.PARKOUR_STATE_PREFIX + spec.state).getComponent<Animator>()!!.currentAnimation!!.path.replace('\\', '/')
                assertTrue(path.endsWith("Parkour/Mixamo/${spec.file}"), "${spec.state}: $path")
            }
            // This test's loader names every clip "clip"; the real one names a .skanim after its file's clip name.
            val found = clips.find { File(it.path).nameWithoutExtension.contains(requests.getValue(spec.state!!), ignoreCase = true) }
            assertTrue(found != null && found.path.replace('\\', '/').endsWith(spec.file), "the Walker plays ${spec.file} for ${spec.state}: ${found?.path}")
        }
        assertTrue(walker.getComponent<Animator>()!!.rootMotion.let { it.enabled && it.vertical && !it.applyToObject }, "the move places the body, the clip stays pinned")
    }

    @Test
    @Order(13)
    fun Showcase_Animation_EachSwimClipPlaysOnItsOwnCharacter() {
        for (spec in MixamoSwimClips.SPECS) {
            val animator = obj(FeatureShowcase.SWIM_CLIP_PREFIX + MixamoParkourClips.clipName(spec)).getComponent<Animator>()!!
            val path = animator.currentAnimation!!.path.replace('\\', '/')
            assertTrue(path.endsWith("Swim/Mixamo/${spec.file}"), "${spec.file}: $path")
            assertTrue(animator.rootMotion.let { it.enabled && it.vertical && !it.applyToObject }, "pinned: ${spec.file}")
        }
    }

    @Test
    @Order(13)
    fun Showcase_Animation_LodCharacterLoadsItsSettings() {
        assertEquals(FeatureShowcase.LOD_DEMO, obj(FeatureShowcase.LOD_CHARACTER).getComponent<Animator>()!!.lod)
    }

    @Test
    @Order(14)
    fun Showcase_Items_MannequinWearsHatGlassesAndJacket() {
        val wearer = obj(FeatureShowcase.ITEMS_WEARER)
        assertEquals(setOf("HEAD", "EYES", "TORSO"), wearer.getComponent<EquipmentComponent>()!!.equipped.keys)
        val worn = wearer.children.map { it.name }
        assertTrue(listOf("HEAD", "EYES", "TORSO").all { APPEARANCE_PREFIX + it in worn }, "not shown: $worn")
        val look = wearer.getComponent<AppearanceComponent>()!!
        assertEquals(FeatureShowcase.SKIN_MATERIAL, look.skinMaterial)
        assertEquals(listOf(EngineDefaults.Tattoos.STAR), look.tattoos, "the star tattoo survives the save")
        val rider = obj(FeatureShowcase.SURFACES_SKATER)
        assertEquals(SkateItems.JACKET, rider.getComponent<EquipmentComponent>()!!.equipped["TORSO"]!!.itemId)
        assertEquals(listOf(EngineDefaults.Tattoos.STAR), rider.getComponent<AppearanceComponent>()!!.tattoos)
        assertEquals(65f, wearer.getComponent<HealthComponent>()!!.current)
        val chest = obj(FeatureShowcase.ITEMS_CHEST).getComponent<InventoryComponent>()!!.slots.filterNotNull()
        assertEquals(listOf(SkateItems.HAT, SkateItems.GLASSES), chest.map { it.itemId })
    }

    @Test
    @Order(14)
    fun Showcase_Nature_FlagAndCapeAreClothItemsOfTheProject() {
        val worn = mapOf(
            ShowcaseCloth.FLAG_POLE to (ShowcaseCloth.FLAG_SLOT to ShowcaseCloth.FLAG_ITEM),
            ShowcaseCloth.CAPED_FIGURE to (ShowcaseCloth.CAPE_SLOT to ShowcaseCloth.CAPE_ITEM),
        )
        val project = File(dir, "Smoke")
        val items = ItemDatabase().also { ItemSets.load(it, project) }
        worn.forEach { (name, item) ->
            val go = obj(name)
            assertNotNull(go.getComponent<SkeletonComponent>(), "$name has no skeleton to wear cloth on")
            val equipped = checkNotNull(go.getComponent<EquipmentComponent>()) { "$name wears nothing" }.equipped
            assertEquals(item.second, equipped[item.first]?.itemId, name)
            val equip = checkNotNull(items[item.second]?.equip) { "no item ${item.second} in the project" }
            assertNotNull(equip.cloth, "${item.second} is not cloth")
            assertTrue(File(project, equip.model).isFile, "${equip.model} missing from the project")
        }
        val banner = obj(ShowcaseCloth.BANNER)
        assertNotNull(banner.getComponent<ClothComponent>(), "the banner is not cloth")
        assertNotNull(banner.getComponent<RenderComponent>()?.material, "the banner lost its material")
        val pole = obj(ShowcaseCloth.FLAG_POLE).getComponent<RenderComponent>()?.model?.path.orEmpty()
        assertTrue(File(pole).isFile, "the pole's model is not on disk: $pole")
    }

    @Test
    @Order(15)
    fun Showcase_PostFx_SceneOverridesTurnSsaoOnAndRaiseBloom() {
        val component = scene.components.filterIsInstance<PostProcessComponent>().single()
        assertEquals(FeatureShowcase.POST_PROCESS_OVERRIDES, component.overrides)
        val look = PostProcessResolver.authored(PostProcessProfile(), component)
        assertTrue(look.ssaoEnabled)
        assertTrue(look.bloomIntensity > PostProcessProfile().bloomIntensity)
        assertTrue(area("PostFX").any { it.getComponent<RenderComponent>()!!.material!!.emissiveFactor.length() > 1f }, "no glow cube")
    }

    @Test
    @Order(16)
    fun Showcase_Coverage_NewDemosLoadFromTheSavedScene() {
        val chains = obj(FeatureShowcase.IK_CHARACTER).getComponent<IkSetup>()!!.chains
        assertEquals(listOf(FeatureShowcase.IK_TARGET_LEFT, FeatureShowcase.IK_TARGET_RIGHT, FeatureShowcase.IK_TARGET_LOOK), chains.map { it.target })
        assertEquals(emptyList<Any>(), obj(FeatureShowcase.IK_PRESET_CHARACTER).getComponent<IkSetup>()!!.chains, "ANI-31: chains come from a preset")
        chains.forEach { assertNotNull(obj(it.target).getComponent<IkTarget>(), "no IkTarget for ${it.name}") }
        assertEquals("HEAD", obj("[Animation] Character").children.single().getComponent<BoneAttachment>()!!.socket)
        assertEquals(ReverbPreset.CAVE, obj(FeatureShowcase.REVERB_ZONE).getComponent<ReverbZone>()!!.preset)
        assertEquals(8, obj(FeatureShowcase.CUSTOM_HULL).getComponent<CustomCollider3D>()!!.hullPoints.size)
        assertNotNull(obj(FeatureShowcase.NON_PICKABLE).getComponent<NonPickable>())
        obj(FeatureShowcase.OCEAN).getComponent<com.pafoid.skate.engine.ecs.components.OceanComponent>()!!.let { sea ->
            assertEquals(FeatureShowcase.OCEAN_SEA_LEVEL to com.pafoid.skate.engine.ecs.components.ShoreMask.AUTO, sea.seaLevel to sea.shoreMask, "TLG-53: the sea keeps its level and Auto shore")
            assertEquals(FeatureShowcase.ocean().waves, sea.waves, "TLG-53: the sea keeps its gentler waves")
        }
        obj(FeatureShowcase.SWIM_WATER).getComponent<com.pafoid.skate.engine.ecs.components.WaterComponent>()!!.let { basin ->
            assertEquals(FeatureShowcase.SWIM_DEPTH, basin.depth, "TLG-54: the swim basin keeps its depth")
        }
        obj(FeatureShowcase.SURFACES_SKATER).let { skater ->
            assertEquals(com.pafoid.skate.engine.gameplay.WaterResponse.SWIM, skater.getComponent<com.pafoid.skate.engine.ecs.components.PlayerController>()!!.waterResponse, "TLG-54: the skater swims")
            assertNotNull(skater.getComponent<com.pafoid.skate.engine.ecs.components.SwimComponent>(), "TLG-54: the skater's swim tuning")
        }
        assertEquals("showcase", obj(FeatureShowcase.INPUT_CONTEXT).getComponent<InputContextComponent>()!!.contextId)
        assertNotNull(obj("Camera").getComponent<AudioListener>())
        obj(FeatureShowcase.NATURE_GRASS).getComponent<com.pafoid.skate.engine.ecs.components.FoliageComponent>()!!.let { grass ->
            assertEquals(FeatureShowcase.NATURE_GRASS_SIZE_X, grass.areaSizeX, "TLG-48: the grass strip keeps its size on save/load")
            assertEquals(FeatureShowcase.NATURE_GRASS_SIZE_Z, grass.areaSizeZ)
        }
        // What an export ships.
        obj(FeatureShowcase.ITEMS_PLAYER).let { p ->
            assertEquals(listOf(SkateItems.JACKET), p.getComponent<InventoryComponent>()!!.inventory.slots.filterNotNull().map { it.itemId })
            assertNotNull(p.getComponent<com.pafoid.skate.engine.ecs.components.EquipmentComponent>())
            assertNotNull(p.getComponent<com.pafoid.skate.engine.ecs.components.PlayerController>())
            assertEquals(FeatureShowcase.ITEMS_PLAYER_CAMERA, p.getComponent<com.pafoid.skate.engine.ecs.components.TakeControlComponent>()!!.cameraName)
        }
        mapOf(FeatureShowcase.ITEMS_HAT_PICKUP to (SkateItems.HAT to false), FeatureShowcase.ITEMS_GLASSES_PICKUP to (SkateItems.GLASSES to true)).forEach { (name, item) ->
            val pickup = obj(name).getComponent<com.pafoid.skate.engine.ecs.components.PickupComponent>()!!
            assertEquals(item, pickup.itemId to pickup.autoPickup, name)
            assertEquals(FeatureShowcase.PICKUP_PROMPT, obj(name).getComponent<com.pafoid.skate.engine.ecs.components.InteractableComponent>()!!.promptKey)
        }
        obj(FeatureShowcase.ITEMS_CHEST).getComponent<com.pafoid.skate.engine.ecs.components.InteractableComponent>()!!.let { open ->
            assertEquals(com.pafoid.skate.engine.gameplay.interaction.Interaction.OPEN to FeatureShowcase.ITEMS_CHEST_REACH, open.actionId to open.radius, "the chest opens")
        }
        val list = scene.children.flatMap { generateSequence(listOf(it)) { l -> l.flatMap { c -> c.children }.takeIf { n -> n.isNotEmpty() } }.flatten().toList() }
            .first {
                it.getComponent<UIListComponent>() != null && it.tag != QuestJournalWidget.NAME &&
                    it.tag != ShopWidget.NAME && it.parent?.tag != QuestTrackerWidget.NAME &&
                    it.parent?.tag != CurrencyWidget.NAME
            }
            .getComponent<UIListComponent>()!!
        assertEquals(3, list.items.size)
    }

    @Test
    @Order(17)
    fun Showcase_Terrain_IslandKeepsItsRampPadAndRerollsDeterministically() {
        val island = obj(FeatureShowcase.ISLAND).getComponent<TerrainComponent>()!!
        assertEquals(96f, island.effectiveSize())
        assertEquals(3, island.biomes.size, "biomes: ${island.biomes.map { it.name }}")
        assertFalse(island.runtime.streamed, "the island keeps every chunk resident")
        val origin = start.getValue(FeatureShowcase.ISLAND)
        assertTrue(origin.z + 48f < FeatureShowcase.FLOOR_CENTER.z - FeatureShowcase.FLOOR_HALF.z, "the island overlaps the floor: $origin")

        fun heightAt(x: Float, z: Float) = island.runtime.heightField!!.heightAt(x, z)
        val padX = FeatureShowcase.ISLAND_PAD_X
        val padZ = FeatureShowcase.ISLAND_PAD_Z
        assertEquals(FeatureShowcase.ISLAND_PAD_HEIGHT, heightAt(padX, padZ), 0.05f, "pad height")

        val ramp = obj(FeatureShowcase.ISLAND_RAMP).getComponent<Transform>()!!.pos().sub(origin)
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

    /** The ray is cast down through the physics world as the skater's ground probe casts it. */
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
        val coping = obj(FeatureShowcase.COPING_LEDGE).getComponent<Transform>()!!.pos().sub(pad)
        assertEquals("coping", surfaceUnder(coping.x, coping.z).first)
        val startX = FeatureShowcase.SURFACE_LANES_X + FeatureShowcase.SURFACE_LANES.size * FeatureShowcase.SURFACE_LANE_WIDTH / 2f
        assertEquals("concrete", surfaceUnder(startX, FeatureShowcase.SURFACE_START_Z).first, "the start line is the floor")

        val skater = obj(FeatureShowcase.SURFACES_SKATER)
        val board = obj(FeatureShowcase.SURFACES_BOARD)
        assertEquals(FeatureShowcase.SURFACES_BOARD, skater.getComponent<MountRiderComponent>()!!.mountTargetName)
        assertEquals(InputSource.NONE, skater.getComponent<InputStateComponent>()!!.source, "waits for Local, like the Walker")
        listOf(skater, board).forEach { go ->
            assertEquals(BodyType.Dynamic, go.getComponent<RigidBody3D>()!!.bodyType)
            val y = go.getComponent<Transform>()!!.pos().y
            assertTrue(y > FLOOR_TOP - 0.05f && y < 1f, "${go.name} is not resting on the floor: y=$y")
        }
        val skaterAt = skater.getComponent<Transform>()!!.pos()
        assertTrue(skaterAt.distance(board.getComponent<Transform>()!!.pos()) < skater.getComponent<MountRiderComponent>()!!.range,
            "the board is within mount range")
        assertEquals(FeatureShowcase.SURFACES_SKATER, obj(FeatureShowcase.SURFACES_CAMERA).getComponent<FollowCameraComponent>()!!.targetName)
        assertTrue(FeatureShowcase.SURFACES_CAMERA in obj(FeatureShowcase.CAMERA_CYCLE).getComponent<CameraCycleComponent>()!!.cameraNames)
    }

    /** The skater and board are placed by their world poses (what the probe reads), then put back. */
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
            // (x, z, ground height), area-local
            Triple(FeatureShowcase.SAND_PIT_X, patchZ, FeatureShowcase.SURFACE_LIFT) to "sand",
            Triple(FeatureShowcase.ICE_PATCH_X, patchZ, FeatureShowcase.SURFACE_LIFT) to "ice",
            Triple(FeatureShowcase.SNOW_SLOPE_X, slopeZ, ridgeY) to "snow",
        ) + FeatureShowcase.SURFACE_LANES.mapIndexed { i, id ->
            Triple(FeatureShowcase.SURFACE_LANES_X + (i + 0.5f) * FeatureShowcase.SURFACE_LANE_WIDTH, -4f, FeatureShowcase.SURFACE_LIFT) to id
        }
        val feetAt = Vector3f(skater.getComponent<Transform>()!!.translation)
        val boardAt = Vector3f(boardObject.getComponent<Transform>()!!.translation)
        try {
            grounds.forEach { (p, id) ->
                // Two steps 0.3 m apart: a new surface counts after 0.2 m on it (border hysteresis)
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
            skater.getComponent<Transform>()!!.translation.set(feetAt)
            boardObject.getComponent<Transform>()!!.translation.set(boardAt)
        }
    }
}
