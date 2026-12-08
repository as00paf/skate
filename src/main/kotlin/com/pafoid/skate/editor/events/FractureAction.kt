package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import java.io.File

/** Fracture data (PHY-29, EDT-154): the Asset Browser's requests, run as undoable commands by FractureActionHandler. */
sealed class FractureAction(eventName: String) : Event(eventName) {
    /** Build the `.skfracture` of a pre-fractured [model] (one mesh part per piece) and save it beside the model. */
    data class CreateFromModel(val model: File) : FractureAction("fracture.create_from_model")
}
