package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.MountFollowSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class MainSceneFirstPoseTest {
    private val dir: File = kotlin.io.path.createTempDirectory("first-pose").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }

    @AfterEach
    fun cleanup() {
        world.destroy()
        runCatching { dir.deleteRecursively() }
    }

    private fun GameObject.hand(): Vector3f {
        val pose = requireComponent<SkeletonComponent>().pose
        val bone = pose.skeleton.getAllBones().single { it.name.endsWith("LeftHand") }.index
        val parents = IkPass.parentsOf(pose.skeleton)
        return IkSolvers.globalOf(parents, pose.localTransforms, bone).getTranslation(Vector3f())
    }

    private fun playsOnly(state: String, mounted: Boolean) {
        val physics = PhysicsSystem(debug, physics3d = world)
        val running = listOf(GameObjectManager(), TransformSystem(), physics)
        val scene = DiskSceneRig(dir, RepoSkaterAssets().manager()).load(running = running)
        val skater = scene.children.single { it.name == "Skater" }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)
        val probe = GroundProbeSystem(physics.groundQueries)
        val follow = MountFollowSystem()
        val transforms = TransformSystem()
        val animation = AnimationSystem()
        val footIk = FootIkSystem(physics.groundQueries)
        listOf(probe, follow, transforms, animation, footIk).forEach { it.init(scene) }
        scene.start()
        skater.requireComponent<MountRiderComponent>().mounted = mounted
        val frame = listOf(
            physics::fixedUpdate, probe::fixedUpdate, chain::update, follow::update, transforms::update,
            animation::update, footIk::update,
        )

        val bind = skater.hand()
        var last: Vector3f? = null
        repeat(40) { i ->
            frame.forEach { it(1f / 60f) }
            val machine = skater.requireComponent<Animator>().stateMachine.orFail()
            assertEquals(state, machine.currentState, "frame $i")
            assertFalse(machine.isTransitioning, "frame $i")
            val hand = skater.hand()
            if (i == 0) assertTrue(hand.distance(bind) > 0.4f, "the arms are down in the first frame")
            last?.let { assertTrue(hand.distance(it) < 0.02f, "the hand jumped ${hand.distance(it)} m in frame $i") }
            last = hand
        }
    }

    @Test
    fun OnFoot_TheSkaterIdlesFromTheFirstFrame_AndDoesNotFall() = playsOnly("idle", mounted = false)

    @Test
    fun OnTheBoard_TheSkaterRidesFromTheFirstFrame() = playsOnly("ride_idle", mounted = true)
}
