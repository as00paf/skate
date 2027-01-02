package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CameraComponent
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
import com.pafoid.skate.engine.ecs.systems.RagdollSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.skate.input.SkateIntent
import com.pafoid.skate.engine.gameplay.skate.input.SkateTrickInput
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

class SkateClipStage(
    stance: PreferredStance,
    slopeDegrees: Float,
    obstacles: (PrefabsGenerator) -> List<GameObject> = { emptyList() },
) : AutoCloseable {
    private val dir = kotlin.io.path.createTempDirectory("skateclips").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }
    private val physics = PhysicsSystem(debug, physics3d = world)
    private val rig = DiskSceneRig(dir, RepoSkaterAssets().manager())
    private val scene = rig.load(running = listOf(GameObjectManager(), TransformSystem(), physics))
    private val skater = scene.children.single { it.name == "Skater" }
    private val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
    private val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
    private val chain = CharacterSystemsChain(cameras).init(scene)
    private val afterwards = listOf(
        PhysicsFrameSystem(physics), AnimationSystem(), MountFollowSystem(), TransformSystem(),
        FootIkSystem(physics.groundQueries), RagdollSystem(),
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
        skate.preferredStance = stance
        for (obstacle in obstacles(PrefabsGenerator(rig.engine, loadAssets = false))) {
            obstacle.requireComponent<Transform>().translation.add(PLANE)
            scene.addChild(obstacle)
        }
        scene.start()
        scene.isRunning = true
        checkNotNull(animator.stateMachine) { "the skater has no controller" }
        val down = Quaternionf().rotationX(Math.toRadians(slopeDegrees.toDouble()).toFloat())
        world.createRigidBody(ColliderShape.Box(Vector3f(30f, 0.5f, 60f)), 0f).apply {
            collisionMask = -1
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

    fun drop(place: Vector3f, velocity: Vector3f, yawDegrees: Float) {
        val raw = body.rawBody.orFail()
        raw.setLocation(Vector3f(PLANE).add(place))
        body.setRotation(Quaternionf().rotateY(Math.toRadians(yawDegrees.toDouble()).toFloat()))
        body.linearVelocity = velocity
    }

    fun onBoard(point: Vector3f): Vector3f = board.transformPosition(Vector3f(point).sub(0f, WHEELS, 0f)).sub(PLANE)

    fun held(): List<Int> =
        skater.requireComponent<FootIkComponent>().legStates.withIndex()
            .filter { it.value.stride.held }.map { it.index }

    fun bone(name: String): Matrix4f =
        IkSolvers.globalOf(parents, pose.localTransforms, pose.skeleton.getBoneByName(name).orFail().index)

    fun at(name: String): Vector3f = bone(name).getTranslation(Vector3f())

    fun drawn(name: String): Vector3f = Matrix4f(model)
        .mul(pose.globalTransforms[pose.skeleton.getBoneByName(name).orFail().index])
        .getTranslation(Vector3f()).sub(PLANE)

    fun toBoard(): Matrix4f = Matrix4f(board).invert().mul(model)

    override fun close() {
        world.destroy()
        dir.deleteRecursively()
    }

    companion object {
        const val DT = 1f / 60f
        const val SPEED = 3f
        private const val WHEELS = 0.05f
        private val PLANE = Vector3f(0f, 200f, 300f)
    }
}
