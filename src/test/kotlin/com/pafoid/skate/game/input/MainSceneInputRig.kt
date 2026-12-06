package com.pafoid.skate.game.input

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EngineWiring
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.InputSampleSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.InputSchemeMode
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.input.RawInput
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.input.listeners.GamepadConstants as Pad
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.game.player.SkateCharacter
import com.pafoid.skate.game.player.SkateGameplay
import com.pafoid.skate.game.player.skater
import com.pafoid.skate.templates.createDefaultScenes
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector2f
import org.joml.Vector3f
import java.io.File

/**
 * GPL-47: a new project's MainScene, decoded from disk and played on real Bullet physics, driven through the engine's
 * real input path (action map with the character, interaction, UI and skate presets, INP-20 scheme tracker, reader,
 * context stack, `InputSampleSystem`, the skate and character systems) by a scripted keyboard or gamepad.
 */
class MainSceneInputRig(val device: InputScheme, scheme: ControlScheme) : AutoCloseable {

    /** The physical controls this frame. Sticks are logical (+y = up); triggers 0..1. */
    class Controls {
        val keys = mutableSetOf<Int>()
        val buttons = mutableSetOf<Int>()
        val left = Vector2f()
        val right = Vector2f()
        var leftTrigger = 0f
        var rightTrigger = 0f

        fun clear() { keys.clear(); buttons.clear(); left.zero(); right.zero(); leftTrigger = 0f; rightTrigger = 0f }
    }

    private inner class Raw : RawInput {
        override fun isKeyDown(key: Int) = key in controls.keys
        override fun wasKeyPressed(key: Int) = key in controls.keys
        override fun isMouseButtonDown(button: Int) = false
        override fun wasMouseButtonPressed(button: Int) = false
        override fun mouseX() = 0f
        override fun mouseY() = 0f
        override fun mouseDeltaX() = 0f
        override fun mouseDeltaY() = 0f
        override fun scrollY() = 0f
        override fun isGamepadConnected(pad: Int) = true
        // GLFW (XInput order): stick up is negative, triggers rest at -1.
        override fun gamepadAxis(axis: Int, pad: Int) = when (axis) {
            Pad.AXIS_LEFT_X -> controls.left.x
            Pad.AXIS_LEFT_Y -> -controls.left.y
            Pad.AXIS_RIGHT_X -> controls.right.x
            Pad.AXIS_RIGHT_Y -> -controls.right.y
            Pad.AXIS_LEFT_TRIGGER -> controls.leftTrigger * 2f - 1f
            Pad.AXIS_RIGHT_TRIGGER -> controls.rightTrigger * 2f - 1f
            else -> 0f
        }
        override fun isGamepadButtonDown(button: Int, pad: Int) = button in controls.buttons
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = button in controls.buttons
    }

    val controls = Controls()
    private val dir: File = kotlin.io.path.createTempDirectory("gpl47").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }
    private val physics = PhysicsSystem(debug, physics3d = world)
    val schemes = InputSchemeTracker(if (device == InputScheme.GAMEPAD) InputSchemeMode.GAMEPAD else InputSchemeMode.KEYBOARD_MOUSE)
    val map: ActionMap = UiNavigationActions.register(ActionMap())
    val reader: ActionInputReader
    private val sampler: InputSampleSystem
    private val probe: GroundProbeSystem
    private val chain: CharacterSystemsChain
    val scene: Scene
    val go: GameObject
    val skater: SkateCharacter get() = go.skater
    val dt = 1f / 60f

    init {
        SkateGameplay.register()
        SkateControls.select(scheme.id)
        EngineWiring.registerInteraction()
        CharacterActions.register(map)
        ActionPresets.applyTo(map)
        reader = ActionInputReader(Raw(), map, schemes = schemes)
        sampler = InputSampleSystem(reader, contexts = reader.contexts, actionMap = map)
        scene = loadMainScene()
        go = scene.children.single { it.name == "Skater" }
        probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        chain = CharacterSystemsChain(cameras, sampler).init(scene)
        sampler.init(scene)
        scene.start()
        scene.isRunning = true
        frames(30) // lands and settles at the spawn
    }

    private fun loadMainScene(): Scene {
        val serializer = Serializer()
        val logger = LoggerService()
        val systems = SystemManager()
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
            every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
            every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        }
        val sceneManager = SceneManager(assets, EventSystem(), serializer, systems, logger)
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
        val text = File(scenesDir, "${PrefabsGenerator.DEFAULT_SCENE}.scene").readText()
        return serializer.decodeFile<Scene?>(FileKind.SCENE, text)!!.also { sceneManager.openScenes(listOf(it)) }
    }

    /** Runs [n] frames, setting the controls with [set] before each one (cleared first). */
    fun frames(n: Int, set: Controls.() -> Unit = {}) = repeat(n) {
        controls.clear()
        controls.set()
        reader.update()
        sampler.update(dt)
        physics.fixedUpdate(dt)
        probe.fixedUpdate(dt)
        chain.update(dt)
    }

    /** Clears the controls for [n] frames (sticks back to the centre, everything released). */
    fun idle(n: Int = 1) = frames(n)

    val body: RigidBody3D get() = go.getComponent<RigidBody3D>()!!
    val position: Vector3f get() = body.getWorldPosition()
    val speed: Float get() = body.linearVelocity.let { Vector2f(it.x, it.z).length() }
    val yaw: Float get() = MotionMath.yawOfRotation(body.getRotation())

    /** Moves the skater (and its board when riding) to open floor at [x], [z], facing +Z, at rest. */
    fun placeAt(x: Float, z: Float) {
        body.rawBody?.setLocation(Vector3f(x, 0.1f, z))
        body.setRotation(Quaternionf())
        body.linearVelocity = Vector3f()
        body.angularVelocity = Vector3f()
    }

    override fun close() {
        SkateControls.select(ControlSchemes.DEFAULT.id)
        world.destroy()
        runCatching { dir.deleteRecursively() }
    }
}
