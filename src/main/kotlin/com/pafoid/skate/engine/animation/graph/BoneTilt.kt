package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import kotlinx.serialization.Serializable
import org.joml.Matrix4f
import org.joml.Vector3f

/** Model-space axis a [BoneTiltDef] turns around (the character faces +Z, up is +Y). */
enum class TiltAxis { X, Y, Z }

/**
 * A rotation of [bone] (and everything under it) driven by a float [parameter], added after the clip (GPL-29: the
 * swimmer's `swimPitch` lays the body along the swim direction). The bone turns about its own position, around the
 * character's model-space [axis], by `parameter * degreesPerUnit` degrees: around X, positive raises the front (nose
 * up). [states] limits it to those controller states, faded in and out with their crossfades; empty: every state.
 */
@Serializable
data class BoneTiltDef(
    /** Bone name, or any name of the same humanoid bone (`Hips`, `mixamorig:Hips`...). */
    val bone: String,
    val parameter: String,
    val axis: TiltAxis = TiltAxis.X,
    val degreesPerUnit: Float = 1f,
    val states: List<String> = emptyList(),
)

/** Applies [BoneTiltDef]s to a local pose. Pure: no GL, no ECS. */
object BoneTilts {
    private val parentGlobal = Matrix4f()
    private val turn = Matrix4f()
    private val pivot = Vector3f()

    /**
     * Turns each tilt's bone in [locals] (local transforms by bone index of [skeleton]) by its parameter in
     * [parameters], times [weight] (0..1, the share of the tilt's states on screen). Returns whether anything turned.
     */
    fun apply(tilts: List<BoneTiltDef>, parameters: AnimParameters, skeleton: Skeleton, locals: Array<Matrix4f>, weight: (BoneTiltDef) -> Float = { 1f }): Boolean {
        var turned = false
        for (tilt in tilts) {
            val degrees = parameters.getFloat(tilt.parameter) * tilt.degreesPerUnit * weight(tilt).coerceIn(0f, 1f)
            if (degrees == 0f) continue
            val bone = resolve(skeleton, tilt.bone) ?: continue
            if (bone.index !in locals.indices) continue
            parentGlobal(skeleton, bone, locals, parentGlobal)
            // global' = T(p) R T(-p) global, so local' = parent^-1 T(p) R T(-p) parent local.
            val global = Matrix4f(parentGlobal).mul(locals[bone.index])
            global.getTranslation(pivot)
            val radians = Math.toRadians(degrees.toDouble()).toFloat()
            turn.translation(pivot)
            when (tilt.axis) {
                // Around X, + lifts +Z (the front) toward +Y.
                TiltAxis.X -> turn.rotateX(-radians)
                TiltAxis.Y -> turn.rotateY(radians)
                TiltAxis.Z -> turn.rotateZ(radians)
            }
            turn.translate(-pivot.x, -pivot.y, -pivot.z)
            turn.mul(global, global)
            parentGlobal.invert().mul(global, locals[bone.index])
            turned = true
        }
        return turned
    }

    /** [skeleton]'s bone named [name], else the bone of the same humanoid slot. */
    fun resolve(skeleton: Skeleton, name: String): Bone? {
        skeleton.getBoneByName(name)?.let { return it }
        val slot = HumanoidBone.fromName(name) ?: return null
        return skeleton.getAllBones().firstOrNull { HumanoidBone.fromName(it.name) == slot }
    }

    private fun parentGlobal(skeleton: Skeleton, bone: Bone, locals: Array<Matrix4f>, out: Matrix4f): Matrix4f {
        out.identity()
        val path = ArrayList<Bone>()
        if (!pathTo(skeleton.rootBone, bone, path)) return out
        for (b in path.dropLast(1)) if (b.index in locals.indices) out.mul(locals[b.index])
        return out
    }

    private fun pathTo(from: Bone, target: Bone, path: MutableList<Bone>): Boolean {
        path += from
        if (from === target) return true
        for (child in from.children) if (pathTo(child, target, path)) return true
        path.removeAt(path.size - 1)
        return false
    }
}
