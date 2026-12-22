package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.animation.retarget.JointRemap
import com.pafoid.skate.engine.animation.retarget.JointRemapResult
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.components.MAX_BONES
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothWeightSource
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.TreeSet

sealed interface ClothRigResult {
    data class Built(val rig: ClothRig) : ClothRigResult

    data class Refused(val reason: String) : ClothRigResult
}

/** Joints and weights of one mesh part, four per vertex. */
class SkinWeights(val joints: IntArray, val weights: FloatArray)

/**
 * A garment skinned partly by simulated cloth. [skeleton] is the garment's own: first the wearer's bones it still uses
 * ([bodyBones] gives their index in the wearer's skeleton), then one cloth bone per particle of [proxy]. [skins] holds
 * the garment's joints and weights on it, one per mesh part. [SkinnedClothDriver] writes its palette every frame.
 */
class ClothRig private constructor(
    val proxy: ClothProxy,
    val bodyBones: IntArray,
    val skeleton: Skeleton,
    val skins: List<SkinWeights>,
) {
    /** The caller uploads the parts again; [parts] are the ones the rig was built from. */
    fun apply(parts: List<MeshPart>): List<MeshPart> {
        require(parts.size == skins.size) { "the rig has ${skins.size} parts, got ${parts.size}" }
        return parts.mapIndexed { i, part -> part.copy(joints = skins[i].joints, weights = skins[i].weights) }
    }

    companion object {
        /**
         * [source] is the garment file's own skeleton, [wearer] the body's; bones match as in [JointRemap]. Vertices
         * above the profile's cut keep their weights. Heights and distances are in the wearer's model space.
         */
        fun build(
            parts: List<MeshPart>,
            source: Skeleton,
            wearer: Skeleton,
            profile: ClothProfile,
        ): ClothRigResult = when (val remap = JointRemap.remap(parts, source, wearer)) {
            is JointRemapResult.Refused -> ClothRigResult.Refused(remap.reason)
            is JointRemapResult.Remapped -> build(parts, remap.joints, wearer, profile)
        }

        private fun build(
            parts: List<MeshPart>,
            joints: List<IntArray>,
            wearer: Skeleton,
            profile: ClothProfile,
        ): ClothRigResult {
            val names = JointRemap.names(wearer)
            val cutBone = JointRemap.table(listOf(profile.freeBelowBone), names).single()
            val pins = JointRemap.table(profile.pinBones.map { it.ifBlank { null } }, names)
            val missing = profile.pinBones.filterIndexed { i, name -> name.isNotBlank() && pins[i] < 0 } +
                listOfNotNull(profile.freeBelowBone.takeIf { cutBone < 0 })
            val bone = wearer.bones.getOrNull(cutBone)
            if (bone == null || missing.isNotEmpty()) {
                return ClothRigResult.Refused("cloth bones not in the wearer's skeleton: ${missing.joinToString()}")
            }
            val axis = Matrix4f(bone.inverseBindMatrix).invert().getTranslation(Vector3f())
            val region = ClothRegion.of(parts, profile, axis.y + profile.freeBelowOffset)
            return problemOf(parts, region, profile)?.let(ClothRigResult::Refused) ?: run {
                val proxy = ProxyLayout(parts, joints, region, profile).build(axis, names.size, cutBone, pins.toList())
                assemble(proxy, ClothReweight(proxy).apply(parts, joints, region), wearer)
            }
        }

        private fun problemOf(parts: List<MeshPart>, region: ClothRegion, profile: ClothProfile): String? = when {
            profile.weightSource == ClothWeightSource.VERTEX_COLOR_R && !ClothRegion.isPainted(parts) ->
                "the garment has no painted vertex colours"
            region.isEmpty && profile.weightSource == ClothWeightSource.VERTEX_COLOR_R ->
                "no vertices painted as cloth"
            region.isEmpty -> "no vertices below the cloth cut at ${region.top} m"
            else -> null
        }

        private fun assemble(proxy: ClothProxy, skins: List<SkinWeights>, wearer: Skeleton): ClothRigResult {
            val used = TreeSet<Int>()
            for (skin in skins) {
                for (k in skin.joints.indices) if (skin.weights[k] > 0f && skin.joints[k] >= 0) used += skin.joints[k]
            }
            val bodyBones = used.toIntArray()
            val size = bodyBones.size + proxy.particleCount
            if (size > MAX_BONES) {
                return ClothRigResult.Refused("$size palette bones, over the limit of $MAX_BONES")
            }
            val slotOf = HashMap<Int, Int>()
            bodyBones.forEachIndexed { slot, bone -> slotOf[bone] = slot }
            for (skin in skins) {
                for (k in skin.joints.indices) {
                    val joint = skin.joints[k]
                    skin.joints[k] = when {
                        skin.weights[k] <= 0f -> 0
                        joint < 0 -> bodyBones.size + ClothReweight.particleOf(joint)
                        else -> slotOf.getValue(joint)
                    }
                }
            }
            return ClothRigResult.Built(ClothRig(proxy, bodyBones, skeleton(proxy, bodyBones, wearer), skins))
        }

        private fun skeleton(proxy: ClothProxy, bodyBones: IntArray, wearer: Skeleton): Skeleton {
            val root = Bone(-1, "ClothRig")
            bodyBones.forEachIndexed { slot, index ->
                val bone = checkNotNull(wearer.bones[index]) { "the wearer has no bone $index" }
                val bind = Matrix4f(bone.inverseBindMatrix).invert()
                root.addChild(boundBone(slot, bone.name, bind, bone.inverseBindMatrix))
            }
            val frames = proxy.frames()
            for (i in 0 until proxy.particleCount) {
                val bind = frames.frame(proxy.positions, i, Matrix4f())
                val name = "Cloth_${i / proxy.columns}_${i % proxy.columns}"
                root.addChild(boundBone(bodyBones.size + i, name, bind, bind.invertAffine(Matrix4f())))
            }
            return Skeleton(root, bodyBones.size + proxy.particleCount)
        }

        private fun boundBone(index: Int, name: String, bind: Matrix4f, inverseBind: Matrix4f) =
            Bone(index, name, bind).also { it.inverseBindMatrix.set(inverseBind) }
    }
}
