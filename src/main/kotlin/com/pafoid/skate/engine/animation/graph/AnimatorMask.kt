package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import kotlinx.serialization.Serializable

enum class MaskPreset { FULL_BODY, UPPER_BODY, LOWER_BODY, SUBTREE }

/** Bones outside the mask keep the base pose: the inspector's clip while it plays, else the bind pose. */
@Serializable
data class AnimatorMaskDef(
    val preset: MaskPreset = MaskPreset.FULL_BODY,
    /** Bone name or humanoid name such as "LeftArm". */
    val rootBone: String = "",
) {
    val isFullBody: Boolean get() = preset == MaskPreset.FULL_BODY || (preset == MaskPreset.SUBTREE && rootBone.isBlank())

    /** Null when the controller drives every bone. */
    fun build(skeleton: Skeleton): BoneMask? = when {
        isFullBody -> null
        preset == MaskPreset.UPPER_BODY -> BoneMask.upperBody(skeleton)
        preset == MaskPreset.LOWER_BODY -> BoneMask.invert(BoneMask.upperBody(skeleton))
        else -> BoneMask.subtree(skeleton, rootBone)
    }
}
