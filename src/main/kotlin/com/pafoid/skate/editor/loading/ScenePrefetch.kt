package com.pafoid.skate.editor.loading

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.loading.SceneAssetCollector
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ecs.Scene
import java.io.File

class ScenePrefetch(
    private val assets: () -> AssetsManager,
    private val frameBudgetNanos: Long = DEFAULT_FRAME_BUDGET_NANOS,
    private val clock: () -> Long = System::nanoTime,
) {
    private var total = 0

    fun decode(scenes: List<Scene>, paths: AssetPaths) {
        val refs = SceneAssetCollector.collect(scenes) { path ->
            paths.readText(path)?.ifEmpty { null } ?: File(paths.absolute(path)).takeIf { it.isFile }?.readText()
        }
        assets().prefetch(refs, paths)
        total = assets().prefetchedCount
    }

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

    fun discard() {
        assets().discardPrefetched()
        total = 0
    }
}

fun LoadingOperation.Builder.uploadPrefetched(prefetch: ScenePrefetch, weight: Float = 1f) =
    mainRepeating("loading.step.upload_assets", weight) { prefetch.uploadTick() }

private const val DEFAULT_FRAME_BUDGET_NANOS = 8_000_000L
