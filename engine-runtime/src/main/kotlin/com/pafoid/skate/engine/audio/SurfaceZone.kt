package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable

/** How a [SurfaceZone] changes what a contact inside it sounds like. */
enum class SurfaceZoneMode {
    /** The zone's surface is heard instead of the ground's (a carpet in a concrete hall). */
    REPLACE,

    /** The zone's surface is heard on top of the ground's (asphalt step + puddle splash). */
    LAYER,
}

/** The volume of a [SurfaceZone], sized by the entity's `Transform` like the engine's unit cube and sphere. */
enum class SurfaceZoneShape {
    /** Half-size per axis = the absolute scale on that axis; rotated with the entity. */
    BOX,

    /** Radius = the largest absolute scale. */
    SPHERE,
}

/**
 * A local surface for footsteps, landings and roll, slide and grind loops: a puddle on asphalt, glass shards on a
 * pavement, a carpet in a hall. Sound only; physics still reads the ground's surface.
 *
 * [surface] is a surface id: a built-in, a project `.sksurface`, or the zone-only [OverlaySurfaces]. The weight is 1
 * inside and falls to 0 over the last [falloff] metres before the edge (a box fades at its sides, not its top and
 * bottom), so loops cross-fade at the rim. Where zones overlap, the highest [priority] wins, per mode.
 */
@Serializable
data class SurfaceZone(
    var surface: String = OverlaySurfaces.PUDDLE.id,
    var mode: SurfaceZoneMode = SurfaceZoneMode.LAYER,
    var shape: SurfaceZoneShape = SurfaceZoneShape.BOX,
    @Range(min = 0.0, step = 0.05) var falloff: Float = 0.25f,
    var priority: Int = 0,
) : Component()
