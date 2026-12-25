package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

sealed class LoadingEvent(name: String) : Event(name) {
    data class Started(
        val titleKey: String,
        val detail: String = "",
        val showAtOnce: Boolean = false,
        val cancel: (() -> Unit)? = null,
    ) : LoadingEvent("loading.started")

    data class Progressed(val fraction: Float, val stepKey: String, val stepDetail: String = "") :
        LoadingEvent("loading.progressed")

    data object Finished : LoadingEvent("loading.finished")
}
