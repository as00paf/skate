package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.events.Event

/** A button was activated, by a pointer release over it or by confirm (Enter, gamepad A) while it had focus. */
data class UiButtonClicked(val button: GameObject) : Event("ui.clicked")

/** Keyboard/gamepad/pointer focus moved; either side is null when nothing had or has focus. Published once per frame. */
data class UiFocusChanged(val previous: GameObject?, val focused: GameObject?) : Event("ui.focus_changed")

/**
 * The pointer moved from one widget to another, or a widget appeared or left under it; either side is null for none.
 * It tells where the pointer is, not what has the focus: a pointer at rest still hovers its widget while the keyboard
 * moves the focus away. A finger hovers only while it touches. Published once per frame.
 */
data class UiHoverChanged(val previous: GameObject?, val hovered: GameObject?) : Event("ui.hover_changed")

/** The player moved a slider to [value]: a drag, a click on its track, or left and right while it had the focus. */
data class UiSliderChanged(val slider: GameObject, val value: Float) : Event("ui.value_changed")

/** The player submitted a text input: Enter while it had the focus, or Done (or Start) on its on-screen keyboard. */
data class UiTextSubmitted(val input: GameObject, val text: String) : Event("ui.text_submitted")
