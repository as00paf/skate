package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import kotlinx.serialization.Serializable

const val SKANIM_FORMAT_VERSION = 1
const val SKANIM_EXTENSION = "skanim"

/**
 * Editable animation clip, stored as `*.skanim` JSON.
 *
 * Values are in the same channel space as the runtime `Animation` (what `AnimationLoader` produces), so an
 * imported clip converts to a `SkClip` and back without changing how it plays. Times are seconds, translations
 * metres, rotations unit quaternions `[x, y, z, w]`. Tangents are glTF cubic-spline tangents (value per second).
 */
@Serializable
data class SkClip(
    val version: Int = SKANIM_FORMAT_VERSION,
    val name: String,
    /** Editing frame rate: snapping, resampling and the timeline grid. Playback is time based. */
    val fps: Float = 30f,
    /** Clip length in seconds; keys never go past it. */
    val duration: Float,
    val loop: Boolean = true,
    /** Hint for tools: the clip targets a humanoid rig (see `HumanoidBone`). */
    val humanoid: Boolean = false,
    /** The clip was mirrored left ↔ right in the Animation editor (its Mirror toggle shows this). */
    val mirrored: Boolean = false,
    val tracks: List<SkTrack> = emptyList(),
    val events: List<SkEvent> = emptyList(),
    /** IK weight curves by `IkSetup` chain name (ANI-32): the clip hands limbs to IK over chosen windows. */
    val ikCurves: List<SkIkCurve> = emptyList(),
    /** Warp windows (ANI-47): spans whose root motion bends to land on a target gameplay sets. */
    val warpWindows: List<SkWarpWindow> = emptyList(),
) {
    fun track(bone: String, path: AnimationPath): SkTrack? = tracks.firstOrNull { it.bone == bone && it.path == path }

    /** Returns a copy with [track] added, or replacing the track with the same bone and path. */
    fun withTrack(track: SkTrack): SkClip {
        val i = tracks.indexOfFirst { it.bone == track.bone && it.path == track.path }
        return copy(tracks = if (i < 0) tracks + track else tracks.toMutableList().also { it[i] = track })
    }

    fun mapTracks(transform: (SkTrack) -> SkTrack): SkClip = copy(tracks = tracks.map(transform))

    fun ikCurve(chain: String): SkIkCurve? = ikCurves.firstOrNull { it.chain == chain }

    /** Returns a copy with the curve of [chain] transformed (unchanged when the clip has no such curve). */
    fun mapIkCurve(chain: String, transform: (SkIkCurve) -> SkIkCurve): SkClip =
        copy(ikCurves = ikCurves.map { if (it.chain == chain) transform(it) else it })

    fun warpWindow(name: String): SkWarpWindow? = warpWindows.firstOrNull { it.name == name }

    /** Returns a copy with the window [name] transformed (unchanged when the clip has no such window). */
    fun mapWarpWindow(name: String, transform: (SkWarpWindow) -> SkWarpWindow): SkClip =
        copy(warpWindows = warpWindows.map { if (it.name == name) transform(it) else it })
}

/** One animated property of one bone. Keys are kept sorted by time. */
@Serializable
data class SkTrack(
    val bone: String,
    val path: AnimationPath,
    val interpolation: InterpolationType = InterpolationType.LINEAR,
    val keys: List<SkKey> = emptyList(),
) {
    /** Floats per value: 4 for rotations (quaternion), 3 for translation and scale. */
    val components: Int get() = if (path == AnimationPath.ROTATION) 4 else 3

    val times: FloatArray get() = FloatArray(keys.size) { keys[it].time }
}

/** How a key's tangents are derived for [InterpolationType.CUBIC_SPLINE] tracks. */
@Serializable
enum class TangentMode {
    /** Smooth (Catmull-Rom), flattened at local extrema so curves do not overshoot. */
    AUTO,
    /** Zero slope: the curve eases in and out of the key. */
    FLAT,
    /** Slopes of the straight lines to the neighbouring keys. */
    LINEAR,
    /** Uses the stored [SkKey.inTangent] / [SkKey.outTangent] (imported curves, hand-edited handles). */
    FREE,
    /** Like [FREE], but the in and out handles are edited independently (a corner in the curve). */
    BROKEN;

    /** The key keeps its own stored tangents ([FREE] or [BROKEN]). */
    val stored: Boolean get() = this == FREE || this == BROKEN
}

@Serializable
data class SkKey(
    val time: Float,
    val value: List<Float>,
    val tangentMode: TangentMode = TangentMode.AUTO,
    val inTangent: List<Float>? = null,
    val outTangent: List<Float>? = null,
)

/** Named marker at [time] seconds (footsteps, sounds, gameplay hooks). */
@Serializable
data class SkEvent(val time: Float, val name: String)
