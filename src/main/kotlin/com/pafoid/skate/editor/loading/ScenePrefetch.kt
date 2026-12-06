package com.pafoid.skate.editor.loading

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.loading.SceneAssetCollector
import com.pafoid.skate.engine.ecs.Scene
import java.io.File

/**
 * EDT-117: the textures, models and clips of scenes about to open are decoded on a loading step's worker
 * ([AssetsManager.prefetch], AST-47), then uploaded on the main thread a frame-sized batch at a time, so opening the
 * scenes only finds them in the caches. Whatever is left when the operation ends (it failed, the open was refused,
 * a scene was dropped) is freed by [discard]. One loading operation runs at a time, so one instance is enough.
 */
class ScenePrefetch(
    private val assets: () -> AssetsManager,
    /** Upload time per frame before yielding to the loading screen. */
    private val frameBudgetNanos: Long = DEFAULT_FRAME_BUDGET_NANOS,
    private val clock: () -> Long = System::nanoTime,
) {
    private var total = 0

    /** Worker: decodes what [scenes] load when they open, resolving their references with [paths]. */
    fun decode(scenes: List<Scene>, paths: AssetPaths) {
        val refs = SceneAssetCollector.collect(scenes) { path ->
            paths.readText(path)?.ifEmpty { null } ?: File(paths.absolute(path)).takeIf { it.isFile }?.readText()
        }
        assets().prefetch(refs, paths)
        total = assets().prefetchedCount
    }

    /** Main thread, once per frame: uploads for at most the frame budget (at least one asset). Returns the fraction done. */
    fun uploadTick(): Float {
        val manager = assets()
        val start = clock()
        var left = manager.prefetchedCount
        while (left > 0) {
            left = manager.uploadPrefetched(1)
            if (clock() - start >= frameBudgetNanos) break
        }
        return if (left == 0 || total == 0) 1f else 1f - left.toFloat() / total
    }

    /** Frees every decoded asset not uploaded; call when the operation ends, however it ends. */
    fun discard() {
        assets().discardPrefetched()
        total = 0
    }

    companion object {
        const val DEFAULT_FRAME_BUDGET_NANOS = 8_000_000L
    }
}

/** Adds the EDT-117 upload step: [prefetch]'s decoded assets reach the GPU over as many frames as they need. */
fun LoadingOperation.Builder.uploadPrefetched(prefetch: ScenePrefetch, weight: Float = 1f) =
    mainRepeating("loading.step.upload_assets", weight) { prefetch.uploadTick() }
