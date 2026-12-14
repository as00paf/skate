package com.pafoid.skate.templates

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.runtime.SceneScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.util.concurrent.Executors

private const val DT = 1f / 60f
private const val COMPILE_TIMEOUT_NS = 180_000_000_000L
private const val W = 87
private const val S = 83
private const val A = 65
private const val D = 68
private const val SPACE = 32
private const val R = 82
private const val H = 72

/** The bot only reads what the player sees: the marble, the hazards, the texts. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MarbleRunPlayTest {

    // Not @TempDir: copied assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("marble-run").toFile()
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
    private val world: BulletPhysics3D
    private val errors = mutableListOf<ScriptError>()

    private val input = TemplateInput(MarbleRunTemplate.instructions.withToggle(MarbleRunTemplate.inputActions))

    private val scripting: ScriptingSystem
    private val scene: Scene by lazy { createProjectAndPlay() }

    init {
        NativeLibraryLoader().loadNativeLibrary()
        world = BulletPhysics3D(mockk<DebugRenderer>(relaxed = true))
        val physics = PhysicsSystem(mockk(relaxed = true), events, physics3d = world)
        scripting = ScriptingSystem(
            logger, events,
            ScriptServices(input = input.script, physics = SceneScriptPhysics(physics.queries) { physics.gravity }, teleport = physics::teleport),
            sceneManager = sceneManager,
            projectRoot = { File(dir, "Marble") },
            compileExecutor = compiler,
        )
        listOf(GameObjectManager(), TransformSystem(), physics, PhysicsFrameSystem(physics), scripting).forEach { systems.addSystem(it) }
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

    private fun createProjectAndPlay(): Scene {
        val engine = mockk<Engine>(relaxed = true)
        every { engine.assetsManager } returns assets
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        every { engine.eventSystem } returns events
        every { engine.logger } returns logger
        every { engine.systemManager } returns systems
        every { engine.prefabsGenerator } returns PrefabsGenerator(engine)
        val created = ProjectManager(engine).createProject("Marble", dir, NewProjectSettings(template = MarbleRunTemplate.ID, copyEngineDefaults = false))
        assertTrue(created.isSuccess, created.exceptionOrNull()?.stackTraceToString())
        val scene = sceneManager.openScenes.single { it.name == MarbleRunTemplate.SCENE_NAME }
        sceneManager.switchScene(scene)
        val started = System.nanoTime()
        step(scene)
        while (scripting.isCompiling) {
            assertTrue(System.nanoTime() - started < COMPILE_TIMEOUT_NS, "marble.kts still compiling after 3 minutes")
            step(scene)
            Thread.sleep(5)
        }
        repeat(30) { step(scene) }
        assertEquals(emptyList<ScriptError>(), errors, "script errors on the first Play")
        return scene
    }

    private fun step(target: Scene) {
        systems.update(DT)
        target.isRunning = true
        target.update(DT)
    }

    /** [keys] held this frame; [press] held for this frame only. */
    private fun frame(vararg keys: Int, press: Int? = null) {
        input.releaseAll()
        input.keys.addAll(keys.toList())
        press?.let { input.keys += it }
        input.update()
        step(scene)
    }

    private fun padFrame(stickY: Float = 0f, button: Int? = null) {
        input.releaseAll()
        input.axes[GamepadConstants.AXIS_LEFT_Y] = stickY
        button?.let { input.buttons += it }
        input.update()
        step(scene)
    }


    private fun named(name: String): GameObject = scene.children.single { it.name == name }
    private val marble get() = named(MarbleRunTemplate.MARBLE).getComponent<Transform>()!!.translation
    private fun posOf(name: String) = named(name).getComponent<Transform>()!!.translation
    private fun hudText(name: String) = named("Hud").children.single { it.name == name }
    private fun key(name: String) = hudText(name).getComponent<UITextComponent>()!!.key
    private fun args(name: String) = hudText(name).getComponent<UITextComponent>()!!.args
    private fun shown(name: String) = hudText(name).getComponent<UIElementComponent>()!!.visible
    private fun level() = args("LevelText")[0].toInt()
    private fun lives() = args("LivesText")[0].toInt()
    private fun gems() = args("GemsText")[0].toInt()

    /** x across the path from the level's centre line, z along it. */
    private fun local(levelNumber: Int) = Vector3f(marble).sub((levelNumber - 1) * MarbleRunTemplate.LEVEL_SPACING, 0f, 0f)


    /** z along the path, just before each gap's edge. */
    private val jumps = mapOf(
        1 to listOf(-17.4f, -35.4f),
        2 to listOf(-39.4f),
        3 to listOf(-7.4f, -15.4f, -23.4f, -31.4f),
    )

    /** The gems' line and the safe side of the spikes. */
    private fun lane(n: Int, z: Float): Float = when {
        n == 2 && z < -12.5f && z > -18.5f -> 0.65f
        n == 2 && z < -18.5f && z > -27.5f -> -0.65f
        n == 3 && z < -32.5f && z > -48f -> -1.8f
        else -> 0f
    }

    private var lastHazard = 0f

    private fun waiting(n: Int, z: Float): Boolean {
        val zone = when (n) {
            2 -> z < -27.5f && z > -30.5f
            3 -> z < -37.5f && z > -39.5f
            else -> false
        }
        if (!zone) return false
        val hazard = if (n == 2) posOf("Crusher_2_1").y else posOf("Pusher_3_1").x - 2 * MarbleRunTemplate.LEVEL_SPACING
        val rising = hazard > lastHazard
        lastHazard = hazard
        val clear = if (n == 2) hazard > 1.6f && rising else hazard > 0.5f && rising
        return !clear
    }

    private fun playLevel(n: Int, maxSeconds: Float = 40f): Int {
        val pending = jumps.getValue(n).toMutableList()
        var frames = 0
        while (level() == n && !(shown("BannerText") && key("BannerText") == "marble.win")) {
            check(frames++ < maxSeconds / DT) { "level $n not finished in $maxSeconds s: marble at ${local(n)}, lives ${lives()}" }
            check(!(shown("BannerText") && key("BannerText") == "marble.over")) { "game over on level $n at ${local(n)}" }
            val p = local(n)
            val keys = mutableListOf<Int>()
            if (!waiting(n, p.z)) keys += W
            else if (named(MarbleRunTemplate.MARBLE).getComponent<RigidBody3D>()!!.linearVelocity.z < -0.3f) keys += S
            val want = lane(n, p.z)
            if (p.x < want - 0.12f) keys += D else if (p.x > want + 0.12f) keys += A
            var jump: Int? = null
            if (pending.isNotEmpty() && p.z <= pending.first()) {
                pending.removeAt(0)
                jump = SPACE
            }
            frame(*keys.toIntArray(), press = jump)
        }
        return frames
    }

    private fun restart() {
        frame(press = R)
        frame()
        assertEquals(1, level()); assertEquals(MarbleRunTemplate.LIVES, lives()); assertEquals(0, gems())
    }

    @Test
    fun MarbleRun_ABotPlaysThroughTheThreeLevels_CollectsTheGems_AndWins() {
        scene // compiles and starts the game
        restart()
        assertEquals(listOf("1", "Basics"), args("LevelText"))
        for (n in 1..3) {
            val frames = playLevel(n)
            println("TLG-29 level $n: ${"%.1f".format(frames * DT)} s, gems ${gems()}, lives ${lives()}")
            if (n < 3) {
                assertEquals(n + 1, level(), "level $n done: the next one starts")
                assertTrue(local(n + 1).length() < 1.5f, "the marble starts level ${n + 1} at its start: ${local(n + 1)}")
            }
        }
        assertEquals("marble.win", key("BannerText"))
        assertTrue(shown("BannerText") && shown("DetailText") && shown("HintText"), "the win screen shows")
        assertEquals(MarbleRunTemplate.LIVES, lives(), "the bot lost no life")
        assertEquals(9, gems(), "every gem collected")
        assertEquals(listOf("9", "9"), args("DetailText").drop(1))
        repeat(30) { frame() }
        val p = Vector3f(marble)
        repeat(60) { frame(W) }
        val body = named(MarbleRunTemplate.MARBLE).getComponent<RigidBody3D>()!!
        assertTrue(Vector3f(marble).sub(p).let { it.x * it.x + it.z * it.z } < 0.01f,
            "the marble stays put on the win screen: from $p to $marble, velocity ${body.linearVelocity}, spin ${body.angularVelocity}, banner ${key("BannerText")}")
        restart()
        assertTrue(local(1).length() < 1.5f, "R puts the marble back at level 1's start")
        assertTrue(!shown("BannerText"))
        assertEquals(emptyList<ScriptError>(), errors)
    }

    @Test
    fun MarbleRun_FallingAndSpikesCostLives_ThenGameOver_AndRRestarts() {
        scene
        restart()
        var frames = 0
        while (lives() == MarbleRunTemplate.LIVES) { check(frames++ < 600) { "never fell: ${local(1)}" }; frame(A) }
        assertEquals(MarbleRunTemplate.LIVES - 1, lives())
        frame()
        assertTrue(local(1).length() < 1.5f, "back at level 1's start: ${local(1)}")
        playLevel(1)
        assertEquals(2, level())
        frames = 0
        while (lives() == MarbleRunTemplate.LIVES - 1) {
            check(frames++ < 900) { "never touched the spikes: ${local(2)}" }
            val p = local(2)
            frame(*(listOf(W) + if (p.x > -0.6f) listOf(A) else emptyList()).toIntArray())
        }
        assertEquals(MarbleRunTemplate.LIVES - 2, lives(), "the spikes cost a life")
        assertEquals(2, level(), "a lost life keeps the level")
        frame()
        assertTrue(local(2).length() < 1.5f, "back at level 2's start: ${local(2)}")
        frames = 0
        while (!(shown("BannerText") && key("BannerText") == "marble.over")) { check(frames++ < 600) { "no game over: ${local(2)}" }; frame(D) }
        assertEquals(0, lives())
        assertTrue(shown("HintText"))
        restart()
        assertTrue(local(1).length() < 1.5f, "R starts again at level 1: ${local(1)}")
        assertEquals(emptyList<ScriptError>(), errors)
    }

    @Test
    fun MarbleRun_AGamepadRollsJumpsAndRestarts_ThroughTheProjectActions() {
        scene
        restart()
        repeat(30) { padFrame() }
        val start = Vector3f(marble)
        repeat(60) { padFrame(stickY = -1f) }
        assertTrue(marble.z < start.z - 1f, "stick up rolls away from the camera: from $start to $marble")
        repeat(30) { padFrame() }
        val ground = marble.y
        padFrame(button = GamepadConstants.BUTTON_A)
        var top = ground
        repeat(20) { padFrame(); top = maxOf(top, marble.y) }
        assertTrue(top > ground + 0.3f, "A jumps: from $ground up to $top")
        repeat(60) { padFrame() }
        padFrame(button = GamepadConstants.BUTTON_Y)
        padFrame()
        assertTrue(local(1).length() < 1.5f, "Y puts the marble back at level 1's start: ${local(1)}")
        assertEquals(emptyList<ScriptError>(), errors)
    }

    @Test
    fun MarbleRun_TheInstructionsHideAfterAFewSeconds_AndTheToggleShowsAndHidesThem() {
        scene
        val panel = named(Instructions.CANVAS).children.single { it.name == Instructions.PANEL }.getComponent<UIElementComponent>()!!
        repeat((13f / DT).toInt()) { frame() }
        assertFalse(panel.visible, "hidden after a few seconds")
        frame(press = H)
        frame()
        assertTrue(panel.visible, "H shows them again")
        repeat((13f / DT).toInt()) { frame() }
        assertTrue(panel.visible, "shown by the player: they stay")
        padFrame(button = GamepadConstants.BUTTON_RS)
        padFrame()
        assertFalse(panel.visible, "a right stick click hides them")
        assertEquals(emptyList<ScriptError>(), errors)
    }
}
