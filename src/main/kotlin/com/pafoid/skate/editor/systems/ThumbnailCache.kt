package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.render.renderer.ThumbnailRenderer
import com.pafoid.skate.engine.render.rhi.RhiTexture

class ThumbnailCache(
    private val thumbnailRenderer: ThumbnailRenderer
) {
    private val thumbnails = mutableMapOf<String, RhiTexture>()

    fun getThumbnail(id: String, model: `3dModel`): Int =
        thumbnails.getOrPut(id) { thumbnailRenderer.renderThumbnail(model) }.nativeHandle.toInt()

    fun destroy() {
        thumbnails.values.forEach { it.close() }
        thumbnails.clear()

        thumbnailRenderer.destroy()
    }
}
