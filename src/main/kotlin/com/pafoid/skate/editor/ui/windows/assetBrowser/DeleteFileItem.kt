package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

object DeleteFileItem {
    private const val KEY = "context.project.delete"

    fun render(strings: StringManager, entry: BrowserEntry) {
        if (entry.isEngineOnly) return
        ImGui.separator()
        if (strings.tipped(ImGui.menuItem("${Icons.TRASH} ${strings.getString(KEY)}"), KEY)) {
            EditorViews.project.deleteFile(entry.path)
        }
    }
}
