package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.assets.project.AssetFolder
import java.util.concurrent.atomic.AtomicBoolean

class AssetBrowserScan(
    private val runIO: (() -> Unit) -> Unit,
    private val build: () -> Map<AssetFolder, List<BrowserEntry>>,
    private val publish: (Map<AssetFolder, List<BrowserEntry>>) -> Unit,
) {
    private val pending = AtomicBoolean(false)
    private val running = AtomicBoolean(false)

    fun request() = pending.set(true)

    fun update() {
        if (!pending.get() || !running.compareAndSet(false, true)) return
        pending.set(false)
        runIO {
            try {
                publish(build())
            } finally {
                running.set(false)
            }
        }
    }
}
