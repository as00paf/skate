package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

data class EditorError(
    val titleKey: String,
    val detail: String? = null,
    val messageKey: String = titleKey.removeSuffix(".title") + ".message",
    val messageArgs: List<Any> = emptyList(),
) : Event("editor.error")
