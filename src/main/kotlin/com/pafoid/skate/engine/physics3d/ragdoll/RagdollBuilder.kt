package com.pafoid.skate.engine.physics3d.ragdoll

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.components.DEFAULT_RAGDOLL_MASS
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import com.pafoid.skate.engine.utils.WORLD_UP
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
 * Mixamo rigs (bone names with or without a `mixamorig:` style prefix) get the humanoid layout; any other rig one body
 * per bone that has children (a one-bone rig: one body), jointed to the nearest ancestor with a body.
 */
object RagdollBuilder {

    /** Layer bit of ragdoll bones; their mask leaves it out, so bones of a ragdoll don't push each other apart. */
    const val BONE_LAYER = 1 shl 31

    private const val MIN_SEGMENT = 1e-4f

    /** A humanoid body: its share of the total mass, capsule radius, and the bone its capsule reaches. */
    private class Part(val mass: Float, val radius: Float, val end: String)

    private val MIXAMO_PARTS = linkedMapOf(
        "Hips" to Part(0.15f, 0.12f, "Spine"),
        "Spine" to Part(0.10f, 0.11f, "Spine1"),
        "Spine1" to Part(0.10f, 0.11f, "Spine2"),
        "Spine2" to Part(0.10f, 0.12f, "Neck"),
        "Head" to Part(0.05f, 0.10f, "HeadTop_End"),

        "LeftUpLeg" to Part(0.10f, 0.07f, "LeftLeg"),
        "LeftLeg" to Part(0.05f, 0.055f, "LeftFoot"),
        "RightUpLeg" to Part(0.10f, 0.07f, "RightLeg"),
        "RightLeg" to Part(0.05f, 0.055f, "RightFoot"),

        "LeftArm" to Part(0.05f, 0.045f, "LeftForeArm"),
        "LeftForeArm" to Part(0.05f, 0.04f, "LeftHand"),
        "RightArm" to Part(0.05f, 0.045f, "RightForeArm"),
        "RightForeArm" to Part(0.05f, 0.04f, "RightHand"),
    )

    private val MIXAMO_JOINTS = listOf(
        "Hips" to "Spine", "Spine" to "Spine1", "Spine1" to "Spine2", "Spine2" to "Head",
        "Hips" to "LeftUpLeg", "LeftUpLeg" to "LeftLeg",
        "Hips" to "RightUpLeg", "RightUpLeg" to "RightLeg",
        "Spine2" to "LeftArm", "LeftArm" to "LeftForeArm",
        "Spine2" to "RightArm", "RightArm" to "RightForeArm",
    )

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
        objectWorld: Matrix4f = Matrix4f(),
    ): Boolean {
        val bones = skeleton.getAllBones().filter { it.index >= 0 }
        if (bones.isEmpty()) return false
        val byBase = bones.associateBy { baseName(it.name) }

        // Which bones get a body, and where each capsule ends
        class Plan(val bone: Bone, val mass: Float, val radius: Float?, val end: Bone?)
        val plans: List<Plan>
        val joints: List<Pair<Bone, Bone>>
        if (byBase.containsKey("Hips") && byBase.containsKey("Spine")) {
            plans = MIXAMO_PARTS.mapNotNull { (base, part) ->
                byBase[base]?.let { Plan(it, part.mass, part.radius, byBase[part.end] ?: mainChild(it)) }
            }
            val bodied = plans.map { it.bone }.toSet()
            joints = MIXAMO_JOINTS.mapNotNull { (a, b) ->
                val pa = byBase[a]; val pb = byBase[b]
                if (pa in bodied && pb in bodied) pa!! to pb!! else null
            }
        } else {
            val bodied = bones.filter { it.children.isNotEmpty() }.ifEmpty { listOf(bones.first()) }
            plans = bodied.map { Plan(it, 1f / bodied.size, null, mainChild(it)) }
            val set = bodied.toSet()
            joints = ArrayList<Pair<Bone, Bone>>().also { genericJoints(skeleton.rootBone, null, set, it) }
        }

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
            val body = physics.createRigidBody(shape, totalMass * plan.mass)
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
        for ((parent, child) in joints) {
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
                swingSpan1 = 0.6f, swingSpan2 = 0.6f, twistSpan = 0.3f,
            ))
        }
        return true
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
