package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.editor.settings.ViewportAspectStore

class SettingsViewportAspectStore(private val settings: EditorSettingsManager) : ViewportAspectStore {
    override var viewportAspect: ViewportAspect
        get() = settings.editorSettings.viewportAspect
        set(value) {
            if (value != settings.editorSettings.viewportAspect) settings.update { it.copy(viewportAspect = value) }
        }
}
