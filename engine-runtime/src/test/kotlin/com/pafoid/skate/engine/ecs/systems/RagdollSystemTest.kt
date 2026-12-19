package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class RagdollSystemTest {

    private lateinit var scene: Scene
    private lateinit var ragdollSystem: RagdollSystem

    @BeforeEach
    fun setup() {
        scene = mockk(relaxed = true)
        every { scene.isRunning } returns true
        ragdollSystem = RagdollSystem()
        ragdollSystem.init(scene)
    }

    @Test
    fun update_RagdollStateIsRagdoll_UpdatesBoneTransformsFromPhysics() {
        val ragdollComponent = RagdollComponent().apply { state = RagdollState.RAGDOLL }
        val transform = Transform()

        val rootBone = Bone(0, "Root", Matrix4f())
        val skeleton = Skeleton(rootBone, 1)
        val pose = SkeletonPose(skeleton)
        val skeletonComponent = SkeletonComponent(pose)

        // Overrides, not every{}: stubbing a JOML return type makes mockk retransform JOML, which fails verification
        val mockBody = object : IRigidBodyHandle by mockk(relaxed = true) {
            override fun getLocation(out: Vector3f): Vector3f = out.set(1f, 2f, 3f)
            override fun getRotation(out: Quaternionf): Quaternionf = out.set(0f, 0f, 0f, 1f)
        }

        ragdollComponent.boneBodies["Root"] = mockBody

        val gameObject = GameObject("TestGO")
        gameObject.addComponent(ragdollComponent)
        gameObject.addComponent(skeletonComponent)
        gameObject.addComponent(transform)

        every { scene.children } returns mutableListOf(gameObject)

        ragdollSystem.update(0.016f)

        val expectedMatrix = Matrix4f().translationRotateScale(
            1f, 2f, 3f,
            0f, 0f, 0f, 1f,
            1f, 1f, 1f
        )
        assertEquals(expectedMatrix, pose.globalTransforms[0])
    }

    @Test
    fun update_RagdollStateIsAnimated_SynchronizesPhysicsBodiesWithAnimation() {
        val ragdollComponent = RagdollComponent().apply { state = RagdollState.ANIMATED }
        val transform = Transform()

        val rootBone = Bone(0, "Root", Matrix4f())
        val skeleton = Skeleton(rootBone, 1)
        val pose = SkeletonPose(skeleton)
        val skeletonComponent = SkeletonComponent(pose)

        // Set after creating SkeletonComponent: its init overwrites globalTransforms with the bind pose.
        pose.globalTransforms[0].translationRotateScale(
            5f, 5f, 5f,
            0f, 0f, 0f, 1f,
            1f, 1f, 1f
        )

        val mockBody = mockk<IRigidBodyHandle>(relaxed = true)
        ragdollComponent.boneBodies["Root"] = mockBody

        val gameObject = GameObject("TestGO")
        gameObject.addComponent(ragdollComponent)
        gameObject.addComponent(skeletonComponent)
        gameObject.addComponent(transform)

        every { scene.children } returns mutableListOf(gameObject)

        ragdollSystem.update(0.016f)

        val capturedLoc = io.mockk.slot<Vector3f>()
        verify {
            mockBody.setLocation(capture(capturedLoc))
        }
        assertEquals(5f, capturedLoc.captured.x, 0.001f)
        assertEquals(5f, capturedLoc.captured.y, 0.001f)
        assertEquals(5f, capturedLoc.captured.z, 0.001f)
        verify { mockBody.isKinematic = true }
    }

    @Test
    fun update_RagdollNestedUnderMovedGroup_UsesTheWorldPoseForBoneBodies() {
        val ragdollComponent = RagdollComponent().apply { state = RagdollState.RAGDOLL }
        val pose = SkeletonPose(Skeleton(Bone(0, "Root", Matrix4f()), 1))
        val mockBody = object : IRigidBodyHandle by mockk(relaxed = true) {
            override fun getLocation(out: Vector3f): Vector3f = out.set(12f, 2f, 3f)
            override fun getRotation(out: Quaternionf): Quaternionf = out.set(0f, 0f, 0f, 1f)
        }
        ragdollComponent.boneBodies["Root"] = mockBody
        val rig = GameObject("Rig")
        rig.addComponent(ragdollComponent)
        rig.addComponent(SkeletonComponent(pose))
        rig.addComponent(Transform().apply { translation.set(1f, 0f, 0f) })
        val group = GameObject("Group")
        group.addComponent(Transform().apply { translation.set(10f, 0f, 0f) })
        group.addChild(rig)
        every { scene.children } returns mutableListOf(group)

        ragdollSystem.update(0.016f)

        val translation = pose.globalTransforms[0].getTranslation(Vector3f())
        assertEquals(Vector3f(1f, 2f, 3f), translation)
    }
}
