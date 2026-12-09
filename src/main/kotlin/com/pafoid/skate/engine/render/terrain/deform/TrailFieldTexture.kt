package com.pafoid.skate.engine.render.terrain.deform

import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.terrain.surface.TrailStore
import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.nio.ByteBuffer

/**
 * GPU side of the [DeformationField] (REN-44 §4.1): an R8 texture, linear and repeating (the toroidal addressing),
 * created on the first frame that has trails, so scenes without any cost nothing. Until then, and for terrains drawn
 * without trails, [texture] is a 1 × 1 zero texture so the terrain program's sampler is always valid.
 */
class TrailFieldTexture(private val device: () -> RhiDevice, private val size: Int = DeformationField.DEFAULT_SIZE) : AutoCloseable {
    private var clipmap: DeformationField? = null
    private var full: RhiTexture? = null
    private var empty: RhiTexture? = null
    private var staging: ByteBuffer? = null
    private val sources = ArrayList<TrailSource>()
    private var used = 0

    /** The texture to bind: the field once it exists, else the 1 × 1 zero texture. */
    val texture: RhiTexture get() = full ?: empty ?: createEmpty()

    private fun createEmpty(): RhiTexture {
        val t = create(1)
        val zero = NativeMemory.calloc(4)
        try { t.upload(0, 0, zero) } finally { NativeMemory.free(zero) }
        empty = t
        return t
    }

    /** True once the field exists (the shader samples it). */
    val active: Boolean get() = clipmap?.valid == true

    /** The field's window, for the shader: (min x, min z, side) in world metres. */
    val minX: Float get() = clipmap?.minX ?: 0f
    val minZ: Float get() = clipmap?.minZ ?: 0f
    val sideMetres: Float get() = if (active) clipmap!!.sideMetres else 0f

    /** Starts this frame's list of terrains. */
    fun begin() { used = 0 }

    /** Adds a terrain with [store] whose local origin is at world ([originX], [originZ]). */
    fun add(store: TrailStore, originX: Float, originZ: Float) {
        if (used == sources.size) sources += TrailSource(store, originX, originZ)
        else sources[used].let { it.store = store; it.originX = originX; it.originZ = originZ }
        used++
    }

    /** Brings the field in step with the terrains added since [begin], around the camera at ([cameraX], [cameraZ]). */
    fun update(cameraX: Float, cameraZ: Float) {
        val list = if (used == sources.size) sources else sources.subList(0, used)
        if (clipmap == null) {
            if (list.none { it.store.tileCount > 0 }) return
            full = create(size).also { it.upload(0, 0, null) }
            clipmap = DeformationField(size, ::write)
        }
        clipmap!!.update(cameraX, cameraZ, list)
        EngineStats.trailTexelsUploaded.set(clipmap!!.texelsWritten)
    }

    private fun write(x: Int, y: Int, width: Int, height: Int, data: ByteArray, offset: Int, stride: Int) {
        val n = width * height
        var buf = staging
        if (buf == null || buf.capacity() < n) {
            buf?.let(NativeMemory::free)
            buf = NativeMemory.alloc(maxOf(n, 64 * 1024)); staging = buf
        }
        buf!!.clear()
        for (r in 0 until height) buf.put(data, offset + r * stride, width)
        buf.flip()
        full!!.uploadRegion(x, y, width, height, buf)
    }

    private fun create(side: Int): RhiTexture = device().createTexture(TextureDesc(
        TextureType.TEXTURE_2D, PixelFormat.R8, side, side,
        sampler = SamplerDesc(Filter.LINEAR, Filter.LINEAR, Wrap.REPEAT),
    ))

    override fun close() {
        full?.close(); full = null
        empty?.close(); empty = null
        clipmap = null
        staging?.let(NativeMemory::free); staging = null
        sources.clear(); used = 0
    }

    companion object {
        /** Deepest trail the field encodes (R8 over 0..this). */
        const val MAX_DEPTH = TrailStore.MAX_DEPTH
    }
}
