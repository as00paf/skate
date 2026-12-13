package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

sealed class LoadingEvent(name: String) : Event(name) {
    data class Started(val titleKey: String, val detail: String = "", val showAtOnce: Boolean = false) : LoadingEvent("loading.started")

    /** [fraction] of the whole operation is done (0..1); [stepKey] is the string key of the current step. */
    data class Progressed(val fraction: Float, val stepKey: String, val stepDetail: String = "") : LoadingEvent("loading.progressed")

    data object Finished : LoadingEvent("loading.finished")
}
