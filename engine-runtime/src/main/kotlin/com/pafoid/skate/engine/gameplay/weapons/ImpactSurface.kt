package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes

/** The surface id a shot or shell met; blank on a character, which has none. */
class ImpactSurface(
    private val lookup: (PhysicsHit) -> String = {
        it.gameObject?.let(SurfaceQueries::surfaceOfMesh)?.id ?: SurfaceTypes.DEFAULT.id
    },
) {
    fun of(hit: PhysicsHit): String = if (Combat.isCharacter(hit.gameObject)) "" else lookup(hit)
}
