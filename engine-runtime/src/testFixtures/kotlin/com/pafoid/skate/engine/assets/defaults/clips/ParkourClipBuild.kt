package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.edit.Reduction
import com.pafoid.skate.engine.animation.edit.RootMotionBake
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.retarget.RestPoseRetargeter
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton

/** The generator of [ParkourClips]: the engine ships what it built, `ShowcaseClipsGoldenTest` keeps it current. */
object ParkourClipBuild {
    /**
     * The loader names every clip after the file, so clips are matched by position: [ParkourClips.SPECS] lists them in
     * the file's order. Root movement goes into the hips track because root motion and warping need it.
     */
    fun build(animations: List<Animation>, source: Skeleton, target: Skeleton): List<SkClip> =
        ParkourClips.SPECS.zip(animations).map { (spec, clip) -> author(spec, clip, source, target) }

    fun author(spec: ParkourClips.Spec, clip: Animation, source: Skeleton, target: Skeleton): SkClip {
        val retargeted = RestPoseRetargeter.retarget(clip, source, target)
        // Reduced: the retargeter keys every bone on every frame, most of them constant (translations, scales).
        val base = Reduction.reduce(RootMotionBake.bake(SkAnimFormat.fromAnimation(retargeted), clip, target))
        val d = base.duration
        return base.copy(
            name = spec.file.substringBeforeLast('.'),
            warpWindows = spec.windows.map { it.copy(start = it.start * d, end = it.end * d) },
            ikCurves = spec.curves.map { (chain, keys) ->
                SkIkCurve(chain, smooth = true, keys = keys.map { it.copy(time = it.time * d) })
            },
        )
    }
}
