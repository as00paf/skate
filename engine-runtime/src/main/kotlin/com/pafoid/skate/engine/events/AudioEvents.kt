package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f

sealed class AudioEvent(eventName: String) : Event(eventName)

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
 * knows it (a mesh: no cross-fade); null blends the terrain at [point]. [grindSpeed] (m/s) is a skateboard's
 * trucks or deck sliding along a rail, ledge or coping, which plays that surface's grind loop.
 */
data class SurfaceContact(
    val body: GameObject,
    val point: Vector3f,
    val rollSpeed: Float,
    val slideSpeed: Float = 0f,
    val grounded: Boolean = true,
    val surface: String? = null,
    val grindSpeed: Float = 0f,
) : AudioEvent("audio.surface_contact")
