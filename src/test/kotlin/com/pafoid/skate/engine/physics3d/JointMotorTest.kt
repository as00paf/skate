package com.pafoid.skate.engine.physics3d

import com.jme3.bullet.joints.New6Dof
import com.jme3.bullet.joints.motors.MotorParam
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.JointMotor
import com.pafoid.skate.engine.physics3d.constraints.JointMotors
import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.PI
import kotlin.math.abs

/**
 * PHY-19a: joint motors (design note PHY-19 rev 3, §3.1–3.4 and §8). A box hangs 1 m under a static anchor on a
 * cone-twist joint whose twist axis points down; the motor turns it to a target in constraint space.
 */
class JointMotorTest {
    private val worlds = ArrayList<IPhysics3D>()
    private val dt = 1f / 60f

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private val down = Matrix3f().rotationZ(-PI.toFloat() / 2f)

    private class Rig(val physics: IPhysics3D, val anchor: IRigidBodyHandle, val bob: IRigidBodyHandle, val joint: ConeTwistConstraint3D)

    private fun rig(backend: PhysicsBackend, motor: JointMotor?): Rig {
        val physics = PhysicsBackends.create(backend).also { worlds += it }
        val anchor = physics.createStaticAnchor(Vector3f(0f, 5f, 0f))
        val bob = physics.createRigidBody(ColliderShape.Box(Vector3f(0.25f, 0.25f, 0.1f)), 1f).also { it.setLocation(Vector3f(0f, 4f, 0f)) }
        val joint = ConeTwistConstraint3D(anchor, bob, Vector3f(), Vector3f(0f, 1f, 0f), Matrix3f(down), Matrix3f(down), 0.5f, 0.5f, 1.2f, motor)
        physics.addConstraint(joint)
        return Rig(physics, anchor, bob, joint)
    }

    /** Body B's joint frame relative to body A's, as the motor target is given. */
    private fun relative(r: Rig): Quaternionf {
        val frame = Quaternionf().setFromNormalized(down)
        val a = r.anchor.getRotation(Quaternionf()).mul(frame)
        val b = r.bob.getRotation(Quaternionf()).mul(frame)
        return a.conjugate().mul(b).normalize()
    }

    private fun angleBetween(p: Quaternionf, q: Quaternionf): Float {
        val d = abs(Quaternionf(p).normalize().dot(Quaternionf(q).normalize())).coerceAtMost(1f)
        return (2.0 * kotlin.math.acos(d.toDouble())).toFloat()
    }

    /** Runs [steps] steps toward [target] and returns the final relative rotation. */
    private fun drive(backend: PhysicsBackend, target: Quaternionf, steps: Int = 120): Quaternionf {
        val r = rig(backend, JointMotor())
        repeat(steps) {
            assertTrue(r.physics.setJointMotorTarget(r.joint, target), "$backend accepts the target")
            r.physics.step(dt)
        }
        return relative(r)
    }

    private val twist45 = Quaternionf().rotationX((PI / 4).toFloat())

    /** Twist 0.4 rad, then swing 0.3 about Y and 0.2 about Z: inside every span. */
    private val mixed = Quaternionf().rotationXYZ(0.4f, 0.3f, 0.2f)

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun aMotorisedJoint_ReachesA45DegreeTwistTarget_In120Steps(backend: PhysicsBackend) {
        val reached = drive(backend, twist45)
        assertTrue(angleBetween(reached, twist45) <= 0.05f, "$backend: ${angleBetween(reached, twist45)} rad from the target")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun aMotorisedJoint_ReachesATwistAndSwingTarget(backend: PhysicsBackend) {
        val reached = drive(backend, mixed)
        assertTrue(angleBetween(reached, mixed) <= 0.05f, "$backend: ${angleBetween(reached, mixed)} rad from the target, reached XYZ ${reached.getEulerAnglesXYZ(Vector3f())}")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun withoutAMotor_TheTargetIsRefused_AndTheJointStaysLimp(backend: PhysicsBackend) {
        val r = rig(backend, motor = null)
        assertTrue(r.physics.supportsJointMotors)
        repeat(120) {
            assertFalse(r.physics.setJointMotorTarget(r.joint, twist45))
            r.physics.step(dt)
        }
        assertTrue(angleBetween(relative(r), Quaternionf()) < 0.05f, "$backend: the limp joint did not turn")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun aReleasedMotor_StopsHoldingTheTarget(backend: PhysicsBackend) {
        val r = rig(backend, JointMotor())
        repeat(120) { r.physics.setJointMotorTarget(r.joint, twist45); r.physics.step(dt) }
        assertTrue(r.physics.releaseJointMotor(r.joint))
        // A twist push the motor would resist: released, the joint turns away from the target
        r.bob.angularVelocity = Vector3f(0f, 3f, 0f)
        repeat(20) { r.physics.step(dt) }
        assertTrue(angleBetween(relative(r), twist45) > 0.2f, "$backend: ${angleBetween(relative(r), twist45)} rad from the old target")
    }

    @Test
    fun bulletAndJolt_EndWithinTolerance_OfEachOther() {
        for (target in listOf(twist45, mixed)) {
            val bullet = drive(PhysicsBackend.BULLET, target)
            val jolt = drive(PhysicsBackend.JOLT, target)
            assertTrue(angleBetween(bullet, jolt) <= 0.05f, "Bullet and Jolt ${angleBetween(bullet, jolt)} rad apart")
        }
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun eachSwingAxis_TurnsAboutTheAxisItNames(backend: PhysicsBackend) {
        for (target in listOf(Quaternionf().rotationY(0.3f), Quaternionf().rotationZ(-0.25f))) {
            val reached = drive(backend, target)
            assertTrue(angleBetween(reached, target) <= 0.05f, "$backend: reached XYZ ${reached.getEulerAnglesXYZ(Vector3f())} for ${target.getEulerAnglesXYZ(Vector3f())}")
        }
    }

    @Test
    fun simple_HasNoJointMotors() {
        val physics = PhysicsBackends.create(PhysicsBackend.SIMPLE).also { worlds += it }
        val a = physics.createRigidBody(ColliderShape.Box(Vector3f(0.25f)), 1f)
        val b = physics.createRigidBody(ColliderShape.Box(Vector3f(0.25f)), 1f)
        assertFalse(physics.supportsJointMotors)
        assertFalse(physics.setJointMotorTarget(ConeTwistConstraint3D(a, b, Vector3f(), Vector3f(), motor = JointMotor()), twist45))
    }

    @Test
    fun bullet_BuildsEveryConeTwistAsANew6Dof_WithTheSpansAsLimits_AndLockedTranslation() {
        val limp = rig(PhysicsBackend.BULLET, motor = null).joint.rawJoint as New6Dof
        val motorRig = rig(PhysicsBackend.BULLET, JointMotor(maxTorque = 50f))
        val motorised = motorRig.joint.rawJoint as New6Dof
        for (joint in listOf(limp, motorised)) {
            assertEquals(-1.2f, joint.getRotationMotor(0).get(MotorParam.LowerLimit), 1e-5f, "twist about X")
            assertEquals(0.5f, joint.getRotationMotor(1).get(MotorParam.UpperLimit), 1e-5f, "swing span 2 about Y")
            assertEquals(0.5f, joint.getRotationMotor(2).get(MotorParam.UpperLimit), 1e-5f, "swing span 1 about Z")
            assertEquals(com.jme3.math.Vector3f.ZERO, joint.getTranslationMotor().get(MotorParam.UpperLimit, null))
        }
        assertFalse(limp.getRotationMotor(0).isMotorEnabled)
        assertFalse(motorised.getRotationMotor(0).isMotorEnabled, "a motor acts only once it has a target")
        assertTrue(motorRig.physics.setJointMotorTarget(motorRig.joint, twist45))
        assertTrue((0..2).all { motorised.getRotationMotor(it).let { m -> m.isMotorEnabled && m.isServoEnabled && m.isSpringEnabled } })
        assertEquals(50f, motorised.getRotationMotor(1).get(MotorParam.MaxMotorForce), 1e-3f)
        assertTrue(motorRig.physics.releaseJointMotor(motorRig.joint))
        assertTrue((0..2).none { motorised.getRotationMotor(it).isMotorEnabled }, "released: limp again")
    }

    @Test
    fun servoAngles_RoundTripForTargetsInsideTheSpans() {
        for ((x, y, z) in listOf(Triple(0.4f, 0.3f, 0.2f), Triple(-1.1f, -0.5f, 0.45f), Triple(0f, 0f, 0f), Triple(0.7f, 0.49f, -0.3f))) {
            val angles = JointMotors.servoAngles(Quaternionf().rotationXYZ(x, y, z))
            assertEquals(x, angles.x, 1e-4f)
            assertEquals(y, angles.y, 1e-4f)
            assertEquals(z, angles.z, 1e-4f)
        }
    }

    @Test
    fun springGains_ComeFromFrequencyDampingAndInertia() {
        val motor = JointMotor(frequency = 2f, damping = 0.5f)
        val w = 2.0 * PI * 2.0
        assertEquals((3.0 * w * w).toFloat(), JointMotors.stiffness(3f, motor), 1e-2f)
        assertEquals((2.0 * 0.5 * 3.0 * w).toFloat(), JointMotors.damping(3f, motor), 1e-3f)
        assertEquals(JointMotors.TORQUE_CAP, JointMotors.torque(JointMotor()))
    }
}
