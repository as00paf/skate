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
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollBuilder
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollMotorTargets
import com.pafoid.skate.engine.utils.SkeletonMath
import io.mockk.mockk
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.abs
import kotlin.math.acos

/** PHY-19b: a POWERED ragdoll's joint motors pull its bodies toward the animation pose (design note PHY-19 §3.5–3.6). */
class PoweredRagdollTest {
    private var backend: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        backend?.destroy()
    }

    private val james: Skeleton by lazy {
        AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
    }

    private class Rig(val physics: PhysicsSystem, val ragdolls: RagdollSystem, val character: GameObject) {
        val ragdoll get() = character.getComponent<RagdollComponent>()!!
        val pose get() = character.getComponent<SkeletonComponent>()!!.pose

        /** One frame: "animation" holds the pose's locals, physics steps, the ragdoll system poses the skin. */
        fun frame() {
            SkeletonMath.computeGlobalTransforms(pose.skeleton.rootBone, pose.localTransforms, pose.globalTransforms)
            physics.fixedUpdate(1f / 60f)
            ragdolls.update(1f / 60f)
        }
    }

    private fun play(type: PhysicsBackend): Rig {
        val world = PhysicsBackends.create(type).also { backend = it }
        val scene = Scene()
        scene.addChild(GameObject("Floor").addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
            .addComponent(RigidBody3D(0f).apply { bodyType = BodyType.Static })
            .addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f))))
        val character = GameObject("Character").addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(james.copy())))
            .addComponent(RagdollComponent())
        scene.addChild(character)
        val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        val ragdolls = RagdollSystem()
        val manager = SystemManager()
        manager.addSystem(physics)
        manager.addSystem(ragdolls)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        return Rig(physics, ragdolls, character)
    }

    private fun angle(q: Quaternionf): Float = (2.0 * acos(abs(Quaternionf(q).normalize().w).coerceAtMost(1f).toDouble())).toFloat()

    /** Mean angle, over the joints, between each joint's frames now and at rest (the bind pose the animation holds). */
    private fun meanJointBend(ragdoll: RagdollComponent): Float {
        val joints = ragdoll.joints.filterIsInstance<ConeTwistConstraint3D>()
        return joints.map { j ->
            val a = j.bodyA.getRotation(Quaternionf()).mul(Quaternionf().setFromNormalized(j.rotA))
            val b = j.bodyB.getRotation(Quaternionf()).mul(Quaternionf().setFromNormalized(j.rotB))
            angle(a.conjugate().mul(b))
        }.average().toFloat()
    }

    /** Runs [seconds] of Play in [state] and returns how far the joints bent from the pose. */
    private fun bendAfter(type: PhysicsBackend, state: RagdollState, seconds: Float = 2f): Pair<Float, Rig> {
        val rig = play(type)
        rig.frame()
        rig.ragdoll.state = state
        repeat((seconds * 60).toInt()) { rig.frame() }
        val ragdoll = rig.ragdoll
        ragdoll.boneBodies.values.forEach { assertTrue(it.getLocation(Vector3f()).isFinite, "$type $state blew up") }
        return meanJointBend(ragdoll) to rig
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun aPoweredRagdoll_HoldsTheAnimationPose_WhereALimpOneFoldsUp(type: PhysicsBackend) {
        val (powered, rig) = bendAfter(type, RagdollState.POWERED)
        assertTrue(rig.ragdoll.boneBodies.values.none { it.isKinematic }, "powered bodies are simulated")
        assertTrue(rig.ragdoll.motorTargets.all { it != null }, "every joint has a target")
        val (limp, _) = bendAfter(type, RagdollState.RAGDOLL)
        assertTrue(powered < 0.15f, "$type: powered joints bent ${powered} rad on average")
        assertTrue(limp > 2f * powered, "$type: limp joints bent $limp rad, powered $powered")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun goingLimpAgain_ReleasesTheMotors(type: PhysicsBackend) {
        val (_, rig) = bendAfter(type, RagdollState.POWERED, seconds = 0.5f)
        rig.ragdoll.state = RagdollState.RAGDOLL
        repeat(150) { rig.frame() }
        assertTrue(meanJointBend(rig.ragdoll) > 0.15f, "$type: still held at ${meanJointBend(rig.ragdoll)} rad")
    }

    @Test
    fun theBindPose_GivesIdentityTargets_AndATurnedBone_ItsRelativeRotation() {
        val rig = play(PhysicsBackend.BULLET)
        rig.frame()
        val ragdoll = rig.ragdoll
        rig.ragdolls.updateMotorTargets(ragdoll, rig.pose)
        assertEquals(12, ragdoll.motorTargets.count { it != null })
        ragdoll.motorTargets.filterNotNull().forEach { assertTrue(angle(it) < 1e-3f, "bind pose target ${angle(it)} rad") }

        // Bend the left forearm 0.5 rad about its own X: its joint's target is that rotation, seen in the joint frames
        val skeleton = rig.pose.skeleton
        val forearm = skeleton.getBoneByName("LeftForeArm")!!
        rig.pose.localTransforms[forearm.index].rotate(0.5f, 1f, 0f, 0f)
        rig.ragdolls.updateMotorTargets(ragdoll, rig.pose)
        val joint = ragdoll.joints.indexOfFirst { it is ConeTwistConstraint3D && it.bodyB === ragdoll.boneBodies["LeftForeArm"] }
        val target = ragdoll.motorTargets[joint]!!
        assertEquals(0.5f, angle(target), 1e-3f)
        val others = ragdoll.motorTargets.filterIndexed { i, t -> i != joint && t != null }
        assertTrue(others.all { angle(it!!) < 1e-3f }, "only the forearm's joint changed")
    }

    @Test
    fun theTarget_IsTheChildFramesRotationRelativeToTheParentFrame() {
        // Two bones: the child turned 0.4 rad about Z from its parent; offsets and joint frames turn both bodies alike
        val parent = Quaternionf().rotationY(0.3f)
        val child = Quaternionf(parent).rotateZ(0.4f)
        val offset = Quaternionf().rotationX(0.2f)
        val frame = Matrix3f().rotationZ(1.1f)
        val target = RagdollMotorTargets.target(parent, child, offset, offset, frame, frame)
        val expected = Quaternionf().setFromNormalized(frame).conjugate().mul(Quaternionf(offset).conjugate())
            .mul(Quaternionf().rotationZ(0.4f)).mul(offset).mul(Quaternionf().setFromNormalized(frame))
        assertTrue(angle(Quaternionf(expected).conjugate().mul(target)) < 1e-5f)
        assertTrue(angle(RagdollMotorTargets.target(parent, parent, offset, offset, frame, frame)) < 1e-5f, "same pose: identity")
    }

    @Test
    fun onSimple_PoweredStaysLimp_WithOneWarning() {
        val world = PhysicsBackends.create(PhysicsBackend.SIMPLE).also { backend = it }
        assertFalse(world.supportsJointMotors)
        val root = Bone(0, "root").also { it.children += Bone(1, "tip") }
        val character = GameObject("Character").addComponent(Transform(Vector3f(0f, 10f, 0f)))
            .addComponent(SkeletonComponent(SkeletonPose(Skeleton(root, 2))))
            .addComponent(RagdollComponent(state = RagdollState.POWERED))
        val scene = Scene().apply { addChild(character) }
        val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        val manager = SystemManager().apply { addSystem(physics); addSystem(RagdollSystem()); loadScene(scene); start() }
        scene.start()
        repeat(60) { manager.update(1f / 60f) }

        val ragdoll = character.getComponent<RagdollComponent>()!!
        assertTrue(ragdoll.poweredFellBack, "warned")
        val body = ragdoll.boneBodies.values.single()
        assertFalse(body.isKinematic)
        assertTrue(body.getLocation(Vector3f()).y < 9.5f, "falls like a limp ragdoll")
    }

    @Test
    fun theBuilder_GivesEveryJointAMotorScaledByMotorStrength() {
        val world = PhysicsBackends.create(PhysicsBackend.BULLET).also { backend = it }
        val ragdoll = RagdollComponent(motorStrength = 0.5f)
        RagdollBuilder.buildInto(world, james, ragdoll, objectWorld = Matrix4f())
        val motors = ragdoll.joints.map { (it as ConeTwistConstraint3D).motor }
        assertTrue(motors.all { it != null && it.maxTorque == RagdollBuilder.DEFAULT_MOTOR_TORQUE * 0.5f })
    }
}
