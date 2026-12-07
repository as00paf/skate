package com.pafoid.skate.engine.physics3d.ragdoll

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.components.DEFAULT_RAGDOLL_MASS
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import com.pafoid.skate.engine.physics3d.constraints.JointMotor
import com.pafoid.skate.engine.utils.WORLD_UP
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI

/**
 * Maps a skeleton to physics bodies and constraints for a [RagdollComponent], laid out from the skeleton's **bind pose**
 * (its inverse bind matrices, the only pose a freshly loaded skeleton reliably has):
 *
 * - each body is a capsule along its bone, from the bone's origin to the next joint ([RagdollComponent.bodyOffsets]
 *   holds that offset so animation and skinning can map body and bone onto each other);
 * - each joint pivots at the child bone's origin, with its frames matching at rest so the ragdoll starts unstrained;
 * - the bones of a ragdoll never collide with each other ([BONE_LAYER]); they still collide with the world.
 *
 * The layout comes from a [RagdollProfile] (PHY-34): the component's own when it has bodies, else [autoProfile] (the
 * Mixamo humanoid for Mixamo rigs, bone names with or without a `mixamorig:` style prefix; for any other rig one body
 * per bone that has children, a one-bone rig one body, jointed to the nearest ancestor with a body).
 */
object RagdollBuilder {

    /** Layer bit of ragdoll bones; their mask leaves it out, so bones of a ragdoll don't push each other apart. */
    const val BONE_LAYER = 1 shl 31

    private const val MIN_SEGMENT = 1e-4f

    /**
     * Torque limit of each joint motor at `motorStrength` 1, in N·m (PHY-19b): enough for the spine to hold a 35 kg
     * upper body about 0.3 m out. The motor itself is a 20 Hz, critically damped spring ([JointMotor] defaults); it
     * only acts while the ragdoll is POWERED.
     */
    const val DEFAULT_MOTOR_TORQUE = 150f

    /** Joint frame in the child body: its X (the cone-twist axis) along the body's Y (the bone). */
    private val TWIST_ALONG_BONE: Matrix3f = Matrix3f().rotationZ((PI / 2).toFloat())

    /** A bone name without its rig prefix (`mixamorig:Hips` -> `Hips`). */
    fun baseName(name: String): String = name.substringAfterLast(':')

    /**
     * Builds a ragdoll configuration for a standard mixamorig skeleton.
     * Maps essential bones to capsule colliders and connects them with cone-twist constraints.
     */
    fun buildMixamoRagdoll(physics: IPhysics3D, skeleton: Skeleton, totalMass: Float = DEFAULT_RAGDOLL_MASS): RagdollComponent =
        RagdollComponent().also { buildInto(physics, skeleton, it, totalMass) }

    /**
     * Fills [ragdoll] with kinematic bone bodies (added to [physics]) placed at the bind pose under [objectWorld] (the
     * character's world transform), their offsets, and joints (not yet added: the physics system adds them with the
     * component). Returns false, building nothing, for a skeleton without any bone.
     */
    fun buildInto(
        physics: IPhysics3D, skeleton: Skeleton, ragdoll: RagdollComponent, totalMass: Float = DEFAULT_RAGDOLL_MASS,
        objectWorld: Matrix4f = Matrix4f(), profile: RagdollProfile = ragdoll.profile,
    ): Boolean {
        val bones = skeleton.getAllBones().filter { it.index >= 0 }
        if (bones.isEmpty()) return false
        val (plans, joints) = plan(bones, profile.takeUnless { it.isEmpty } ?: autoProfile(skeleton))
            .takeIf { it.first.isNotEmpty() }
            ?: plan(bones, autoProfile(skeleton)) // a profile naming none of this rig's bones
        val shares = plans.sumOf { it.share.toDouble() }.toFloat()

        // Bodies along their bones, at the bind pose
        val bodyWorld = HashMap<Bone, Matrix4f>()
        val boneWorld = Matrix4f()
        for (plan in plans) {
            bindWorld(plan.bone, objectWorld, boneWorld)
            val start = boneWorld.getTranslation(Vector3f())
            val end = plan.end?.let { bindWorld(it, objectWorld, Matrix4f()).getTranslation(Vector3f()) } ?: Vector3f(start)
            val rotation = boneWorld.getUnnormalizedRotation(Quaternionf()).normalize()
            val segment = Vector3f(end).sub(start)
            val length = segment.length()
            val local = Vector3f(segment).rotate(Quaternionf(rotation).conjugate())
            val offset = Matrix4f().translate(Vector3f(local).mul(0.5f))
            if (length > MIN_SEGMENT) offset.rotate(Quaternionf().rotationTo(WORLD_UP, local))
            val radius = plan.radius ?: (length * 0.2f).coerceIn(0.02f, 0.1f)
            val shape = ColliderShape.Capsule(radius, (length - 2f * radius).coerceAtLeast(0.01f), 1)
            val mass = if (shares > 0f) totalMass * plan.share / shares else totalMass / plans.size
            val body = physics.createRigidBody(shape, mass)
            body.isKinematic = true
            body.collisionLayer = BONE_LAYER
            body.collisionMask = ALL_LAYERS and BONE_LAYER.inv()
            val world = Matrix4f().translation(start).rotate(rotation).mul(offset)
            body.setLocation(world.getTranslation(Vector3f()))
            body.setRotation(world.getUnnormalizedRotation(Quaternionf()).normalize())
            ragdoll.boneBodies[plan.bone.name] = body
            ragdoll.bodyOffsets[plan.bone.name] = offset
            bodyWorld[plan.bone] = world
        }

        // Joints at the child's origin, frames matching at rest
        for ((parent, child, limits) in joints) {
            val worldA = bodyWorld[parent] ?: continue
            val worldB = bodyWorld[child] ?: continue
            val pivot = bindWorld(child, objectWorld, Matrix4f()).getTranslation(Vector3f())
            val pivotA = Matrix4f(worldA).invert().transformPosition(Vector3f(pivot))
            val pivotB = Matrix4f(worldB).invert().transformPosition(Vector3f(pivot))
            val rotationA = Matrix3f().set(worldA.getUnnormalizedRotation(Quaternionf()).normalize())
            val rotationB = Matrix3f().set(worldB.getUnnormalizedRotation(Quaternionf()).normalize())
            val frameB = Matrix3f(TWIST_ALONG_BONE)
            val frameA = Matrix3f(rotationA).transpose().mul(rotationB).mul(frameB)
            ragdoll.joints.add(ConeTwistConstraint3D(
                bodyA = ragdoll.boneBodies.getValue(parent.name),
                bodyB = ragdoll.boneBodies.getValue(child.name),
                pivotA = pivotA, pivotB = pivotB, rotA = frameA, rotB = frameB,
                swingSpan1 = limits.swing1.toRadiansF(), swingSpan2 = limits.swing2.toRadiansF(), twistSpan = limits.twist.toRadiansF(),
                motor = JointMotor(maxTorque = DEFAULT_MOTOR_TORQUE * ragdoll.motorStrength.coerceAtLeast(0f)),
            ))
        }
        return true
    }

    /** A body to build: its bone, mass share, radius (null: from its length) and the bone its capsule reaches. */
    private class Plan(val bone: Bone, val share: Float, val radius: Float?, val end: Bone?)

    private data class JointPlan(val parent: Bone, val child: Bone, val limits: RagdollJoint)

    /** [profile] resolved against [bones]: entries naming bones the rig lacks are skipped. */
    private fun plan(bones: List<Bone>, profile: RagdollProfile): Pair<List<Plan>, List<JointPlan>> {
        val find = boneFinder(bones)
        val plans = profile.bodies.mapNotNull { body ->
            find(body.bone)?.let { bone ->
                Plan(bone, body.mass.coerceAtLeast(0f), body.radius.takeIf { it > 0f }, find(body.end)?.takeIf { it !== bone } ?: mainChild(bone))
            }
        }.distinctBy { it.bone }
        val bodied = plans.map { it.bone }.toSet()
        val joints = profile.joints.mapNotNull { j ->
            val a = find(j.parent); val b = find(j.child)
            if (a != null && b != null && a !== b && a in bodied && b in bodied) JointPlan(a, b, j) else null
        }
        return plans to joints
    }

    /** Looks a bone up by its full name, else by its name without a rig prefix. */
    private fun boneFinder(bones: List<Bone>): (String) -> Bone? {
        val byName = bones.associateBy { it.name }
        val byBase = bones.associateBy { baseName(it.name) }
        return { name -> if (name.isBlank()) null else byName[name] ?: byBase[baseName(name)] }
    }

    /**
     * The profile used when a ragdoll has none of its own: [RagdollProfile.MIXAMO] (only the bodies and joints whose
     * bones the rig has) for a rig with `Hips` and `Spine`, else one body per bone with children (equal shares, radius
     * from the length), each jointed to its nearest ancestor with a body. The inspector copies it as a starting point.
     */
    fun autoProfile(skeleton: Skeleton): RagdollProfile {
        val bones = skeleton.getAllBones().filter { it.index >= 0 }
        if (bones.isEmpty()) return RagdollProfile()
        val find = boneFinder(bones)
        if (find("Hips") != null && find("Spine") != null) {
            val mixamo = RagdollProfile.MIXAMO
            val bodies = mixamo.bodies.filter { find(it.bone) != null }
            val names = bodies.map { it.bone }.toSet()
            return RagdollProfile(bodies.toMutableList(), mixamo.joints.filterTo(ArrayList()) { it.parent in names && it.child in names })
        }
        val bodied = bones.filter { it.children.isNotEmpty() }.ifEmpty { listOf(bones.first()) }
        val joints = ArrayList<Pair<Bone, Bone>>().also { genericJoints(skeleton.rootBone, null, bodied.toSet(), it) }
        return RagdollProfile(
            bodied.mapTo(ArrayList()) { RagdollBody(it.name, mainChild(it)?.name.orEmpty(), 1f, 0f) },
            joints.mapTo(ArrayList()) { (a, b) -> RagdollJoint(a.name, b.name) },
        )
    }

    /** The bone's bind pose in world space: [objectWorld] times the inverse of its inverse bind matrix. */
    private fun bindWorld(bone: Bone, objectWorld: Matrix4f, out: Matrix4f): Matrix4f =
        objectWorld.mul(Matrix4f(bone.inverseBindMatrix).invert(), out)

    /** The child a capsule reaches: the one with the most descendants (the limb, not a twist or end bone). */
    private fun mainChild(bone: Bone): Bone? = bone.children.filter { it.index >= 0 }.maxByOrNull(::descendants)

    private fun descendants(bone: Bone): Int = bone.children.sumOf { 1 + descendants(it) }

    /** Parent-child pairs between bodied bones, skipping bones without a body. */
    private fun genericJoints(bone: Bone, bodiedAncestor: Bone?, bodied: Set<Bone>, out: MutableList<Pair<Bone, Bone>>) {
        val hasBody = bone in bodied
        if (hasBody && bodiedAncestor != null) out += bodiedAncestor to bone
        val next = if (hasBody) bone else bodiedAncestor
        bone.children.forEach { genericJoints(it, next, bodied, out) }
    }
}
