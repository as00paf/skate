package com.pafoid.skate.game.player

import com.pafoid.skate.templates.createDefaultScenes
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
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.game.prefabs.Skater
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * GPL-06 on the human's path: the default project is generated and saved, MainScene is decoded from disk and opened
 * with real Bullet physics, then played. The skater's ground probe reports the grindable ledge, and its behavior
 * (from the saved PlayerController) drives the skater controller (rebuilt on a humanoid test rig) into a grind.
 */
class SkateAnimationFromDiskTest {

    private val dir: File = kotlin.io.path.createTempDirectory("gpl06").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }

    @AfterEach
    fun cleanup() {
        world.destroy()
        runCatching { dir.deleteRecursively() }
    }

    private fun loadMainScene(physics: PhysicsSystem): Scene {
        val serializer = Serializer()
        val logger = LoggerService()
        val events = EventSystem()
        val systems = SystemManager()
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
            every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
            every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        }
        val sceneManager = SceneManager(assets, events, serializer, systems, logger)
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

    @Test
    fun DefaultScene_FromDisk_LedgeIsGrindableUnderfootAndDrivesTheGrindState() {
        SkateGameplay.register()
        val physics = PhysicsSystem(debug, physics3d = world)
        val scene = loadMainScene(physics)
        val skater = scene.children.single { it.name == "Skater" }
        val ledge = scene.children.single { it.name.endsWith("_Ledge") }
        val controller = skater.getComponent<PlayerController>()!!
        val ground = skater.getComponent<GroundStateComponent>()!!
        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        scene.start()

        // On the floor at the spawn: nothing grindable underfoot.
        repeat(5) { physics.fixedUpdate(1f / 60f); probe.fixedUpdate(1f / 60f) }
        assertNull(ground.groundTag)

        // Feet just above the ledge top (0.5 m): the probe reports its tag.
        val top = ledge.getComponent<Transform>()!!.translation
        skater.getComponent<Transform>()!!.translation.set(top.x, 0.55f, top.z)
        physics.teleport(skater)
        physics.fixedUpdate(1f / 60f)
        probe.fixedUpdate(1f / 60f)
        assertEquals(PrefabsGenerator.GRINDABLE_TAG, ground.groundTag)

        // The saved skater's behavior and controller, driven with that probe result.
        val behavior = skater.skater
        val loadedAnimator = skater.getComponent<Animator>()!!
        assertEquals(Skater.CONTROLLER_PATH, loadedAnimator.controllerPath)
        // GPL-40f: the saved skater keeps its blend times on its animation component.
        val animation = skater.getComponent<CharacterAnimationComponent>()!!
        assertEquals(SkateControllerConfig().blendTimes, animation.blendTimes)
        val animator = SkateAnimationPipelineTest.animator()
        behavior.mounted = true
        fun frame(input: CharacterInput) {
            behavior.animate(behavior.update(input, 1f / 60f), animation, animator)
            animator.stateMachine!!.update(1f / 60f)
        }
        repeat(30) { frame(CharacterInput(horizontalSpeed = 4f)) }
        repeat(30) { frame(CharacterInput(horizontalSpeed = 4f, groundTag = ground.groundTag)) }

        assertEquals("GRIND", behavior.state)
        assertEquals("grind", animator.stateMachine!!.currentState)
        assertTrue(animator.parameters!!.getFloat("speed") > 3f)
    }

    /**
     * GPL-40f on the human's path: MainScene as a new project saves it, then Play. The saved Skater walks and rides
     * through the real systems (skate intent and state, locomotion, motion, `CharacterAnimationSystem`), and its
     * animation component, saved with the prefab, drives the skater controller (on a humanoid test rig).
     */
    @Test
    fun DefaultScene_FromDisk_SkaterWalksAndRidesThroughTheAnimationSystems() {
        SkateGameplay.register()
        val physics = PhysicsSystem(debug, physics3d = world)
        val scene = loadMainScene(physics)
        val skater = scene.children.single { it.name == "Skater" }
        val animation = skater.getComponent<CharacterAnimationComponent>()
        assertNotNull(animation, "the saved Skater has its animation component")
        assertEquals(SkateControllerConfig().blendTimes, animation!!.blendTimes)
        skater.removeComponent<Animator>()
        val animator = SkateAnimationPipelineTest.animator().also { skater.addComponent(it) }
        val machine = animator.stateMachine!!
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
            machine.update(dt)
        }
        fun controllerState() = machine.nextState ?: machine.currentState

        frames(30) // lands and settles at the spawn
        skater.getComponent<InputStateComponent>()!!.moveDirection.set(0f, 0.4f)
        frames(60)
        assertEquals("WALK", animation.state)
        assertEquals("walking", controllerState())

        skater.getComponent<InputStateComponent>()!!.moveDirection.set(0f, 0f)
        skater.skater.mounted = true
        frames(60)
        // Still rolling from the walk: the riding state's clip from the saved riding map reaches the controller.
        val riding = skater.getComponent<SkateStateComponent>()!!
        assertEquals(riding.state.name, animation.state)
        assertTrue(riding.state == SkateState.RIDE || riding.state == SkateState.IDLE, "a riding state: ${riding.state}")
        assertEquals(riding.animations[animation.state], controllerState())
        assertEquals(SkateStateComponent.ANIMATION_PARAMETERS.map { it.name }.toSet(), animation.floats.keys, "every published parameter written")
        assertEquals(animation.floats["speed"], animator.parameters!!.getFloat("speed"))
    }
    /**
     * GPL-40g (ANI-34) on the human's path: the Skater of a new project's MainScene carries its FootIkComponent, saved
     * and reloaded with its tuning. Played on the scene's real floor, the feet are planted while it stands, and they
     * stay on the floor while it walks (ANI-50: foot IK fades out only when running).
     */
    @Test
    fun DefaultScene_FromDisk_SkaterPlantsItsFeetStandingAndWalksAsAuthored() {
        SkateGameplay.register()
        val physics = PhysicsSystem(debug, physics3d = world)
        val scene = loadMainScene(physics)
        val skater = scene.children.single { it.name == "Skater" }
        val footIk = skater.getComponent<FootIkComponent>()
        assertNotNull(footIk, "the saved Skater has foot IK")
        assertTrue(footIk!!.enabled)
        assertEquals(FootIkComponent().activeBelowSpeed, footIk.activeBelowSpeed)
        assertEquals(LegIk.humanoid(), footIk.legs)

        // A tuned value survives saving the scene (the inspector edits the saved fields).
        footIk.hipDrop = 0.4f
        val reloaded = Serializer().let { it.decodeFile<Scene?>(FileKind.SCENE, it.encodeFile(FileKind.SCENE, scene))!! }
        assertEquals(0.4f, reloaded.children.single { it.name == "Skater" }.getComponent<FootIkComponent>()!!.hipDrop)
        footIk.hipDrop = 1f

        // The loader's stub model has no legs: give the Skater a humanoid rig (bind pose) to plant.
        skater.removeComponent<SkeletonComponent>()
        skater.addComponent(SkeletonComponent(SkeletonPose(TestHumanoid.skeleton())))
        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)
        val transforms = TransformSystem().also { it.init(scene) }
        val animation = AnimationSystem().also { it.init(scene) }
        val feet = FootIkSystem(physics.groundQueries).also { it.init(scene) }
        // Copies the settled bodies into their Transforms each frame, as in the engine.
        val physicsFrame = PhysicsFrameSystem(physics).also { it.init(scene) }
        scene.start()
        scene.isRunning = true
        val dt = 1f / 60f
        fun frames(n: Int) = repeat(n) {
            physics.fixedUpdate(dt)
            probe.fixedUpdate(dt)
            chain.update(dt)
            physicsFrame.update(dt)
            animation.update(dt)
            transforms.update(dt)
            feet.update(dt)
        }
        val rig = skater.getComponent<Animator>()!!.ik

        frames(40) // lands and settles at the spawn
        assertEquals(1f, footIk.appliedWeight, "standing: full foot IK")
        assertEquals(listOf("mixamorig:LeftFoot", "mixamorig:RightFoot"), rig.twoBone.filter { it.relative }.map { it.endBone })
        assertTrue(footIk.legStates.all { it.valid && it.weight == 1f }, "both feet on the floor")
        assertTrue(footIk.legStates.all { kotlin.math.abs(it.offset) < 0.03f }, "flat floor: the feet barely move ${footIk.legStates.map { it.offset }}")

        skater.getComponent<InputStateComponent>()!!.moveDirection.set(0f, 0.6f)
        frames(60)
        // ANI-50: foot IK stays on while walking (stairs need the GPL-54 lookahead); only running fades it out.
        assertTrue(footIk.speed > 1f && footIk.speed < footIk.activeBelowSpeed, "walking at ${footIk.speed} m/s")
        assertFalse(footIk.frozen, "walking: the targets follow the ground")
        assertEquals(1f, footIk.appliedWeight, "walking: full foot IK")
        assertTrue(footIk.legStates.all { kotlin.math.abs(it.offset) < 0.03f }, "flat floor: the feet barely move ${footIk.legStates.map { it.offset }}")
    }
}
