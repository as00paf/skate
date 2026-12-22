package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.ui.actions.ComponentEdits

object InspectorDrafts {
    fun endFrame(frame: Int, anyItemActive: Boolean) {
        StringFields.endFrame(frame)
        flushAudioDrafts(frame)
        settleMaterialEdits(anyItemActive)
        InspectorEditTracker.shared.settle(anyItemActive).forEach {
            ComponentEdits.edit(it.component, it.changes, MultiEdit.mirrorFields(it.component, it.changes))
        }
    }
}
