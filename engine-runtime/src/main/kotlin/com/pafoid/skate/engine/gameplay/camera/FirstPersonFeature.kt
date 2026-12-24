package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.BuiltInFeature

/** The player's look options in every project; they show only over a scene with a first-person camera. */
class FirstPersonFeature : BuiltInFeature {
    override fun register() = Unit

    override fun install(engine: Engine) = FirstPersonLook.options().forEach(engine.gameOptions::register)
}
