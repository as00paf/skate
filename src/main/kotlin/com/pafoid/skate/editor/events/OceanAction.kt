package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

/** Requests from the ocean and terrain inspectors (EDT-163); handled with undoable commands. */
sealed class OceanAction(eventName: String) : Event(eventName) {
    /** "Set 4 km": raise the scene camera's and the viewport's draw distance to 4 km. */
    data object RaiseDrawDistance : OceanAction("ocean.raise_draw_distance")
}
