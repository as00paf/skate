package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.physics3d.destruction.FractureGenerator
import java.io.File

sealed class FractureAction(eventName: String) : Event(eventName) {
    data class CreateFromModel(val model: File) : FractureAction("fracture.create_from_model")

    data class OpenGenerator(val model: File) : FractureAction("fracture.open_generator")

    data class Generate(val model: File, val settings: FractureGenerator.Settings) : FractureAction("fracture.generate")
}
