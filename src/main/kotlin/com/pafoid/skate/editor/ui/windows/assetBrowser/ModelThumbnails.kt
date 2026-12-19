package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.loading.AssetState
import com.pafoid.skate.engine.assets.loading.AssetTicket
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.renderer.ThumbnailRenderer
import org.lwjgl.system.MemoryUtil
import java.io.File

/**
 * Thumbnails of model files. A model is rendered once, at most one per frame; the picture is saved in the project's
 * cache folder ([ModelThumbnailDiskCache]) and later sessions load that PNG on a worker instead of rendering again.
 * Main thread only, except for the decode and the save.
 */
class ModelThumbnails(private val engine: Engine) {
    private val renderer: ThumbnailRenderer by lazy { engine.renderer.renderResources.renderers.thumbnail }
    private val tickets = HashMap<File, AssetTicket<`3dModel`>>()
    private val rendered = HashMap<File, TextureThumbnail>()
    private val failed = HashSet<File>()
    private var budget = RENDERS_PER_FRAME
    private var cacheRoot: File? = null
    private var cache: ModelThumbnailDiskCache? = null

    private val loaded = AsyncAssetCache<File, ThumbnailPixels, TextureThumbnail>(
        io = { job -> engine.jobSystem.runIO { job() } },
        decode = { ThumbnailScaler.decode(it) },
        upload = { _, pixels -> ThumbnailScaler.upload(pixels) },
        dispose = { it.texture.close() },
        discard = { it.free() },
        uploadsPerFrame = LOADS_PER_FRAME,
    )

    fun beginFrame() {
        budget = RENDERS_PER_FRAME
        loaded.pump()
    }

    /** The thumbnail of [model], or null while it loads or renders, or when it cannot be drawn. */
    fun get(model: File): TextureThumbnail? {
        val disk = diskCache()
        val key = disk?.fileFor(model) ?: model
        val ready = rendered[key]
        return when {
            ready != null -> ready
            disk?.cached(model) != null && loaded.state(key) !is AsyncAssetCache.State.Failed -> loaded.get(key)
            key in failed || budget <= 0 -> null
            else -> renderOnce(model, key, disk)
        }
    }

    private fun renderOnce(model: File, key: File, disk: ModelThumbnailDiskCache?): TextureThumbnail? {
        val ticket = tickets.getOrPut(model) { engine.assetsManager.requestModel(model.path) }
        val data = if (ticket.state === AssetState.Loading) null else ticket.get()
        if (data == null && ticket.state !== AssetState.Loading) failed += key
        return data?.let {
            budget--
            render(it, model, key, disk)
        }
    }

    fun hasFailed(model: File): Boolean {
        val key = diskCache()?.fileFor(model) ?: model
        return key in failed
    }

    private fun render(data: `3dModel`, model: File, key: File, disk: ModelThumbnailDiskCache?): TextureThumbnail? {
        val size = ThumbnailRenderer.SIZE
        val pixels = runCatching { ModelThumbnailDiskCache.flipRows(renderer.renderPixels(data), size, size) }
            .getOrElse { failed += key; return null }
        if (disk != null) {
            val copy = MemoryUtil.memAlloc(pixels.capacity()).put(pixels.duplicate()).flip()
            engine.jobSystem.runIO {
                disk.store(model, copy, size, size)
                MemoryUtil.memFree(copy)
            }
        }
        return ThumbnailScaler.upload(ThumbnailPixels(size, size, size, size, pixels)).also { rendered[key] = it }
    }

    private fun diskCache(): ModelThumbnailDiskCache? {
        val root = engine.assetsManager.paths.projectRoot
        if (root != cacheRoot) {
            cacheRoot = root
            cache = root?.let { ModelThumbnailDiskCache(ModelThumbnailDiskCache.dirFor(it)) }
        }
        return cache
    }

    fun clear() {
        loaded.clear()
        rendered.values.forEach { it.texture.close() }
        rendered.clear()
        tickets.clear()
        failed.clear()
        cacheRoot = null
        cache = null
    }

    private companion object {
        const val RENDERS_PER_FRAME = 1
        const val LOADS_PER_FRAME = 4
    }
}
