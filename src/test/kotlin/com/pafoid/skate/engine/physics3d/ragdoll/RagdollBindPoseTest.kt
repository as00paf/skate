package com.pafoid.skate.engine.physics3d.ragdoll

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.acos

/**
 * PHY-23, ragdoll bind-pose frames (PHY-19 §7, decision 4 of 2026-11-10): bodies, pivots and joint frames come from the
 * skeleton's bind pose, and capsule sizes from its bone lengths.
 */
class RagdollBindPoseTest {
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun world() = PhysicsBackends.create(PhysicsBackend.BULLET).also { worlds += it }

    /** A world that only records the capsules the builder asks for, by creation order. */
    private fun recorder(shapes: MutableList<ColliderShape>): IPhysics3D = mockk(relaxed = true) {
        every { createRigidBody(capture(shapes), any<Float>()) } answers { mockk<IRigidBodyHandle>(relaxed = true) }
    }

    /** Gives each bone the inverse bind matrix of its global bind transform, from the local transforms. */
    private fun bind(bone: Bone, parent: Matrix4f = Matrix4f()) {
        val global = Matrix4f(parent).mul(bone.localTransform)
        bone.inverseBindMatrix.set(global).invert()
        bone.children.forEach { bind(it, global) }
    }

    private fun angle(q: Quaternionf) = (2.0 * acos(abs(q.w).coerceAtMost(1f).toDouble())).toFloat()

    /** root at (1, 2, 0) turned 30° about Z; arm 0.6 m along root's X turned a further 40°; hand 0.4 m along arm's X. */
    private fun arm(): Skeleton {
        val root = Bone(0, "root", Matrix4f().translation(1f, 2f, 0f).rotateZ(Math.toRadians(30.0).toFloat()))
        val arm = Bone(1, "arm", Matrix4f().translation(0.6f, 0f, 0f).rotateZ(Math.toRadians(40.0).toFloat())).also { root.children += it }
        arm.children += Bone(2, "hand", Matrix4f().translation(0.4f, 0f, 0f))
        bind(root)
        return Skeleton(root, 3)
    }

    private fun bindPosition(bone: Bone) = Matrix4f(bone.inverseBindMatrix).invert().getTranslation(Vector3f())

    @Test
    fun bodiesLieAlongTheirBindPoseBones_AndEachJointPivotsAtTheChildOrigin_WithMatchingFrames() {
        val skeleton = arm()
        val ragdoll = RagdollComponent()
        RagdollBuilder.buildInto(world(), skeleton, ragdoll)
        val (root, arm, hand) = listOf("root", "arm", "hand").map { skeleton.getBoneByName(it)!! }

        for ((bone, end) in listOf(root to arm, arm to hand)) {
            val body = ragdoll.boneBodies.getValue(bone.name)
            val a = bindPosition(bone); val b = bindPosition(end)
            assertTrue(body.getLocation(Vector3f()).distance(Vector3f(a).add(b).mul(0.5f)) < 1e-4f, "${bone.name} body at its bone's middle")
            val axis = body.getRotation(Quaternionf()).transform(Vector3f(0f, 1f, 0f))
            assertTrue(abs(axis.dot(Vector3f(b).sub(a).normalize())) > 0.9999f, "${bone.name} capsule along its bone")
        }

        val joint = ragdoll.joints.single() as ConeTwistConstraint3D
        fun world(handle: IRigidBodyHandle) = Matrix4f().translationRotate(handle.getLocation(Vector3f()), handle.getRotation(Quaternionf()))
        val pivotA = world(joint.bodyA).transformPosition(Vector3f(joint.pivotA))
        val pivotB = world(joint.bodyB).transformPosition(Vector3f(joint.pivotB))
        assertTrue(pivotA.distance(bindPosition(arm)) < 1e-4f && pivotB.distance(bindPosition(arm)) < 1e-4f, "pivot at the arm's origin: $pivotA, $pivotB")
        val frameA = joint.bodyA.getRotation(Quaternionf()).mul(Quaternionf().setFromNormalized(joint.rotA))
        val frameB = joint.bodyB.getRotation(Quaternionf()).mul(Quaternionf().setFromNormalized(joint.rotB))
        assertTrue(angle(frameA.conjugate().mul(frameB)) < 1e-4f, "the joint starts unstrained")
        val twist = frameB.transform(Vector3f(1f, 0f, 0f))
        assertTrue(abs(twist.dot(Vector3f(bindPosition(hand)).sub(bindPosition(arm)).normalize())) > 0.9999f, "twist axis along the child bone")
    }

    @Test
    fun aLeafBone_GetsACapsuleFromItsParentsLength_NotAStub() {
        // A Mixamo-style head without HeadTop_End: its capsule continues the neck direction for half the neck's length
        val hips = Bone(0, "pelvis", Matrix4f().translation(0f, 1f, 0f))
        val neck = Bone(1, "neck", Matrix4f().translation(0f, 0.5f, 0f)).also { hips.children += it }
        neck.children += Bone(2, "head", Matrix4f().translation(0f, 0.2f, 0f))
        bind(hips)
        val ragdoll = RagdollComponent(profile = RagdollProfile(arrayListOf(RagdollBody("neck"), RagdollBody("head"))))
        RagdollBuilder.buildInto(world(), Skeleton(hips, 3), ragdoll)
        val head = ragdoll.boneBodies.getValue("head").getLocation(Vector3f())
        assertEquals(1.75f, head.y, 1e-4f, "half of 0.2 m beyond the head joint at 1.7 m, centred")
        val shapes = ArrayList<ColliderShape>()
        RagdollBuilder.buildInto(recorder(shapes), Skeleton(hips, 3), RagdollComponent(profile = ragdoll.profile))
        val headCapsule = shapes[1] as ColliderShape.Capsule
        assertEquals(0.02f, headCapsule.radius, 1e-5f, "a fifth of 0.1 m, at least 2 cm")
    }

    @Test
    fun capsuleRadii_FollowTheRigsSize_AndTheCharactersScale() {
        val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
        val auto = RagdollBuilder.autoProfile(james)
        auto.bodies.zip(RagdollProfile.MIXAMO.bodies).forEach { (a, m) -> assertEquals(m.radius, a.radius, 0.005f, "${a.bone}: james is the reference size") }

        fun radii(objectWorld: Matrix4f, profile: RagdollProfile = RagdollProfile()): List<Float> {
            val shapes = ArrayList<ColliderShape>()
            RagdollBuilder.buildInto(recorder(shapes), james, RagdollComponent(profile = profile), objectWorld = objectWorld)
            return shapes.map { (it as ColliderShape.Capsule).radius }
        }
        val full = radii(Matrix4f())
        val half = radii(Matrix4f().scale(0.5f))
        full.zip(half).forEach { (f, h) -> assertEquals(f * 0.5f, h, 1e-4f, "a character at half scale has half-size capsules") }

        // A child-sized Mixamo rig (every bind position scaled by 0.6) gets 0.6 times the radii in its own profile
        val small = james.copy().also { copy -> copy.getAllBones().forEach { b ->
            val p = Matrix4f(b.inverseBindMatrix).invert(); p.setTranslation(p.getTranslation(Vector3f()).mul(0.6f)); b.inverseBindMatrix.set(p).invert()
        } }
        RagdollBuilder.autoProfile(small).bodies.zip(auto.bodies).forEach { (s, a) -> assertEquals(a.radius * 0.6f, s.radius, 1e-3f, s.bone) }
    }
}
