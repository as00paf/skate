package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

/** What the last placement tool did, shown under its buttons in the Placement window. */
data class PlacementResult(val message: String, val warning: Boolean = false) : Event("placement.result")
