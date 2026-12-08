package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f


sealed class AudioEvent(eventName: String) : Event(eventName)

data class AudioPlay(val sourceName: String, val is3D: Boolean) : AudioEvent("audio.play")
data class AudioStop(val sourceName: String) : AudioEvent("audio.stop")
data class AudioVolumeChange(val sourceName: String, val volume: Float) : AudioEvent("audio.volume_change")
data class AudioListenerMove(val position: Vector3f, val velocity: Vector3f) : AudioEvent("audio.listener_move")

/**
 * [body] landed at [point] with an impact [speed] in m/s (REN-44 §6, published by gameplay): `AudioSystem` plays the
 * `.land` set of the surface there, louder for harder landings. [surface] is the surface id when the caller knows it
 * (`SurfaceQueries.surfaceOf(hit)` for a ramp or rail mesh); null looks up the terrain or water at [point].
 */
data class SurfaceLanded(
    val body: GameObject,
    val point: Vector3f,
    val speed: Float,
    val surface: String? = null,
) : AudioEvent("audio.surface_landed")

/**
 * The wheel contact of [body] (a board, a cart) this step (REN-44 §6, published by gameplay every fixed step while it
 * rolls or slides): `AudioSystem` keeps one roll loop per body, cross-faded between the two strongest surfaces at
 * [point] and pitched with [rollSpeed] (m/s), and a slide loop for [slideSpeed] (sideways m/s, powerslides and
 * reverts). Not [grounded] (in the air) fades both out; a body that stops publishing fades out after
 * `SurfaceAudioConfig.contactTimeout`. [surface] is the surface id when the caller knows it (a mesh: no cross-fade);
 * null blends the terrain at [point].
 */
data class SurfaceContact(
    val body: GameObject,
    val point: Vector3f,
    val rollSpeed: Float,
    val slideSpeed: Float = 0f,
    val grounded: Boolean = true,
    val surface: String? = null,
) : AudioEvent("audio.surface_contact")
