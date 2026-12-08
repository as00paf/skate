package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.physics3d.destruction.FractureGenerator
import java.io.File

/** Fracture data (PHY-29, EDT-154): the Asset Browser's requests, run as undoable commands by FractureActionHandler. */
sealed class FractureAction(eventName: String) : Event(eventName) {
    /** Build the `.skfracture` of a pre-fractured [model] (one mesh part per piece) and save it beside the model. */
    data class CreateFromModel(val model: File) : FractureAction("fracture.create_from_model")

    /** Open the fracture generator (PHY-53) for [model]. */
    data class OpenGenerator(val model: File) : FractureAction("fracture.open_generator")

    /** Cut [model] into pieces with [settings] and save `<model>_fractured.obj` and its `.skfracture` beside it (PHY-53). */
    data class Generate(val model: File, val settings: FractureGenerator.Settings) : FractureAction("fracture.generate")
}
