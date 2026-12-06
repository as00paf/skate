package com.pafoid.skate.game.samples

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.runtime.SceneScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.templates.createWithShowcase
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.lwjgl.glfw.GLFW.GLFW_KEY_B
import org.lwjgl.glfw.GLFW.GLFW_KEY_I
import org.lwjgl.glfw.GLFW.GLFW_KEY_K
import org.lwjgl.glfw.GLFW.GLFW_KEY_L
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.atan2

/**
 * SCR-12 (human test of round 45a): the Feature Showcase car is driven the way the human drives it. A new project is
 * created, the showcase is loaded from disk and played with real Bullet physics and the real [ScriptingSystem], which
 * compiles `ShowcaseVehicle.kts` on a background thread as in the editor. Keys are held through the project's own
 * input actions file, so a wrong default binding fails here too.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FeatureShowcaseDrivingTest {

    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("showcase-drive").toFile()
    private val serializer = Serializer()
    private val logger = LoggerService()
    private val events = EventSystem()
    private val systems = SystemManager()
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = 1 } }
    }
    private val sceneManager = SceneManager(assets, events, serializer, systems, logger)
    private val compiler = Executors.newSingleThreadExecutor { r -> Thread(r, "test-script-compiler").apply { isDaemon = true } }
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world: BulletPhysics3D
    private val errors = mutableListOf<ScriptError>()

    /** Keys the "player" holds, mapped through the project's actions file like the real input reader. */
    private val held = mutableSetOf<Int>()
    private lateinit var actions: ProjectActionSet
    private val input = object : ScriptInput {
        override fun isKeyDown(key: Int) = key in held
        override fun isKeyPressed(key: Int) = false
        override fun isKeyReleased(key: Int) = false
        override fun isMouseButtonDown(button: Int) = false
        override fun action(name: String): Float = (actions.action(name)?.defaults.orEmpty())
            .filterIsInstance<ActionBinding.Key>().filter { it.key in held }.sumOf { it.scale.toDouble() }.toFloat()
            .coerceIn(-1f, 1f)
        override fun isActionDown(name: String) = action(name) != 0f
    }

    private val scripting: ScriptingSystem
    private lateinit var scene: Scene
    private lateinit var car: GameObject
    private var compileSeconds = 0.0

    init {
        NativeLibraryLoader().loadNativeLibrary()
        world = BulletPhysics3D(debug)
        val physics = PhysicsSystem(debug, events, physics3d = world)
        scripting = ScriptingSystem(
            logger, events,
            ScriptServices(input = input, physics = SceneScriptPhysics(physics.queries) { physics.gravity }),
            sceneManager = sceneManager,
            projectRoot = { File(dir, "Drive") },
            compileExecutor = compiler,
        )
        listOf(GameObjectManager(), TransformSystem(), physics, PhysicsFrameSystem(physics), scripting)
            .forEach { systems.addSystem(it) }
        systems.start()
        events.subscribe<ScriptErrorEvent> { errors += it.error }
    }

    private fun createProjectAndPlay() {
        val engine = mockk<Engine>(relaxed = true)
        every { engine.assetsManager } returns assets
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        every { engine.eventSystem } returns events
        every { engine.logger } returns logger
        every { engine.systemManager } returns systems
        every { engine.prefabsGenerator } returns PrefabsGenerator(engine)

        val project = ProjectManager(engine).createWithShowcase(engine, serializer, "Drive", dir)
        assertTrue(project.isSuccess, project.exceptionOrNull()?.stackTraceToString())
        actions = ProjectActionSet.fromJson(File(dir, "Drive/${ProjectActionSet.DEFAULT_PATH}").readText())
        scene = sceneManager.openScenes.single { it.name == FeatureShowcase.SCENE_NAME }
        sceneManager.switchScene(scene)
        car = scene.children.single { it.name == FeatureShowcase.VEHICLE_CAR }

        // Press Play right away, as the human did: the first frames run while the script still compiles.
        val started = System.nanoTime()
        frame()
        while (scripting.isCompiling) {
            assertTrue(System.nanoTime() - started < COMPILE_TIMEOUT_NS, "ShowcaseVehicle.kts still compiling after 3 minutes")
            frame()
            Thread.sleep(5)
        }
        compileSeconds = (System.nanoTime() - started) / 1e9
        frame()
        seconds(1f) // the car drops onto its suspension
    }

    @AfterAll
    fun cleanup() {
        runCatching { systems.destroy() }
        runCatching { world.destroy() }
        compiler.shutdownNow()
        runCatching { dir.deleteRecursively() }
    }

    private fun frame() {
        systems.update(DT)
        scene.isRunning = true
        scene.update(DT)
    }

    private fun seconds(s: Float) = repeat((s / DT).toInt()) { frame() }

    private fun hold(vararg keys: Int, s: Float) {
        held.clear(); held.addAll(keys.toList())
        seconds(s)
        held.clear()
    }

    private val body get() = car.getComponent<RigidBody3D>()!!
    private val position get() = body.getWorldPosition()
    private val speed get() = body.linearVelocity.length()
    private val yawDegrees: Float
        get() {
            val f = Vector3f(0f, 0f, 1f).rotate(body.getRotation())
            return Math.toDegrees(atan2(f.x, f.z).toDouble()).toFloat()
        }

    @Test
    fun Showcase_Vehicle_FreshProject_ScriptCompilesThenDrivesBrakesStopsAtTheBarrierAndTurns() {
        createProjectAndPlay()
        assertEquals(emptyList<ScriptError>(), errors, "script errors on the first Play")
        assertTrue(car.getComponent<ScriptComponent>()!!.path.endsWith(FeatureShowcase.VEHICLE_SCRIPT))
        val vehicle = car.getComponent<VehicleComponent>()!!
        assertTrue(vehicle.wheelStates.all { it.grounded }, "car is not resting on its four wheels")

        // Throttle: I for 1 s gets the car to a few metres per second (the front barrier is 5 m away).
        val start = position
        hold(GLFW_KEY_I, s = 1f)
        val driven = position.distance(start)
        val topSpeed = speed
        println("SCR-12 drive: compile ${"%.1f".format(compileSeconds)} s, ${"%.2f".format(driven)} m in 1 s, ${"%.2f".format(topSpeed)} m/s")
        assertTrue(driven > 1.5f, "I for 1 s moved the car only $driven m")
        assertTrue(topSpeed in 2f..MAX_TOY_SPEED, "speed after 1 s of I: $topSpeed m/s")

        // Brake: B stops it within a second.
        hold(GLFW_KEY_B, s = 1f)
        println("SCR-12 brake: ${"%.2f".format(speed)} m/s after 1 s of B")
        assertTrue(speed < 0.3f, "B for 1 s left the car at $speed m/s")

        // Assist: I held straight at the front barrier stops short of it and turns the barrier red.
        val barrier = scene.children.single { it.name == FeatureShowcase.VEHICLE_BARRIER_FRONT }
        val face = barrier.getComponent<Transform>()!!.translation.z - FeatureShowcase.VEHICLE_BARRIER_HALF_DEPTH
        hold(GLFW_KEY_I, s = 5f)
        val bumper = position.z + FeatureShowcase.VEHICLE_HALF_LENGTH
        println("SCR-12 assist: bumper at ${"%.2f".format(bumper)}, barrier face at ${"%.2f".format(face)}, ${"%.2f".format(speed)} m/s")
        assertTrue(speed < 0.3f, "assist did not stop the car: $speed m/s")
        assertTrue(bumper < face, "the car drove into the barrier: bumper $bumper, face $face")
        val colour = barrier.getComponent<RenderComponent>()!!.material!!.baseColor
        assertTrue(colour.y < 0.5f, "the barrier ahead did not turn red: $colour")

        // Steering: back off with K, then I + L for 2 s turns it visibly.
        hold(GLFW_KEY_K, s = 1.5f)
        val yaw = yawDegrees
        hold(GLFW_KEY_I, GLFW_KEY_L, s = 2f)
        val turn = wrap(yawDegrees - yaw)
        println("SCR-12 steer: turned ${"%.0f".format(turn)} degrees in 2 s")
        // L steers right: facing +Z, the driver's right is -X, so the heading swings towards -X (yaw decreases).
        assertTrue(turn < -45f, "I + L for 2 s should turn the car right by over 45 degrees, turned $turn")
        assertEquals(emptyList<ScriptError>(), errors)
    }

    private fun wrap(d: Float): Float = ((d + 540f) % 360f) - 180f

    private companion object {
        const val DT = 1f / 60f
        const val COMPILE_TIMEOUT_NS = 180_000_000_000L
        /** The script's maxSpeed default (4 m/s) plus a little overshoot. */
        const val MAX_TOY_SPEED = 4.5f
    }
}
