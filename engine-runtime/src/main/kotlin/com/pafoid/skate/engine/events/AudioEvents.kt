package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f


sealed class AudioEvent(eventName: String) : Event(eventName)

data class AudioPlay(val sourceName: String, val is3D: Boolean) : AudioEvent("audio.play")
data class AudioStop(val sourceName: String) : AudioEvent("audio.stop")
data class AudioVolumeChange(val sourceName: String, val volume: Float) : AudioEvent("audio.volume_change")
data class AudioListenerMove(val position: Vector3f, val velocity: Vector3f) : AudioEvent("audio.listener_move")

/**
 * [surface] is the surface id when the caller knows it (`SurfaceQueries.surfaceOf(hit)` for a ramp or rail mesh); null
 * looks up the terrain or water at [point]. [speed] is in m/s.
 */
data class SurfaceLanded(
    val body: GameObject,
    val point: Vector3f,
    val speed: Float,
    val surface: String? = null,
) : AudioEvent("audio.surface_landed")

/**
 * Published every fixed step while the body rolls or slides. [rollSpeed] and [slideSpeed] are in m/s. A body that
 * stops publishing fades out after `SurfaceAudioConfig.contactTimeout`. [surface] is the surface id when the caller
 * knows it (a mesh: no cross-fade); null blends the terrain at [point].
 */
data class SurfaceContact(
    val body: GameObject,
    val point: Vector3f,
    val rollSpeed: Float,
    val slideSpeed: Float = 0f,
    val grounded: Boolean = true,
    val surface: String? = null,
) : AudioEvent("audio.surface_contact")
