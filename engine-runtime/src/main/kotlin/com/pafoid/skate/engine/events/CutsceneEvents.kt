package com.pafoid.skate.engine.events

sealed class CutsceneEvents(eventName: String) : Event(eventName) {
    data class Fired(val cutscene: String, val name: String, val payload: String) : CutsceneEvents("cutscene.event")
    data class Finished(val cutscene: String, val skipped: Boolean) : CutsceneEvents("cutscene.finished")
}
