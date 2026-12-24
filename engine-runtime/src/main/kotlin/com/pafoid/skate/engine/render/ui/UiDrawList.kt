package com.pafoid.skate.engine.render.ui

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.utils.RenderConsts2D.VERTEX_SIZE
import org.joml.Vector4f

/** Origin top-left, y down. */
data class UiRect(val x: Int, val y: Int, val w: Int, val h: Int) {
    val isEmpty: Boolean get() = w <= 0 || h <= 0
}

private fun UiRect.hides(left: Float, top: Float, right: Float, bottom: Float): Boolean =
    isEmpty || left >= x + w || right <= x || top >= y + h || bottom <= y

/** Texels. */
data class NineSliceInsets(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Pooled by [UiDrawList]: valid until its next [UiDrawList.clear]. */
class UiBatch internal constructor() {
    var texture: Texture? = null
        private set
    var scissor: UiRect? = null
        private set
    var firstQuad = 0
        private set
    var quadCount = 0

    internal fun reset(texture: Texture?, scissor: UiRect?, firstQuad: Int): UiBatch {
        this.texture = texture
        this.scissor = scissor
        this.firstQuad = firstQuad
        quadCount = 0
        return this
    }
}

/**
 * Vertices use the 2D batch layout; entityId is an [sdfMode] for SDF glyphs. Recording a frame like the previous one
 * allocates nothing.
 */
class UiDrawList {
    private var vertices = FloatArray(256 * 4 * VERTEX_SIZE)
    private val scissors = ArrayList<UiRect>()
    private val batchList = ArrayList<UiBatch>()
    private val batchPool = ArrayList<UiBatch>()

    /** By push order: the next frame reuses a rect when its push matches. */
    private val scissorCache = ArrayList<UiRect>()
    private var pushes = 0
    private val xs = FloatArray(4)
    private val ys = FloatArray(4)
    private val us = FloatArray(4)
    private val vs = FloatArray(4)

    var quadCount = 0
        private set

    val batches: List<UiBatch> get() = batchList
    val vertexData: FloatArray get() = vertices
    val currentScissor: UiRect? get() = scissors.lastOrNull()
    val scissorDepth: Int get() = scissors.size

    /** Intersected with the current one. */
    fun pushScissor(x: Int, y: Int, w: Int, h: Int) {
        var x0 = x
        var y0 = y
        var x1 = x + w
        var y1 = y + h
        scissors.lastOrNull()?.let { p ->
            x0 = maxOf(x0, p.x); y0 = maxOf(y0, p.y); x1 = minOf(x1, p.x + p.w); y1 = minOf(y1, p.y + p.h)
        }
        val rw = maxOf(0, x1 - x0)
        val rh = maxOf(0, y1 - y0)
        val index = pushes++
        val cached = scissorCache.getOrNull(index)
        val rect = if (cached != null && cached.x == x0 && cached.y == y0 && cached.w == rw && cached.h == rh) cached
            else UiRect(x0, y0, rw, rh)
        if (index < scissorCache.size) scissorCache[index] = rect else scissorCache.add(rect)
        scissors.add(rect)
    }

    fun popScissor() {
        check(scissors.isNotEmpty()) { "popScissor without matching pushScissor" }
        scissors.removeAt(scissors.size - 1)
    }

    /** [mode] is 0 for a plain or textured quad and an [sdfMode] for a distance-field glyph. */
    @Suppress("LongParameterList")
    fun drawQuad(
        x: Float, y: Float, w: Float, h: Float,
        r: Float = 1f, g: Float = 1f, b: Float = 1f, a: Float = 1f,
        texture: Texture? = null,
        u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f,
        mode: Float = 0f,
    ) {
        if (w <= 0f || h <= 0f || currentScissor?.hides(x, y, x + w, y + h) == true) return
        var o = addQuad(texture)
        val texId = if (texture != null) 0f else -1f
        // Corner order matches RenderBatch2D: (0,0) (1,0) (1,1) (0,1)
        o = vertex(o, x, y, r, g, b, a, u0, v0, texId, mode)
        o = vertex(o, x + w, y, r, g, b, a, u1, v0, texId, mode)
        o = vertex(o, x + w, y + h, r, g, b, a, u1, v1, texId, mode)
        vertex(o, x, y + h, r, g, b, a, u0, v1, texId, mode)
    }

    /**
     * Any four [corners] (x, y pairs), which take the texture's top-left, top-right, bottom-right and bottom-left.
     * Filled as two triangles that share the edge between the first and the third corner.
     */
    fun drawCorners(corners: FloatArray, color: Vector4f, opacity: Float = 1f, texture: Texture? = null) {
        val left = minOf(minOf(corners[0], corners[2]), minOf(corners[4], corners[6]))
        val top = minOf(minOf(corners[1], corners[3]), minOf(corners[5], corners[7]))
        val right = maxOf(maxOf(corners[0], corners[2]), maxOf(corners[4], corners[6]))
        val bottom = maxOf(maxOf(corners[1], corners[3]), maxOf(corners[5], corners[7]))
        if (currentScissor?.hides(left, top, right, bottom) == true) return
        var o = addQuad(texture)
        val texId = if (texture != null) 0f else -1f
        for (i in 0..3) {
            val u = if (i == 1 || i == 2) 1f else 0f
            val v = if (i >= 2) 1f else 0f
            val a = color.w * opacity
            o = vertex(o, corners[2 * i], corners[2 * i + 1], color.x, color.y, color.z, a, u, v, texId, 0f)
        }
    }

    /** Makes room for one more quad in the batch of [texture] and returns the offset of its first vertex. */
    private fun addQuad(texture: Texture?): Int {
        val clip = currentScissor
        val batch = batchList.lastOrNull()?.takeIf { it.texture === texture && it.scissor == clip }
            ?: batchPool.getOrElse(batchList.size) { UiBatch().also(batchPool::add) }
                .reset(texture, clip, quadCount).also(batchList::add)
        val needed = (quadCount + 1) * 4 * VERTEX_SIZE
        if (needed > vertices.size) vertices = vertices.copyOf(maxOf(needed, vertices.size * 2))
        batch.quadCount++
        return quadCount++ * 4 * VERTEX_SIZE
    }

    fun drawGlyph(
        texture: Texture, x: Float, y: Float, w: Float, h: Float,
        u0: Float, v0: Float, u1: Float, v1: Float,
        r: Float = 1f, g: Float = 1f, b: Float = 1f, a: Float = 1f,
    ) = drawQuad(x, y, w, h, r, g, b, a, texture, u0, v0, u1, v1)

    /** The atlas alpha is a signed distance field; the glyph is filled where it is above [edge] ([sdfMode]). */
    @Suppress("LongParameterList")
    fun drawSdfGlyph(
        texture: Texture, x: Float, y: Float, w: Float, h: Float,
        u0: Float, v0: Float, u1: Float, v1: Float,
        r: Float = 1f, g: Float = 1f, b: Float = 1f, a: Float = 1f,
        edge: Float = SDF_EDGE,
    ) = drawQuad(x, y, w, h, r, g, b, a, texture, u0, v0, u1, v1, sdfMode(edge))

    /**
     * Corners keep their texel size times [scale] (shrunk uniformly if the panel is smaller than the borders); edges
     * and centre stretch.
     */
    fun drawNineSlice(
        x: Float, y: Float, w: Float, h: Float,
        texture: Texture, insets: NineSliceInsets, scale: Float = 1f,
        r: Float = 1f, g: Float = 1f, b: Float = 1f, a: Float = 1f,
    ) {
        val tw = texture.width.toFloat()
        val th = texture.height.toFloat()
        if (w <= 0f || h <= 0f || tw <= 0f || th <= 0f) return
        nineSliceAxis(w, insets.left * scale, insets.right * scale, xs)
        nineSliceAxis(h, insets.top * scale, insets.bottom * scale, ys)
        us[0] = 0f; us[1] = insets.left / tw; us[2] = 1f - insets.right / tw; us[3] = 1f
        vs[0] = 0f; vs[1] = insets.top / th; vs[2] = 1f - insets.bottom / th; vs[3] = 1f
        for (row in 0..2) for (col in 0..2) {
            drawQuad(
                x + xs[col], y + ys[row], xs[col + 1] - xs[col], ys[row + 1] - ys[row],
                r, g, b, a, texture, us[col], vs[row], us[col + 1], vs[row + 1],
            )
        }
    }

    fun clear() {
        quadCount = 0
        batchList.clear()
        scissors.clear()
        pushes = 0
    }

    private fun vertex(o: Int, x: Float, y: Float, r: Float, g: Float, b: Float, a: Float, u: Float, v: Float, texId: Float, mode: Float): Int {
        vertices[o] = x; vertices[o + 1] = y
        vertices[o + 2] = r; vertices[o + 3] = g; vertices[o + 4] = b; vertices[o + 5] = a
        vertices[o + 6] = u; vertices[o + 7] = v
        vertices[o + 8] = texId
        vertices[o + 9] = mode
        return o + VERTEX_SIZE
    }

    companion object {
        /**
         * Makes the shader treat the texture alpha as a distance field. Negative on purpose: encoded entity ids are
         * always >= 1, so world sprites never match it.
         */
        const val SDF_MODE = -2f

        /** Atlas value on a letter's own outline. */
        const val SDF_EDGE = 0.5f

        /**
         * The marker of a glyph filled where the atlas is above [edge]: [SDF_MODE] for [SDF_EDGE], and for a letter
         * grown outwards a lower edge, above 0.
         */
        fun sdfMode(edge: Float): Float = SDF_MODE + SDF_EDGE - edge

        /** Borders shrink proportionally when they do not fit. */
        fun nineSliceAxis(total: Float, start: Float, end: Float): FloatArray = nineSliceAxis(total, start, end, FloatArray(4))

        fun nineSliceAxis(total: Float, start: Float, end: Float, out: FloatArray): FloatArray {
            val border = start + end
            val k = if (border > total && border > 0f) total / border else 1f
            out[0] = 0f; out[1] = start * k; out[2] = total - end * k; out[3] = total
            return out
        }
    }
}
