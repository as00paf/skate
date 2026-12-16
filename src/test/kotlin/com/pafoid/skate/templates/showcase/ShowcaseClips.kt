package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.animation.edit.Reduction
import com.pafoid.skate.engine.animation.edit.RootMotionBake
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.animation.edit.SkWeightKey
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton

/**
 * The generators of the Feature Showcase's engine clips ([FeatureShowcase.WARP_CLIP_SOURCE],
 * [FeatureShowcase.IK_CURVE_CLIP_SOURCE]). The scene loads the committed files; `ShowcaseClipsGoldenTest` keeps them
 * equal to what these build.
 */
object ShowcaseClips {
    fun warpClip(walk: Animation, skeleton: Skeleton): SkClip {
        val base = Reduction.reduce(RootMotionBake.bake(SkAnimFormat.fromAnimation(walk), walk, skeleton))
        val d = base.duration
        return base.copy(
            name = FeatureShowcase.WARP_CLIP.substringBeforeLast('.'),
            warpWindows = listOf(SkWarpWindow(FeatureShowcase.WARP_WINDOW, 0.2f * d, 0.8f * d)),
        )
    }

    /** Weight 0, rising to 1 from 30 to 45 % of the cycle, back to 0 at 70 %. */
    fun ikCurveClip(walk: Animation): SkClip {
        val base = Reduction.reduce(SkAnimFormat.fromAnimation(walk))
        val d = base.duration
        val keys = listOf(
            SkWeightKey(0f, 0f), SkWeightKey(0.3f * d, 0f), SkWeightKey(0.45f * d, 1f),
            SkWeightKey(0.55f * d, 1f), SkWeightKey(0.7f * d, 0f),
        )
        val curve = SkIkCurve(FeatureShowcase.IK_CURVE_CHAIN, smooth = true, keys = keys)
        return base.copy(name = FeatureShowcase.IK_CURVE_CLIP.substringBeforeLast('.'), ikCurves = listOf(curve))
    }
}
