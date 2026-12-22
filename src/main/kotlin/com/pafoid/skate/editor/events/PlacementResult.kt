package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

data class PlacementResult(val message: String, val warning: Boolean = false) : Event("placement.result")
