package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.engine.events.Event

sealed class TransformAction(eventName: String) : Event(eventName) {
    data class Edited(val entry: TransformCommand.Entry, val mirrors: List<TransformCommand.Entry> = emptyList()) : TransformAction("transform.edited")
}
