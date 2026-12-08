package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.animation.edit.Reduction
import com.pafoid.skate.engine.animation.edit.RootMotionBake
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.animation.edit.SkWeightKey
import com.pafoid.skate.engine.animation.retarget.RestPoseRetargeter
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton

/**
 * The CC0 parkour clips (ANI-48): Quaternius' Universal Animation Library 1 and 2, free editions, trimmed into
 * [SOURCE] by `tools/scripts/quaternius_parkour.py` (credits in THIRD_PARTY_NOTICES.md). [build] retargets them onto a
 * humanoid rig and authors their warp windows and IK weight curves, as editable `.skanim` clips.
 *
 * The free editions have a climb-up, jumps and a roll, but no vault, hang, shimmy or drop: those moves keep their
 * procedural placeholders (ANI-33 §9.1).
 */
object ParkourClips {
    /** Where the source file and the authored clips are (engine files, kept current by `ShowcaseClipsGoldenTest`). */
    const val DIR = "engine:Animations/Parkour/"

    const val SOURCE = DIR + "QuaterniusParkour.glb"

    /** The engine reference of [spec]'s authored clip. */
    fun reference(spec: Spec) = DIR + spec.file

    /**
     * One authored clip: [source] in [SOURCE] ([seconds] long), saved as [file]. Its warp windows' start and end and
     * its IK weight keys' times are fractions of the clip's length.
     */
    data class Spec(
        val source: String,
        val seconds: Float,
        val file: String,
        val windows: List<SkWarpWindow> = emptyList(),
        /** IK chain name (the Parkour preset's) to its weight keys (fraction of the clip, weight). */
        val curves: Map<String, List<SkWeightKey>> = emptyMap(),
    )

    /** Window names gameplay sets targets for. */
    const val LEDGE = "ledge"
    const val TOP = "top"
    const val LAND = "land"

    private val HANDS_ON_LEDGE = listOf(SkWeightKey(0f, 0f), SkWeightKey(0.15f, 1f), SkWeightKey(0.7f, 1f), SkWeightKey(0.9f, 0f))

    val SPECS = listOf(
        // A 1 m mantle: the hips rise 1 m and move 1.7 m forward, the top reached at 80 %. "ledge" puts the hands on
        // the edge, "top" lands the hips on the top (both may bend the height); the hands hold the edge (IK) meanwhile.
        Spec(
            "ClimbUp_1m", 0.667f, "ParkourClimbUp1m.skanim",
            windows = listOf(SkWarpWindow(LEDGE, 0f, 0.3f, vertical = true), SkWarpWindow(TOP, 0.3f, 0.8f, vertical = true)),
            curves = mapOf("Left hand" to HANDS_ON_LEDGE, "Right hand" to HANDS_ON_LEDGE),
        ),
        Spec("Jump_Start", 1.333f, "ParkourJumpStart.skanim"),
        Spec("Jump_Loop", 2.5f, "ParkourJumpLoop.skanim"),
        Spec("Jump_Land", 1.267f, "ParkourJumpLand.skanim"),
        // Forward 5 m, done at 70 %: "land" ends the roll on a chosen spot.
        Spec("Roll", 1.467f, "ParkourRoll.skanim", windows = listOf(SkWarpWindow(LAND, 0f, 0.7f))),
        Spec("Idle_Loop", 2.5f, "ParkourIdle.skanim"),
    )

    /**
     * The [SPECS] clips from [animations] (loaded from [SOURCE], on [source]'s rig), retargeted onto [target], with
     * their root movement in the hips track (root motion and warping need it) and their windows and curves. The loader
     * names every clip after the file, so they are matched by position: [SPECS] lists them in the file's order (the
     * script's CLIPS).
     */
    fun build(animations: List<Animation>, source: Skeleton, target: Skeleton): List<SkClip> =
        SPECS.zip(animations).map { (spec, clip) -> author(spec, clip, source, target) }

    fun author(spec: Spec, clip: Animation, source: Skeleton, target: Skeleton): SkClip {
        val retargeted = RestPoseRetargeter.retarget(clip, source, target)
        // Reduced: the retargeter keys every bone on every frame, most of them constant (translations, scales).
        val base = Reduction.reduce(RootMotionBake.bake(SkAnimFormat.fromAnimation(retargeted), clip, target))
        val d = base.duration
        return base.copy(
            name = spec.file.substringBeforeLast('.'),
            warpWindows = spec.windows.map { it.copy(start = it.start * d, end = it.end * d) },
            ikCurves = spec.curves.map { (chain, keys) -> SkIkCurve(chain, smooth = true, keys = keys.map { it.copy(time = it.time * d) }) },
        )
    }
}
