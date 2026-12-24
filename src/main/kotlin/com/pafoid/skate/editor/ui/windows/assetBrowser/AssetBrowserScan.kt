package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.assets.project.AssetFolder
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class AssetBrowserScan(
    private val runIO: (() -> Unit) -> Unit,
    private val build: () -> Map<AssetFolder, List<BrowserEntry>>,
    private val publish: (Map<AssetFolder, List<BrowserEntry>>) -> Unit,
    private val projectRoot: () -> File? = { null },
) {
    private val pending = AtomicBoolean(false)
    private val running = AtomicBoolean(false)

    private class Done(val root: File?)

    @Volatile
    private var done: Done? = null

    val isFirst: Boolean get() = done.let { it == null || it.root != projectRoot() }

    fun request() = pending.set(true)

    fun update() {
        if (!pending.get() || !running.compareAndSet(false, true)) return
        pending.set(false)
        val root = projectRoot()
        runIO {
            try {
                publish(build())
            } finally {
                done = Done(root)
                running.set(false)
            }
        }
    }
}
