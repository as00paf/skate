package com.pafoid.skate.engine.physics3d.cloth

import com.pafoid.skate.engine.settings.GraphicsQuality

/** Engine-wide cloth settings, set from the graphics settings; LOW halves the solver's iterations and sub-steps. */
object ClothSettings {
    @Volatile
    var quality: GraphicsQuality = GraphicsQuality.HIGH
}
