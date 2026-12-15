package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.MountFollowSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.ik.FootIkBinder
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.templates.createDefaultScenes
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import com.pafoid.skate.engine.ecs.components.SkateStateComponent

/**
 * Foot IK bone lengths in MainScene: a new project's MainScene, saved and decoded from disk, opened with the real James model, its
 * real clips and skater controller, on real Bullet physics, played through the character, animation and foot IK
 * systems in the engine's order. The skater walks, gets on the board and pushes off; on every frame the thigh, shin
 * and foot keep their bind lengths and IK never pulls a leg straight.
 */
class MainSceneFootIkPoseTest {

    private val dir: File = kotlin.io.path.createTempDirectory("ani59").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }
    private val serializer = Serializer()

    @AfterEach
    fun cleanup() {
        world.destroy()
        runCatching { dir.deleteRecursively() }
    }

    private fun engineFile(path: String) = File(path.replace("engine:", "assets/"))

    private val james by lazy { AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb") }
    private val clips = HashMap<String, Animation>()

    /** The engine's assets from the repository: the real James model, clips and controllers; stand-ins for the rest. */
    private fun assets(): AssetsManager = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers {
            val path: String = firstArg()
            if (path.endsWith("james.glb")) james else `3dModel`(path, skeleton = Skeleton(Bone(0, "root"), 1))
        }
        every { it.loadAnimationSync(any()) } answers {
            val path: String = firstArg()
            clips.getOrPut(path) {
                engineFile(path).takeIf { f -> f.isFile }?.let { f -> AnimationLoader().loadAnimations(f.path).firstOrNull() }
                    ?: Animation("clip", emptyList(), 1f, path)
            }
        }
        val paths = mockk<AssetPaths>(relaxed = true).also { p -> every { p.localPath(any()) } answers { engineFile(firstArg()).path } }
        every { it.paths } returns paths
        every { it.readText(any()) } answers { engineFile(firstArg()).takeIf { f -> f.isFile }?.readText() ?: "" }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
    }

    private fun openMainScene(physics: PhysicsSystem): Scene {
        val logger = LoggerService()
        val systems = SystemManager()
        val assets = assets()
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

    private val sides = listOf("Left", "Right")
    private fun segments(side: String) =
        listOf("${side}UpLeg" to "${side}Leg", "${side}Leg" to "${side}Foot", "${side}Foot" to "${side}ToeBase")

    @Test
    fun MainScene_WalkThenPush_LegBonesKeepTheirLength_AndNoLegLocksStraight() {
        val physics = PhysicsSystem(debug, physics3d = world)
        val scene = openMainScene(physics)
        val skater = scene.children.single { it.name == "Skater" }
        val skeleton = skater.getComponent<SkeletonComponent>()!!.pose.skeleton
        assertTrue(skeleton.getBoneByName("LeftUpLeg") != null, "the real James rig is loaded")
        val animator = skater.getComponent<Animator>()!!
        assertTrue(animator.stateMachine != null, "the skater controller is built from the real clips")

        val parents = IkPass.parentsOf(skeleton)
        fun position(locals: Array<Matrix4f>, name: String) =
            IkSolvers.globalOf(parents, locals, skeleton.getBoneByName(name)!!.index).getTranslation(Vector3f())
        val bind = Array(skeleton.boneCount) { Matrix4f() }.also { b -> skeleton.getAllBones().forEach { b[it.index].set(it.bindLocalTransform) } }
        val bindLengths = sides.associateWith { s -> segments(s).map { (a, b) -> position(bind, a).distance(position(bind, b)) } }

        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)
        val follow = MountFollowSystem().also { it.init(scene) }
        val transforms = TransformSystem().also { it.init(scene) }
        val animation = AnimationSystem().also { it.init(scene) }
        val footIk = FootIkSystem(physics.groundQueries).also { it.init(scene) }
        scene.start()
        scene.isRunning = true
        val dt = 1f / 60f
        val ik = skater.getComponent<FootIkComponent>()!!
        var ikFrames = 0
        var deckFrames = 0
        fun frames(n: Int, what: String) = repeat(n) { f ->
            physics.fixedUpdate(dt)
            probe.fixedUpdate(dt)
            chain.update(dt)
            follow.update(dt)
            transforms.update(dt)
            animation.update(dt)
            val pose = skater.getComponent<SkeletonComponent>()!!.pose.localTransforms
            val clipOnly = animator.ik.sourcePose
            for (side in sides) {
                segments(side).zip(bindLengths.getValue(side)).forEach { (bones, length) ->
                    assertEquals(length, position(pose, bones.first).distance(position(pose, bones.second)), 1e-3f,
                        "$what frame $f: ${bones.first}-${bones.second} keeps its length")
                }
                fun reach(locals: Array<Matrix4f>) = position(locals, "${side}UpLeg").distance(position(locals, "${side}Foot")) /
                    (bindLengths.getValue(side)[0] + bindLengths.getValue(side)[1])
                // No IK this frame (no source pose): the pose is the clip's own.
                val start = maxOf(1f - FootIkBinder.LEG_SOFTNESS, reach(clipOnly ?: pose))
                val ceiling = start + IkSolvers.SOFT_EASE * (1f - start)
                assertTrue(reach(pose) <= ceiling + 1e-3f, "$what frame $f: $side leg pulled straight (${reach(pose)} of its reach)")
            }
            if (ik.legStates.any { it.weight > 0f }) ikFrames++
            if (ik.legStates.any { it.deckWeight > 0f }) deckFrames++
            footIk.update(dt)
        }
        val input = skater.getComponent<InputStateComponent>()!!

        frames(30, "landing")
        input.moveDirection.set(0f, 0.4f)
        frames(60, "walking")
        val onFoot = skater.getComponent<LocomotionComponent>()!!.state
        assertTrue(onFoot == LocomotionState.WALK || onFoot == LocomotionState.RUN, "walking: $onFoot")
        input.moveDirection.set(0f, 0f)
        frames(40, "stopping")
        skater.skater.mounted = true
        input.moveDirection.set(0f, 1f)
        frames(120, "pushing")
        val riding = skater.getComponent<SkateStateComponent>()!!.state
        assertTrue(riding == SkateState.PUSH || riding == SkateState.RIDE, "riding after pushing: $riding")
        assertTrue(skater.getComponent<MountRiderComponent>()!!.mounted)
        assertTrue(ikFrames > 0, "foot IK planted the feet on foot")
        assertTrue(deckFrames > 0, "the deck lock held the feet on the board")
    }
}
