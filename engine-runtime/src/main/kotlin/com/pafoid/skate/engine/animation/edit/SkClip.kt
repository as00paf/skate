package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import kotlinx.serialization.Serializable

const val SKANIM_FORMAT_VERSION = 1
const val SKANIM_EXTENSION = "skanim"

/**
 * Values are in the runtime `Animation`'s channel space, so an imported clip converts and back without changing how
 * it plays. Seconds, metres, unit quaternions `[x, y, z, w]`; tangents are glTF cubic-spline (value per second).
 */
@Serializable
data class SkClip(
    val version: Int = SKANIM_FORMAT_VERSION,
    val name: String,
    /** For snapping, resampling and the timeline grid; playback is time based. */
    val fps: Float = 30f,
    /** Seconds; keys never go past it. */
    val duration: Float,
    val loop: Boolean = true,
    val humanoid: Boolean = false,
    val mirrored: Boolean = false,
    val tracks: List<SkTrack> = emptyList(),
    val events: List<SkEvent> = emptyList(),
    /** By `IkSetup` chain name: the clip hands limbs to IK over chosen windows. */
    val ikCurves: List<SkIkCurve> = emptyList(),
    val warpWindows: List<SkWarpWindow> = emptyList(),
) {
    fun track(bone: String, path: AnimationPath): SkTrack? = tracks.firstOrNull { it.bone == bone && it.path == path }

    /** Replaces the track with the same bone and path. */
    fun withTrack(track: SkTrack): SkClip {
        val i = tracks.indexOfFirst { it.bone == track.bone && it.path == track.path }
        return copy(tracks = if (i < 0) tracks + track else tracks.toMutableList().also { it[i] = track })
    }

    fun mapTracks(transform: (SkTrack) -> SkTrack): SkClip = copy(tracks = tracks.map(transform))

    fun ikCurve(chain: String): SkIkCurve? = ikCurves.firstOrNull { it.chain == chain }

    fun mapIkCurve(chain: String, transform: (SkIkCurve) -> SkIkCurve): SkClip =
        copy(ikCurves = ikCurves.map { if (it.chain == chain) transform(it) else it })

    fun warpWindow(name: String): SkWarpWindow? = warpWindows.firstOrNull { it.name == name }

    fun mapWarpWindow(name: String, transform: (SkWarpWindow) -> SkWarpWindow): SkClip =
        copy(warpWindows = warpWindows.map { if (it.name == name) transform(it) else it })
}

/** Keys are kept sorted by time. */
@Serializable
data class SkTrack(
    val bone: String,
    val path: AnimationPath,
    val interpolation: InterpolationType = InterpolationType.LINEAR,
    val keys: List<SkKey> = emptyList(),
) {
    val components: Int get() = if (path == AnimationPath.ROTATION) 4 else 3

    val times: FloatArray get() = FloatArray(keys.size) { keys[it].time }
}

@Serializable
enum class TangentMode {
    /** Catmull-Rom, flattened at local extrema so curves do not overshoot. */
    AUTO,
    FLAT,
    LINEAR,
    /** Imported curves, hand-edited handles. */
    FREE,
    /** In and out handles are edited independently. */
    BROKEN;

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

@Serializable
data class SkEvent(val time: Float, val name: String)
