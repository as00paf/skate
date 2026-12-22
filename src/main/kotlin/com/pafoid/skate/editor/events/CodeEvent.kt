package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.scripting.code.CodeState
import com.pafoid.skate.engine.events.Event

sealed class CodeEvent(eventName: String) : Event(eventName) {
    /** Published on the main thread whenever the compile state or the error list changes. */
    data class StateChanged(val state: CodeState) : CodeEvent("code.state_changed")
}
