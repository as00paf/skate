package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.editor.imgui.WindowManager

object InspectorDrafts {
    fun endFrame(events: EventSystem, frame: Int, anyItemActive: Boolean) {
        StringFields.endFrame(events, frame)
        flushAudioDrafts(events, frame)
        settleMaterialEdits(events, anyItemActive)
        InspectorEditTracker.shared.settle(anyItemActive).forEach {
            events.publish(ComponentFieldAction.Edited(it.component, it.changes, MultiEdit.mirrorFields(it.component, it.changes)))
        }
    }
}
