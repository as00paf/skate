package com.pafoid.skate.engine.physics3d.ragdoll

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

private const val MIN_SEGMENT = 1e-4f
private const val MIN_HEIGHT = 0.01f

/**
 * One ragdoll body in bind pose: a capsule along its own Y axis, [height] between the centres of its caps. [world] is
 * its frame in world space, [offset] the same frame in the bone's unscaled frame.
 */
internal class BoneCapsule(
    val bone: Bone,
    val massShare: Float,
    val radius: Float,
    val height: Float,
    val offset: Matrix4f,
    val world: Matrix4f,
) {
    /** World-space centre of the cap at the bone's end of the capsule, or at the far end. */
    fun capCenter(far: Boolean, out: Vector3f): Vector3f =
        world.transformPosition(0f, if (far) height / 2f else -height / 2f, 0f, out)
}

internal class BoneJoint(val parent: Bone, val child: Bone, val limits: RagdollJoint)

/** A [RagdollProfile] resolved against a skeleton in bind pose; entries naming bones the rig lacks are skipped. */
internal class RagdollLayout private constructor(val capsules: List<BoneCapsule>, val joints: List<BoneJoint>) {

    companion object {
        /** An empty [profile], or one naming none of the rig's bones, gives [RagdollBuilder.autoProfile]'s layout. */
        fun of(skeleton: Skeleton, profile: RagdollProfile, objectWorld: Matrix4f): RagdollLayout {
            val find = boneFinder(skeleton)
            val used = profile.takeIf { p -> p.bodies.any { find(it.bone) != null } }
                ?: RagdollBuilder.autoProfile(skeleton)
            val capsules = CapsuleLayout(skeleton, objectWorld).resolve(used, find)
            val bodied = capsules.mapTo(HashSet()) { it.bone }
            val joints = used.joints.mapNotNull { joint ->
                val parent = find(joint.parent)?.takeIf { it in bodied }
                val child = find(joint.child)?.takeIf { it in bodied && it !== parent }
                if (parent == null || child == null) null else BoneJoint(parent, child, joint)
            }
            return RagdollLayout(capsules, joints)
        }
    }
}

private class CapsuleLayout(skeleton: Skeleton, private val objectWorld: Matrix4f) {
    private val parents = HashMap<Bone, Bone>().also { addChildren(skeleton.rootBone, it) }
    private val objectScale = objectWorld.getScale(Vector3f()).let { (it.x + it.y + it.z) / 3f }

    fun resolve(profile: RagdollProfile, find: (String) -> Bone?): List<BoneCapsule> = profile.bodies
        .mapNotNull { body -> find(body.bone)?.let { it to body } }
        .distinctBy { (bone, _) -> bone }
        .map { (bone, body) -> capsule(bone, body, find(body.end)?.takeIf { it !== bone } ?: mainChild(bone)) }

    private fun capsule(bone: Bone, body: RagdollBody, endBone: Bone?): BoneCapsule {
        val boneWorld = bindWorld(bone, objectWorld, Matrix4f())
        val start = boneWorld.getTranslation(Vector3f())
        val end = endBone?.let(::origin) ?: leafEnd(bone, start)
        val rotation = boneWorld.getUnnormalizedRotation(Quaternionf()).normalize()
        val local = Vector3f(end).sub(start).rotate(Quaternionf(rotation).conjugate())
        val length = local.length()
        val offset = Matrix4f().translate(Vector3f(local).mul(0.5f))
        if (length > MIN_SEGMENT) offset.rotate(Quaternionf().rotationTo(WORLD_UP, local))
        val radius = if (body.radius > 0f) body.radius * objectScale else autoRadius(length)
        return BoneCapsule(
            bone = bone,
            massShare = body.mass.coerceAtLeast(0f),
            radius = radius,
            height = (length - 2f * radius).coerceAtLeast(MIN_HEIGHT),
            offset = offset,
            world = Matrix4f().translation(start).rotate(rotation).mul(offset),
        )
    }

    /** A fifth of the capsule's length, between 2 and 10 cm. */
    private fun autoRadius(length: Float) = (length * 0.2f).coerceIn(0.02f, 0.1f)

    /** Half the parent bone's length further along the parent's direction, so a leaf gets a size instead of a stub. */
    private fun leafEnd(bone: Bone, start: Vector3f): Vector3f {
        val parent = parents[bone]?.takeIf { it.index >= 0 } ?: return Vector3f(start)
        return Vector3f(start).sub(origin(parent)).mul(0.5f).add(start)
    }

    private fun origin(bone: Bone) = bindWorld(bone, objectWorld, Matrix4f()).getTranslation(Vector3f())

    private fun addChildren(bone: Bone, out: HashMap<Bone, Bone>) {
        bone.children.forEach {
            out[it] = bone
            addChildren(it, out)
        }
    }
}

/** Finds a bone by name, with or without its rig prefix. */
internal fun boneFinder(skeleton: Skeleton): (String) -> Bone? {
    val bones = skeleton.getAllBones().filter { it.index >= 0 }
    val byName = bones.associateBy { it.name }
    val byBase = bones.associateBy { RagdollBuilder.baseName(it.name) }
    return { name -> if (name.isBlank()) null else byName[name] ?: byBase[RagdollBuilder.baseName(name)] }
}

/** The bone's bind pose in world space: [objectWorld] times the inverse of its inverse bind matrix. */
internal fun bindWorld(bone: Bone, objectWorld: Matrix4f, out: Matrix4f): Matrix4f =
    objectWorld.mul(Matrix4f(bone.inverseBindMatrix).invert(), out)

/** The child a capsule reaches: the one with the most descendants (the limb, not a twist or end bone). */
internal fun mainChild(bone: Bone): Bone? = bone.children.filter { it.index >= 0 }.maxByOrNull(::descendants)

private fun descendants(bone: Bone): Int = bone.children.sumOf { 1 + descendants(it) }
