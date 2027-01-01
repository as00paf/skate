package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.MountFollowSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.input.SkateTrickInput
import com.pafoid.skate.engine.gameplay.skate.player.DEFAULT_SKATE_ANIMATIONS
import com.pafoid.skate.engine.gameplay.skate.player.DEFAULT_SKATE_BLEND_TIMES
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.io.File

class SkateClipStage(stance: PreferredStance, slopeDegrees: Float) : AutoCloseable {
    private val dir = kotlin.io.path.createTempDirectory("skateclips").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }
    private val physics = PhysicsSystem(debug, physics3d = world)
    private val scene = DiskSceneRig(dir, RepoSkaterAssets().manager())
        .load(running = listOf(GameObjectManager(), TransformSystem(), physics))
    private val skater = scene.children.single { it.name == "Skater" }
    private val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
    private val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
    private val chain = CharacterSystemsChain(cameras).init(scene)
    private val afterwards = listOf(
        PhysicsFrameSystem(physics), AnimationSystem(), MountFollowSystem(), TransformSystem(),
        FootIkSystem(physics.groundQueries),
    ).onEach { it.init(scene) }

    val skate = skater.requireComponent<SkateStateComponent>()
    val rider = skater.requireComponent<MountRiderComponent>()
    val character: SkateCharacter get() = SkateCharacter.of(skater).orFail()
    val animator = skater.requireComponent<Animator>()
    val pose get() = skater.requireComponent<SkeletonComponent>().pose
    val body = skater.requireComponent<RigidBody3D>()
    val model: Matrix4f get() = skater.requireComponent<Transform>().worldMatrix
    val board: Matrix4f get() = scene.findByName(rider.mountTargetName, skater).orFail<GameObject>()
        .requireComponent<Transform>().worldMatrix
    private val parents = IkPass.parentsOf(pose.skeleton)

    init {
        skate.animations = DEFAULT_SKATE_ANIMATIONS + ("KICKFLIP" to "kickflip")
        skate.preferredStance = stance
        skater.requireComponent<CharacterAnimationComponent>().blendTimes =
            DEFAULT_SKATE_BLEND_TIMES + mapOf("kickflip" to 0.08f, "kickflip_land" to 0.02f)
        scene.start()
        scene.isRunning = true
        animator.controllerPath = CONTROLLER
        check(
            animator.resolveController(
                LoggerService(), read = { projectFile(it).readText() },
                loadClip = { AnimationLoader().loadAnimations(projectFile(it).path).first() },
            ),
        )
        val down = Quaternionf().rotationX(Math.toRadians(slopeDegrees.toDouble()).toFloat())
        world.createRigidBody(ColliderShape.Box(Vector3f(5f, 0.5f, 60f)), 0f).apply {
            setRotation(down)
            setLocation(Vector3f(PLANE).add(down.transform(Vector3f(0f, -0.5f, 0f))))
        }
        repeat(5) { step() }
        body.rawBody.orFail().setLocation(Vector3f(PLANE).add(0f, 0.1f, 0f))
        rider.mounted = true
        repeat(20) { step() }
        body.linearVelocity = down.transform(Vector3f(0f, 0f, SPEED))
        repeat(40) { step() }
    }

    fun step(asked: SkateIntent? = null, held: Float = 0f) {
        physics.fixedUpdate(DT)
        probe.fixedUpdate(DT)
        for (system in chain.systems) {
            system.update(DT)
            if (system !== chain.intents || asked == null) continue
            skate.intent = asked
            character.trickInput.frame = SkateTrickInput.Frame(crouch = held)
        }
        afterwards.forEach { it.update(DT) }
    }

    fun held(): List<Int> =
        skater.requireComponent<FootIkComponent>().legStates.withIndex()
            .filter { it.value.stride.held }.map { it.index }

    fun bone(name: String): Matrix4f =
        IkSolvers.globalOf(parents, pose.localTransforms, pose.skeleton.getBoneByName(name).orFail().index)

    fun at(name: String): Vector3f = bone(name).getTranslation(Vector3f())

    fun toBoard(): Matrix4f = Matrix4f(board).invert().mul(model)

    override fun close() {
        world.destroy()
        dir.deleteRecursively()
    }

    companion object {
        const val DT = 1f / 60f
        const val SPEED = 3f
        private const val CONTROLLER = "Assets/Animations/skater_clips.controller.json"
        private val PLANE = Vector3f(0f, 200f, 300f)

        private fun projectFile(path: String) =
            File(if (path.startsWith("Assets/")) "docs/testing/ANI-91/$path" else path.replace("engine:", "assets/"))
    }
}
