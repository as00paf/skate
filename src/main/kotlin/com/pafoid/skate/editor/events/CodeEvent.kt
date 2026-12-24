package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.scripting.code.CodeState
import com.pafoid.skate.engine.events.Event

sealed class CodeEvent(eventName: String) : Event(eventName) {
    data class StateChanged(val state: CodeState) : CodeEvent("code.state_changed")
}
