package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.ui.windows.assetBrowser.ThumbnailScaler
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import org.lwjgl.system.MemoryUtil
import java.awt.image.BufferedImage
import java.nio.ByteBuffer

/** RGBA8 pixels of a tile, made on a worker; [pixels] is `MemoryUtil` memory freed by [MapTileUpload.upload] or [free]. */
class TilePixels(val size: Int, val pixels: ByteBuffer) {
    fun free() = MemoryUtil.memFree(pixels)
}

/**
 * Turns rasterised tiles into ImGui textures (AST rule: decode on a worker, GPU on the main thread). Tiles are drawn
 * [SIZE] pixels wide, so the 512 px rasters are box-filtered down first: 256 KB per tile, 64 MB for a full LRU.
 */
object MapTileUpload {
    const val SIZE = 256

    /** Worker: [image] as RGBA8 at [SIZE]². */
    fun pixels(image: BufferedImage): TilePixels {
        val w = image.width
        val h = image.height
        val argb = image.getRGB(0, 0, w, h, null, 0, w)
        val full = MemoryUtil.memAlloc(w * h * 4)
        try {
            for (i in argb.indices) {
                val c = argb[i]
                full.put(i * 4, (c shr 16).toByte()).put(i * 4 + 1, (c shr 8).toByte()).put(i * 4 + 2, c.toByte()).put(i * 4 + 3, (c ushr 24).toByte())
            }
            if (w == SIZE && h == SIZE) return TilePixels(SIZE, full).also { /* kept */ }
            val out = MemoryUtil.memAlloc(SIZE * SIZE * 4)
            ThumbnailScaler.downscale(full, w, h, out, SIZE, SIZE)
            MemoryUtil.memFree(full)
            return TilePixels(SIZE, out)
        } catch (e: Throwable) {
            MemoryUtil.memFree(full)
            throw e
        }
    }

    /** Main thread: one texture, no mips; frees the pixels. */
    fun upload(tile: TilePixels): RhiTexture = try {
        RhiContext.require().createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, tile.size, tile.size, sampler = SAMPLER))
            .also { it.upload(0, 0, tile.pixels) }
    } finally {
        tile.free()
    }

    private val SAMPLER = SamplerDesc(minFilter = Filter.LINEAR, magFilter = Filter.LINEAR, wrap = Wrap.CLAMP_TO_EDGE)
}
