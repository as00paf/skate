package com.pafoid.skate.game.prefabs

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes

/**
 * Surface finish of a prefab: its texture and its [surface] id (`SurfaceTypes`), which sets the board's roll and landing
 * sounds on it (GPL-52) and its grip.
 */
enum class MaterialType(val displayName: String, val texturePath: String, val surface: String) {
    CONCRETE("Concrete", EngineDefaults.Textures.CONCRETE_SIMPLE, SurfaceTypes.PARK_CONCRETE.id),
    WOOD_BROWN("Wood (Brown)", EngineDefaults.Textures.WOOD_BROWN, SurfaceTypes.PLYWOOD.id),
    WOOD_LIGHT("Wood (Light)", EngineDefaults.Textures.WOOD_LIGHT, SurfaceTypes.PLYWOOD.id),
    WOOD_TAN("Wood (Tan)", EngineDefaults.Textures.WOOD_TAN, SurfaceTypes.PLYWOOD.id),
    WOOD_DARK("Wood (Dark)", EngineDefaults.Textures.WOOD_DARK, SurfaceTypes.PLYWOOD.id),
    METAL("Metal", EngineDefaults.Textures.METAL, SurfaceTypes.METAL.id) // Fallback
}