package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.IntRect

/**
 * Offscreen render targets are stored like GL: memory row 0 is the bottom row (NDC y = -1), with a positive viewport
 * height, so texture coordinates, `gl_FragCoord` and bottom-left rects mean what they mean in GL with no shader change.
 * Seen from Vulkan the image is mirrored, so front faces are clockwise there. The back buffer is stored top row first,
 * as the display scans it out, with a flipped viewport: there is exactly one flip, at presentation.
 */
internal object VkOrientation {
    fun viewport(x: Int, y: Int, width: Int, height: Int, targetHeight: Int, topFirst: Boolean): FloatArray =
        if (topFirst) floatArrayOf(x.toFloat(), (targetHeight - y).toFloat(), width.toFloat(), -height.toFloat())
        else floatArrayOf(x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat())

    fun rectOffset(x: Int, y: Int, height: Int, imageHeight: Int, topFirst: Boolean): IntArray =
        if (topFirst) intArrayOf(x, imageHeight - (y + height)) else intArrayOf(x, y)

    fun frontFaceCounterClockwise(topFirst: Boolean): Boolean = topFirst

    /** Swapping y0/y1 on one side mirrors rows when exactly one image is top-first. */
    fun blitOffsets(
        sx: Int, sy: Int, sw: Int, sh: Int, srcHeight: Int, srcTopFirst: Boolean,
        dx: Int, dy: Int, dw: Int, dh: Int, dstHeight: Int, dstTopFirst: Boolean,
    ): IntArray {
        // Each rect as rows in its own image, listed from the GL top row (y + h) down to the GL bottom row (y)
        val srcTop = if (srcTopFirst) srcHeight - (sy + sh) else sy + sh
        val srcBottom = if (srcTopFirst) srcHeight - sy else sy
        val dstTop = if (dstTopFirst) dstHeight - (dy + dh) else dy + dh
        val dstBottom = if (dstTopFirst) dstHeight - dy else dy
        return intArrayOf(sx, srcTop, sx + sw, srcBottom, dx, dstTop, dx + dw, dstBottom)
    }

    /**
     * vkCmdBlitImage requires both rects inside their images, GL clips: the part outside the destination is dropped with
     * the matching part of the source, so the pixels that land keep GL's mapping.
     */
    fun clipBlit(
        sx: Int, sy: Int, sw: Int, sh: Int,
        dx: Int, dy: Int, dw: Int, dh: Int,
        dstWidth: Int, dstHeight: Int,
        out: IntArray = IntArray(8),
    ): Boolean {
        if (sw <= 0 || sh <= 0 || dw <= 0 || dh <= 0) return false
        val x0 = maxOf(dx, 0)
        val y0 = maxOf(dy, 0)
        val x1 = minOf(dx + dw, dstWidth)
        val y1 = minOf(dy + dh, dstHeight)
        if (x1 <= x0 || y1 <= y0) return false
        val kx = sw.toDouble() / dw
        val ky = sh.toDouble() / dh
        val sx0 = sx + Math.round((x0 - dx) * kx).toInt()
        val sx1 = sx + Math.round((x1 - dx) * kx).toInt()
        val sy0 = sy + Math.round((y0 - dy) * ky).toInt()
        val sy1 = sy + Math.round((y1 - dy) * ky).toInt()
        if (sx1 <= sx0 || sy1 <= sy0) return false
        out[0] = sx0; out[1] = sy0; out[2] = sx1 - sx0; out[3] = sy1 - sy0
        out[4] = x0; out[5] = y0; out[6] = x1 - x0; out[7] = y1 - y0
        return true
    }

    /** Depth is never scaled: GL's depth blit only allows NEAREST, and the RHI asks for equal sizes. */
    fun depthCopyRegion(
        srcRect: IntRect?, srcWidth: Int, srcHeight: Int,
        dstRect: IntRect?, dstWidth: Int, dstHeight: Int,
        out: IntArray = IntArray(6),
    ): IntArray {
        val sx = srcRect?.x ?: 0; val sy = srcRect?.y ?: 0
        val sw = srcRect?.width ?: srcWidth; val sh = srcRect?.height ?: srcHeight
        val dx = dstRect?.x ?: 0; val dy = dstRect?.y ?: 0
        val dw = dstRect?.width ?: dstWidth; val dh = dstRect?.height ?: dstHeight
        require(sw == dw && sh == dh) { "Depth blits need equal sizes: ${sw}x$sh -> ${dw}x$dh" }
        require(sx >= 0 && sy >= 0 && sx + sw <= srcWidth && sy + sh <= srcHeight) { "Depth blit source rect out of bounds" }
        require(dx >= 0 && dy >= 0 && dx + dw <= dstWidth && dy + dh <= dstHeight) { "Depth blit destination rect out of bounds" }
        out[0] = sx; out[1] = sy; out[2] = dx; out[3] = dy; out[4] = sw; out[5] = sh
        return out
    }

    fun readRow(row: Int, rows: Int, topFirst: Boolean): Int = if (topFirst) rows - 1 - row else row
}
