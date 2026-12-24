package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.engine.core.EventSystem

object AssetBrowserRefresh {
    fun subscribe(eventSystem: EventSystem, refresh: () -> Unit) {
        eventSystem.subscribe<FileSystemEvent.FileSystemChangedEvent> { refresh() }
    }
}
