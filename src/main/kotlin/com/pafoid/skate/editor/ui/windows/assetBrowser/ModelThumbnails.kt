package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.loading.AssetState
import com.pafoid.skate.engine.assets.loading.AssetTicket
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.renderer.ThumbnailRenderer
import org.lwjgl.system.MemoryUtil
import java.io.File

class ModelThumbnails(private val engine: Engine) {
    private val renderer: ThumbnailRenderer by lazy { engine.renderer.renderResources.renderers.thumbnail }
    private val models = ThumbnailModels<AssetTicket<`3dModel`>>(
        request = { engine.assetsManager.requestModel(it.path) },
        release = { engine.assetsManager.release(it) },
    )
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

    fun get(model: File): TextureThumbnail? {
        if (!model.isFile) return null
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
        val ticket = models.get(model, key)
        if (ticket.state === AssetState.Loading) return null
        val data = if (ticket.isReady) ticket.get() else null
        val maybeOutdated = ticket.references > 1
        val thumbnail = if (data == null) null else render(data, key, disk.takeUnless { maybeOutdated })
        if (thumbnail == null) failed += key
        models.release(model)
        return thumbnail
    }

    fun hasFailed(model: File): Boolean {
        val key = diskCache()?.fileFor(model) ?: model
        return key in failed
    }

    private fun render(data: `3dModel`, key: File, disk: ModelThumbnailDiskCache?): TextureThumbnail? {
        budget--
        val size = ThumbnailRenderer.SIZE
        val pixels = runCatching { ModelThumbnailDiskCache.flipRows(renderer.renderPixels(data), size, size) }
            .getOrElse { return null }
        if (disk != null) {
            val copy = MemoryUtil.memAlloc(pixels.capacity()).put(pixels.duplicate()).flip()
            engine.jobSystem.runIO {
                disk.store(key, copy, size, size)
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
        models.clear()
        failed.clear()
        cacheRoot = null
        cache = null
    }

    private companion object {
        const val RENDERS_PER_FRAME = 1
        const val LOADS_PER_FRAME = 4
    }
}
