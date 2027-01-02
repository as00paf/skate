package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentLinkedQueue

private typealias LookChange = (RenderComponent) -> Unit

/** What a [RenderComponent] was last asked to show. */
internal class LookRequests {
    class Slot {
        var asked: String? = null
        var loading = false
        var change: LookChange? = null
    }

    /** In the list of [LookLoader.showLoaded]. */
    var queued = false

    val model = Slot()
    val material = Slot()
    val loading: Boolean get() = model.loading || material.loading
    val pending: Boolean get() = loading || model.change != null || material.change != null
}

/**
 * Swaps the model and the material of a running entity without stalling a frame: files are read and decoded on a
 * worker, and [update] uploads them within a time budget. A component keeps its look until everything asked of it is
 * ready, so its model and material change together; what cannot be used is reported to [onError] and changes nothing.
 * A model that is loaded already needs no worker: [showLoaded] shows it in the frame that asked.
 * Every call is made on the main thread.
 */
class LookLoader(
    private val assets: AssetsManager,
    private val jobs: JobSystem,
    private val onError: (String) -> Unit,
) {
    private val files = LookFiles(assets)
    private val waiting = HashMap<String, MutableList<(Result<LookChange>) -> Unit>>()
    private val steps = ConcurrentLinkedQueue<() -> Unit>()
    private val loaded = ArrayList<RenderComponent>()

    /** [path] is an asset path, a GUID or an `engine:` reference. */
    fun setModel(render: RenderComponent, path: String) {
        val requests = requestsOf(render)
        if (requests.model.asked == path) return
        val change = files.loadedModel(render, path)
            ?: return ask(render, requests.model, "model", path, files::readModel)
        requests.model.asked = path
        requests.model.loading = false
        requests.model.change = change
        if (!requests.queued) loaded += render
        requests.queued = true
    }

    /** [path] is as for [setModel]; null shows the model's own materials. */
    fun setMaterial(render: RenderComponent, path: String?) {
        val requests = requestsOf(render)
        if (path != null) return ask(render, requests.material, "material", path, files::readMaterial)
        requests.material.asked = null
        requests.material.loading = false
        requests.material.change = {
            it.material = null
            it.materialPath = null
        }
        if (!requests.queued) applyWhenReady(render, requests)
    }

    /** True until what was asked for is shown or has failed. */
    fun isLoading(render: RenderComponent): Boolean = render.lookRequests?.pending ?: false

    /**
     * Shows the models asked for that were loaded already. Once a frame, when everything that may ask has run and
     * before the scene is drawn: a material asked for after the model still changes with it.
     */
    fun showLoaded() {
        if (loaded.isEmpty()) return
        loaded.forEach { render ->
            val requests = requestsOf(render)
            requests.queued = false
            applyWhenReady(render, requests)
        }
        loaded.clear()
    }

    /** The asset path of a loaded file's [path]. */
    fun assetPath(path: String): String = assets.paths.relativize(path)

    /** Uploads what the workers have read: at least one item, then more until [budgetNanos] have passed. */
    fun update(budgetNanos: Long = FRAME_BUDGET_NANOS) {
        showLoaded()
        val start = System.nanoTime()
        do {
            val step = steps.poll() ?: return
            step()
        } while (System.nanoTime() - start < budgetNanos)
    }

    private fun ask(
        render: RenderComponent,
        slot: LookRequests.Slot,
        kind: String,
        path: String,
        read: (String) -> Reading,
    ) {
        if (slot.asked == path) return
        slot.asked = path
        slot.loading = true
        slot.change = null
        load("$kind:$path", { read(path) }) { result ->
            if (slot.asked == path && slot.loading) {
                slot.loading = false
                result.onSuccess { slot.change = it }.onFailure { report(render, kind, path, it) }
                applyWhenReady(render, requestsOf(render))
            }
        }
    }

    private fun report(render: RenderComponent, kind: String, path: String, error: Throwable) {
        val entity = render.gameObject?.name ?: "An entity"
        val reason = if (error is FileNotFoundException) "there is no such file" else error.message ?: error.toString()
        onError("$entity keeps its $kind: '$path' cannot be used, $reason")
    }

    private fun applyWhenReady(render: RenderComponent, requests: LookRequests) {
        if (requests.loading) return
        listOf(requests.model, requests.material).forEach { slot ->
            slot.change?.invoke(render)
            slot.change = null
        }
    }

    /** One read serves everyone who asks for [key] while it runs. */
    private fun load(key: String, read: () -> Reading, done: (Result<LookChange>) -> Unit) {
        waiting[key]?.let {
            it += done
            return
        }
        waiting[key] = mutableListOf(done)
        jobs.runAsync {
            val reading = runCatching(read).onFailure { if (it is CancellationException) throw it }
            reading.onSuccess { steps.addAll(it.uploads) }
            steps += {
                val change = reading.mapCatching { it.finish() }
                waiting.remove(key)?.forEach { it(change) }
            }
        }
    }

    private companion object {
        const val FRAME_BUDGET_NANOS = 2_000_000L
    }
}

private fun requestsOf(render: RenderComponent): LookRequests =
    render.lookRequests ?: LookRequests().also { render.lookRequests = it }

/** What a worker read: [uploads] run on the main thread, one step each, then [finish]. */
private class Reading(val uploads: List<() -> Unit> = emptyList(), val finish: () -> LookChange)

/** Reads files on a worker into what changes a component. */
private class LookFiles(private val assets: AssetsManager) {
    /**
     * Shows the model at [path] if it is in memory; null when it has to be read. Also null when it gives an animated
     * entity another skeleton: this frame's animation has run, so it would be drawn in its bind pose.
     */
    fun loadedModel(render: RenderComponent, path: String): LookChange? =
        assets.loadedModel(path)?.takeIf { newSkeleton(render, it) == null }?.let(::showing)

    fun readModel(path: String): Reading {
        val file = localFile(path)
        assets.prefetch(SceneAssetRefs(models = setOf(file)))
        return Reading { showing(assets.tryLoadModel(file).getOrThrow()) }
    }

    fun readMaterial(path: String): Reading {
        val file = localFile(path)
        val text = File(file).readText()
        val textures = LinkedHashMap<String, String>()
        MaterialAsset.fromJson(text).toMaterial { reference ->
            textures[reference] = assets.paths.localPath(reference)
            null
        }
        assets.prefetch(SceneAssetRefs(textures = textures.values.toSet()))
        val change: LookChange = { render ->
            render.materialPath = file
            render.resolveMaterialAsset({ text }) { assets.getTexture(textures[it] ?: it) }
        }
        val uploads = textures.values.map { texture -> fun() { assets.getTexture(texture) } }
        return Reading(uploads) { change }
    }

    private fun localFile(path: String): String {
        val file = File(assets.paths.localPath(path)).absoluteFile
        if (path.isBlank() || !assets.paths.isThere(file.path)) throw FileNotFoundException(path)
        return file.path
    }

    /** An animated entity gets the pose of the new model's skeleton: the old one has other bones. */
    private fun showing(model: `3dModel`): LookChange = { render ->
        render.model = model
        newSkeleton(render, model)?.let { render.gameObject?.addComponent(SkeletonComponent(SkeletonPose(it))) }
    }

    private fun newSkeleton(render: RenderComponent, model: `3dModel`): Skeleton? {
        val posed = render.gameObject?.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return null
        return model.skeleton?.takeIf { it !== posed && it.boneCount > 0 }
    }
}
