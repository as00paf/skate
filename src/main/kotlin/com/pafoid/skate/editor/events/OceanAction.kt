package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

sealed class OceanAction(eventName: String) : Event(eventName) {
    data object RaiseDrawDistance : OceanAction("ocean.raise_draw_distance")
}
