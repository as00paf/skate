package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

sealed class RenderGraphAction(eventName: String) : Event(eventName) {
    data class SetPassEnabled(val passId: String, val enabled: Boolean, val stageId: String? = null) :
        RenderGraphAction("render_graph.set_pass_enabled")

    object EnableAll : RenderGraphAction("render_graph.enable_all")
}
