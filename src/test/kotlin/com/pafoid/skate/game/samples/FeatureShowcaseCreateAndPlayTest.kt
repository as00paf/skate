package com.pafoid.skate.game.samples

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.runtime.ReaderScriptInput
import com.pafoid.skate.engine.scripting.runtime.SceneScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.lwjgl.glfw.GLFW.GLFW_KEY_I
import org.lwjgl.glfw.GLFW.GLFW_KEY_P
import org.lwjgl.glfw.GLFW.GLFW_PRESS
import org.lwjgl.glfw.GLFW.GLFW_RELEASE
import java.io.File
import java.util.concurrent.Executors

/**
 * SCR-12 (human test of round 45a, second report): in the session that CREATES a Feature Showcase project, Play ran no
 * project action at all (the car ignored I/J/K/L/B, `[UI] InputController` never counted P); after a reopen it worked.
 *
 * This goes through the editor's create path, not a reopen: an editor started with no project (systems started, no
 * scene loaded yet), then [ProjectManager.createProject] with the showcase template, then Play. Input is the real
 * [InputSystem] fed through the GLFW key callback, scripts get it through [ReaderScriptInput] as in `Engine`.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FeatureShowcaseCreateAndPlayTest {

    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("showcase-create").toFile()
    private val serializer = Serializer()
    private val logger = LoggerService()
    private val events = EventSystem(logger)
    private val systems = SystemManager()
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = 1 } }
    }
    private val sceneManager = SceneManager(assets, events, serializer, systems, logger)
    private val keys = InputProvider(logger)
    private val compiler = Executors.newSingleThreadExecutor { r -> Thread(r, "test-script-compiler").apply { isDaemon = true } }
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world: BulletPhysics3D
    private val errors = mutableListOf<ScriptError>()
    private lateinit var scene: Scene

    init {
        NativeLibraryLoader().loadNativeLibrary()
        world = BulletPhysics3D(debug)
        val physics = PhysicsSystem(debug, events, physics3d = world)
        // As Engine.createInputSystem: project actions are read from the open project through the asset paths.
        val input = InputSystem(keys, events, readText = { serializer.assetPaths.readText(it) }, warn = { logger.log(it) })
        val scripting = ScriptingSystem(
            logger, events,
            ScriptServices(input = ReaderScriptInput(input.reader), physics = SceneScriptPhysics(physics.queries) { physics.gravity }),
            sceneManager = sceneManager,
            projectRoot = { serializer.assetPaths.projectRoot },
            compileExecutor = compiler,
        )
        listOf(GameObjectManager(), TransformSystem(), input, physics, PhysicsFrameSystem(physics), scripting)
            .forEach { systems.addSystem(it) }
        // The editor on its start screen: systems started, no project and no scene yet.
        systems.start()
        events.subscribe<ScriptErrorEvent> { errors += it.error }
    }

    @AfterAll
    fun cleanup() {
        runCatching { systems.destroy() }
        runCatching { world.destroy() }
        compiler.shutdownNow()
        runCatching { dir.deleteRecursively() }
    }

    /** One editor frame in Play (Engine.updateRunningState: systems, the scene, then the input end of frame). */
    private fun frame() {
        systems.update(DT)
        scene.isRunning = true
        scene.update(DT)
        keys.endFrame()
    }

    private fun key(key: Int, action: Int) = keys.keyListener.keyCallback(0L, key, 0, action, 0)

    @Test
    fun NewShowcaseProject_FirstPlayWithoutReopen_ScriptsReadTheProjectActions() {
        val engine = mockk<Engine>(relaxed = true)
        every { engine.assetsManager } returns assets
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        every { engine.eventSystem } returns events
        every { engine.logger } returns logger
        every { engine.systemManager } returns systems
        every { engine.prefabsGenerator } returns PrefabsGenerator(engine)

        val created = ProjectManager(engine).createProject("Fresh", dir, NewProjectSettings(template = FeatureShowcaseTemplate.ID))
        assertTrue(created.isSuccess, created.exceptionOrNull()?.stackTraceToString())
        scene = sceneManager.currentScene!!
        assertEquals(FeatureShowcase.SCENE_NAME, scene.name)
        val car = scene.children.single { it.name == FeatureShowcase.VEHICLE_CAR }
        val label = generateSequence(listOf<com.pafoid.skate.engine.ecs.GameObject>(scene)) { level -> level.flatMap { it.children }.ifEmpty { null } }
            .flatten().single { it.name == FeatureShowcase.INPUT_LABEL }.getComponent<UITextComponent>()!!

        // Press Play and wait for the scripts, then let the car settle.
        val started = System.nanoTime()
        frame()
        val scripting = systems.getSystem<ScriptingSystem>()!!
        while (scripting.isCompiling) {
            assertTrue(System.nanoTime() - started < 180_000_000_000L, "scripts still compiling after 3 minutes")
            frame()
            Thread.sleep(5)
        }
        repeat(60) { frame() }
        assertEquals(emptyList<ScriptError>(), errors)

        // P: ShowcaseInput.kts counts presses of the project action showcase.ping.
        key(GLFW_KEY_P, GLFW_PRESS); frame(); frame()
        key(GLFW_KEY_P, GLFW_RELEASE); frame()
        assertEquals(listOf("1"), label.args, "P did not reach ShowcaseInput.kts through showcase.ping")

        // I: ShowcaseVehicle.kts drives the car through showcase.drive.
        val body = car.getComponent<RigidBody3D>()!!
        val start = body.getWorldPosition()
        key(GLFW_KEY_I, GLFW_PRESS)
        repeat(60) { frame() }
        key(GLFW_KEY_I, GLFW_RELEASE)
        val moved = body.getWorldPosition().distance(start)
        assertTrue(moved > 1.5f, "I for 1 s moved the car $moved m")
        assertEquals(emptyList<ScriptError>(), errors)
    }

    private companion object {
        const val DT = 1f / 60f
    }
}
