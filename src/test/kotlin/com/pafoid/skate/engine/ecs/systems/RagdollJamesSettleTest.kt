package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import com.pafoid.skate.engine.utils.SkeletonMath
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/**
 * PHY-43 human-test regression: the showcase character (james.glb, Mixamo bones without the `mixamorig:` prefix)
 * goes limp on a floor and settles as one connected body, and its skin follows (no bone stretched away from its parent).
 */
class RagdollJamesSettleTest {
    private var backend: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        backend?.destroy()
    }

    private val skeleton: Skeleton by lazy {
        AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
    }

    private fun bindPosition(bone: Bone) = Matrix4f(bone.inverseBindMatrix).invert().getTranslation(Vector3f())

    private fun bodyMatrix(ragdoll: RagdollComponent, name: String): Matrix4f {
        val body = ragdoll.boneBodies.getValue(name)
        return Matrix4f().translationRotate(body.getLocation(Vector3f()), body.getRotation(Quaternionf()))
    }

    private class Rig(val scene: Scene, val physics: PhysicsSystem, val ragdolls: RagdollSystem, val character: GameObject) {
        val ragdoll get() = character.getComponent<RagdollComponent>()!!
        val pose get() = character.getComponent<SkeletonComponent>()!!.pose
    }

    private fun play(type: PhysicsBackend): Rig {
        val world = PhysicsBackends.create(type).also { backend = it }
        val scene = Scene()
        scene.addChild(GameObject("Floor").addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
            .addComponent(RigidBody3D(0f).apply { bodyType = BodyType.Static })
            .addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f))))
        val character = GameObject("Character").addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(skeleton.copy())))
            .addComponent(RagdollComponent(ragdollAfterSeconds = 0.2f))
        scene.addChild(character)
        val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        val ragdolls = RagdollSystem()
        val manager = SystemManager()
        manager.addSystem(physics)
        manager.addSystem(ragdolls)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        return Rig(scene, physics, ragdolls, character)
    }

    /** One frame: "animation" holds the bind pose, physics steps, the ragdoll system poses the skin. */
    private fun Rig.frame() {
        SkeletonMath.computeGlobalTransforms(pose.skeleton.rootBone, pose.localTransforms, pose.globalTransforms)
        physics.fixedUpdate(1f / 60f)
        ragdolls.update(1f / 60f)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun jamesRagdoll_BuildsTheHumanoidLayoutAtTheBindPose(type: PhysicsBackend) {
        val rig = play(type)
        rig.frame()

        val ragdoll = rig.ragdoll
        assertEquals(13, ragdoll.boneBodies.size, "humanoid bodies: ${ragdoll.boneBodies.keys}")
        assertEquals(12, ragdoll.joints.size)
        // Each joint's two pivots meet at the child bone's origin at rest
        ragdoll.joints.filterIsInstance<ConeTwistConstraint3D>().forEach { joint ->
            val a = bodyMatrix(ragdoll, ragdoll.boneBodies.entries.first { it.value === joint.bodyA }.key).transformPosition(Vector3f(joint.pivotA))
            val b = bodyMatrix(ragdoll, ragdoll.boneBodies.entries.first { it.value === joint.bodyB }.key).transformPosition(Vector3f(joint.pivotB))
            assertTrue(a.distance(b) < 0.01f, "joint pivots apart at rest: $a vs $b")
        }
        val hips = ragdoll.boneBodies.getValue("Hips").getLocation(Vector3f())
        assertTrue(hips.y in 0.85f..1.1f, "the hips body starts at hip height, was $hips")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun jamesRagdoll_GoesLimpAndSettlesInOnePiece(type: PhysicsBackend) {
        val rig = play(type)
        repeat(210) { rig.frame() } // 3.5 s: limp after 0.2 s, then 3 s to settle
        val ragdoll = rig.ragdoll
        assertEquals(RagdollState.RAGDOLL, ragdoll.state)

        // Bodies: on the floor, near the hips, and every joint still holding its two bodies together
        val hips = ragdoll.boneBodies.getValue("Hips").getLocation(Vector3f())
        ragdoll.boneBodies.forEach { (name, body) ->
            val p = body.getLocation(Vector3f())
            assertTrue(p.isFinite && p.y > -0.1f, "$name fell through the floor or blew up: $p")
            assertTrue(p.distance(hips) < 2f, "$name is ${p.distance(hips)} m from the hips")
        }
        ragdoll.joints.filterIsInstance<ConeTwistConstraint3D>().forEach { joint ->
            val nameA = ragdoll.boneBodies.entries.first { it.value === joint.bodyA }.key
            val nameB = ragdoll.boneBodies.entries.first { it.value === joint.bodyB }.key
            val a = bodyMatrix(ragdoll, nameA).transformPosition(Vector3f(joint.pivotA))
            val b = bodyMatrix(ragdoll, nameB).transformPosition(Vector3f(joint.pivotB))
            assertTrue(a.distance(b) < 0.05f, "joint $nameA-$nameB pulled apart by ${a.distance(b)} m")
        }

        // Skin: every bone stays its bind length from its parent bone (no spikes)
        val pose = rig.pose
        fun check(bone: Bone, parent: Bone?) {
            if (parent != null && parent.index >= 0 && bone.index >= 0) {
                val bindLength = bindPosition(bone).distance(bindPosition(parent))
                val now = pose.globalTransforms[bone.index].getTranslation(Vector3f()).distance(pose.globalTransforms[parent.index].getTranslation(Vector3f()))
                assertEquals(bindLength, now, 0.05f + 0.25f * bindLength, "${parent.name} -> ${bone.name} stretched from $bindLength to $now m")
            }
            bone.children.forEach { check(it, bone) }
        }
        check(pose.skeleton.rootBone, null)
    }
}
