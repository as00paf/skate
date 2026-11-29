package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** PHY-43: a RagdollComponent placed in a scene (and saved) gets its bones built by the physics system in Play. */
class PhysicsSystemSceneRagdollTest {
    private var backend: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        backend?.destroy()
    }

    private fun mixamoSkeleton(): Skeleton {
        val names = listOf(
            "Hips", "Spine", "Spine1", "Spine2", "Head", "LeftUpLeg", "LeftLeg", "RightUpLeg", "RightLeg",
            "LeftArm", "LeftForeArm", "RightArm", "RightForeArm",
        )
        val root = Bone(0, "mixamorig:${names[0]}")
        names.drop(1).forEachIndexed { i, name -> root.children += Bone(i + 1, "mixamorig:$name") }
        return Skeleton(root, names.size)
    }

    private fun character(ragdoll: RagdollComponent, skeleton: Boolean = true): GameObject {
        val go = GameObject("Character").addComponent(Transform(Vector3f(5f, 3f, 0f)))
        if (skeleton) go.addComponent(SkeletonComponent(SkeletonPose(mixamoSkeleton())))
        go.addComponent(ragdoll)
        return go
    }

    private fun play(type: PhysicsBackend, scene: Scene): PhysicsSystem {
        val physics = PhysicsBackends.create(type).also { backend = it }
        val system = PhysicsSystem(mockk(relaxed = true), null, physics)
        val manager = SystemManager()
        manager.addSystem(system)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        return system
    }

    private fun PhysicsSystem.step(n: Int) = repeat(n) { fixedUpdate(1f / 60f) }

    private fun Scene.ragdoll() = children.first().getComponent<RagdollComponent>()!!

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun sceneRagdoll_SavedAndReloaded_BuildsBonesAndGoesLimpInPlay(type: PhysicsBackend) {
        val saved = Scene().apply { addChild(character(RagdollComponent(ragdollAfterSeconds = 0.25f))) }
        val serializer = Serializer()
        val loaded = serializer.decode<Scene>(serializer.encode(saved))
        assertEquals(0.25f, loaded.ragdoll().ragdollAfterSeconds)
        val system = play(type, loaded)

        system.step(1)
        val ragdoll = loaded.ragdoll()
        assertTrue(ragdoll.bonesBuilt)
        assertEquals(13, ragdoll.boneBodies.size)
        assertEquals(12, ragdoll.joints.size)
        assertEquals(RagdollState.ANIMATED, ragdoll.state)
        val hips = ragdoll.boneBodies.getValue("mixamorig:Hips").getLocation(Vector3f())
        assertEquals(5f, hips.x, 0.01f, "bones start where the character stands, was $hips")
        assertEquals(3f, hips.y, 0.01f, "bones start where the character stands, was $hips")

        system.step(60)
        assertEquals(RagdollState.RAGDOLL, ragdoll.state)
        val positions = ragdoll.boneBodies.values.map { it.getLocation(Vector3f()) }
        assertTrue(positions.all { it.isFinite && it.y < 2.5f }, "the ragdoll should fall, $positions")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun sceneRagdoll_WithoutTimer_StaysAnimatedAndKinematic(type: PhysicsBackend) {
        val scene = Scene().apply { addChild(character(RagdollComponent())) }
        val system = play(type, scene)

        system.step(60)

        val ragdoll = scene.ragdoll()
        assertEquals(RagdollState.ANIMATED, ragdoll.state)
        assertTrue(ragdoll.boneBodies.values.all { it.isKinematic })
        assertEquals(3f, ragdoll.boneBodies.getValue("mixamorig:Hips").getLocation(Vector3f()).y, 0.01f)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun sceneRagdoll_SkeletonArrivesLater_BuildsThen(type: PhysicsBackend) {
        val scene = Scene().apply { addChild(character(RagdollComponent(), skeleton = false)) }
        val system = play(type, scene)
        val bodiesBefore = system.worldBodyCount

        system.step(5)
        val ragdoll = scene.ragdoll()
        assertFalse(ragdoll.bonesBuilt)
        assertEquals(bodiesBefore, system.worldBodyCount)

        scene.children.first().addComponent(SkeletonComponent(SkeletonPose(mixamoSkeleton())))
        system.step(1)
        assertTrue(ragdoll.bonesBuilt)
        assertEquals(bodiesBefore + 13, system.worldBodyCount)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun sceneRagdoll_Removed_BonesLeaveTheWorld(type: PhysicsBackend) {
        val scene = Scene().apply { addChild(character(RagdollComponent())) }
        val system = play(type, scene)
        val bodiesBefore = system.worldBodyCount
        system.step(1)
        assertEquals(bodiesBefore + 13, system.worldBodyCount)

        scene.children.toList().forEach { scene.removeChild(it) }
        system.step(1)

        assertEquals(bodiesBefore, system.worldBodyCount)
    }
}
