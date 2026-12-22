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
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI

/**
 * Maps a skeleton to bodies and joints, laid out from the **bind pose** (the only pose a freshly loaded skeleton
 * reliably has). Each body is a capsule along its bone; each joint pivots at the child bone's origin with frames
 * matching at rest, so the ragdoll starts unstrained. Bones of one ragdoll never collide with each other
 * ([BONE_LAYER]).
 */
object RagdollBuilder {

    /** Layer bit of ragdoll bones; their mask leaves it out, so bones of a ragdoll don't push each other apart. */
    const val BONE_LAYER = 1 shl 31

    /** At `motorStrength` 1, in N·m: enough for the spine to hold a 35 kg upper body about 0.3 m out. */
    const val DEFAULT_MOTOR_TORQUE = 150f

    /** Upper plus lower leg of Mixamo's standard humanoid (james.glb), in metres: the size the Mixamo radii are for. */
    const val MIXAMO_REFERENCE_LEG = 0.765f

    /** Hips to Neck of the same humanoid, in metres, for rigs without legs. */
    const val MIXAMO_REFERENCE_SPINE = 0.588f

    /** Joint frame in the child body: its X (the cone-twist axis) along the body's Y (the bone). */
    private val TWIST_ALONG_BONE: Matrix3f = Matrix3f().rotationZ((PI / 2).toFloat())

    /** A bone name without its rig prefix (`mixamorig:Hips` -> `Hips`). */
    fun baseName(name: String): String = name.substringAfterLast(':')

    /**
     * Bodies are added to [physics]; joints are not (the physics system adds them with the component). False for a
     * skeleton without bones.
     */
    fun buildInto(
        physics: IPhysics3D, skeleton: Skeleton, ragdoll: RagdollComponent, totalMass: Float = DEFAULT_RAGDOLL_MASS,
        objectWorld: Matrix4f = Matrix4f(), profile: RagdollProfile = ragdoll.profile,
    ): Boolean {
        val layout = RagdollLayout.of(skeleton, profile, objectWorld)
        if (layout.capsules.isEmpty()) return false
        val shares = layout.capsules.sumOf { it.massShare.toDouble() }.toFloat()

        val bodyWorld = HashMap<Bone, Matrix4f>()
        for (capsule in layout.capsules) {
            val shape = ColliderShape.Capsule(capsule.radius, capsule.height, 1)
            val mass = if (shares > 0f) totalMass * capsule.massShare / shares else totalMass / layout.capsules.size
            val body = physics.createRigidBody(shape, mass)
            body.isKinematic = true
            body.collisionLayer = BONE_LAYER
            body.collisionMask = ALL_LAYERS and BONE_LAYER.inv()
            body.setLocation(capsule.world.getTranslation(Vector3f()))
            body.setRotation(capsule.world.getUnnormalizedRotation(Quaternionf()).normalize())
            ragdoll.boneBodies[capsule.bone.name] = body
            ragdoll.bodyOffsets[capsule.bone.name] = capsule.offset
            bodyWorld[capsule.bone] = capsule.world
        }

        for (joint in layout.joints) {
            val parent = joint.parent
            val child = joint.child
            val limits = joint.limits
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

    /**
     * [RagdollProfile.MIXAMO] for a rig with `Hips` and `Spine`, else one body per bone with children, jointed to its
     * nearest ancestor with a body.
     */
    fun autoProfile(skeleton: Skeleton): RagdollProfile {
        val bones = skeleton.getAllBones().filter { it.index >= 0 }
        if (bones.isEmpty()) return RagdollProfile()
        val find = boneFinder(skeleton)
        if (find("Hips") != null && find("Spine") != null) {
            val mixamo = RagdollProfile.MIXAMO
            val scale = mixamoScale(find)
            val bodies = mixamo.bodies.filter { find(it.bone) != null }.onEach { it.radius *= scale }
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

    /**
     * The Mixamo radii suit [MIXAMO_REFERENCE_LEG]; another rig scales them by its leg length, or by its spine without
     * legs.
     */
    private fun mixamoScale(find: (String) -> Bone?): Float {
        fun length(vararg chain: String): Float? {
            val bones = chain.map { find(it) ?: return null }
            return bones.zipWithNext { a, b -> bindPosition(a).distance(bindPosition(b)) }.sum()
        }
        val legs = listOfNotNull(length("LeftUpLeg", "LeftLeg", "LeftFoot"), length("RightUpLeg", "RightLeg", "RightFoot"))
        val scale = if (legs.isNotEmpty()) legs.average().toFloat() / MIXAMO_REFERENCE_LEG
        else length("Hips", "Spine", "Spine1", "Spine2", "Neck")?.div(MIXAMO_REFERENCE_SPINE)
        return scale?.takeIf { it.isFinite() && it > 1e-3f } ?: 1f
    }

    private fun bindPosition(bone: Bone): Vector3f = Matrix4f(bone.inverseBindMatrix).invert().getTranslation(Vector3f())

    private fun genericJoints(bone: Bone, bodiedAncestor: Bone?, bodied: Set<Bone>, out: MutableList<Pair<Bone, Bone>>) {
        val hasBody = bone in bodied
        if (hasBody && bodiedAncestor != null) out += bodiedAncestor to bone
        val next = if (hasBody) bone else bodiedAncestor
        bone.children.forEach { genericJoints(it, next, bodied, out) }
    }
}
