package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.events.Event

/** A button was activated, by a pointer release over it or by confirm (Enter, gamepad A) while it had focus. */
data class UiButtonClicked(val button: GameObject) : Event("ui.clicked")

/** Keyboard/gamepad/pointer focus moved; either side is null when nothing had or has focus. Published once per frame. */
data class UiFocusChanged(val previous: GameObject?, val focused: GameObject?) : Event("ui.focus_changed")

/** The player submitted a text input: Enter while it had the focus, or Done (or Start) on its on-screen keyboard. */
data class UiTextSubmitted(val input: GameObject, val text: String) : Event("ui.text_submitted")
