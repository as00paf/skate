package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.assets.loading.AssetPreloader
import com.pafoid.skate.engine.assets.loading.Preload
import com.pafoid.skate.engine.scripting.api.ScriptPreload

/**
 * `ctx.scene.preload` of one script over [preloader]. The ready callback runs through [deliver]. Without an engine
 * (null [preloader]) nothing loads and every call is ready, as spawning works without it.
 */
class ScriptPreloads(
    private val preloader: AssetPreloader? = null,
    private val deliver: (() -> Unit) -> Unit = { it() },
    private val warn: (String) -> Unit = {},
) {
    fun preload(prefabs: List<String>, onReady: (ScriptPreload) -> Unit): ScriptPreload {
        if (preloader == null) {
            warn("Nothing can be loaded ahead here")
            deliver { onReady(NothingAhead) }
            return NothingAhead
        }
        val preload = preloader.preload(prefabs)
        val facade = PreloadFacade(preload)
        preload.onReady { deliver { onReady(facade) } }
        return facade
    }
}

private class PreloadFacade(private val preload: Preload) : ScriptPreload {
    override val progress: Float get() = preload.progress
    override val ready: Boolean get() = preload.isReady
    override val cancelled: Boolean get() = preload.isCancelled
    override val failures: List<String> get() = preload.failures
}

private object NothingAhead : ScriptPreload {
    override val progress = 1f
    override val ready = true
    override val cancelled = false
    override val failures = emptyList<String>()
}
