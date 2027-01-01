package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.terrain.surface.SurfaceTypes

/** The surface sounds a component plays without naming them, for packing exports with it. */
object SurfaceSoundSets {
    /** A character on its own feet. */
    val CHARACTER: List<String> = clips(SurfaceSoundKind.FOOTSTEP, SurfaceSoundKind.LAND)

    /** A ridden skateboard. */
    val BOARD: List<String> =
        clips(SurfaceSoundKind.ROLL, SurfaceSoundKind.LAND, SurfaceSoundKind.SLIDE, SurfaceSoundKind.GRIND)

    /** A vehicle's tyres. */
    val VEHICLE: List<String> = clips(SurfaceSoundKind.TYRE, SurfaceSoundKind.SKID)

    /** On any built-in or overlay surface, water splashes included. */
    private fun clips(vararg kinds: SurfaceSoundKind): List<String> =
        (SurfaceTypes.BUILT_IN + OverlaySurfaces.ALL)
            .flatMap { surface -> kinds.flatMap { SurfaceSounds.placeholderClips(surface, it) } }
            .distinct()
}
