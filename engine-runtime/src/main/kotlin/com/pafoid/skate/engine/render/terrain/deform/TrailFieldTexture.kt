package com.pafoid.skate.engine.render.terrain.deform

import com.pafoid.skate.engine.platform.memory.NativeMemory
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
import java.nio.ByteBuffer

/**
 * R8, linear and repeating (toroidal addressing), created on the first frame with trails. Until then [texture] is a 1 ×
 * 1 zero texture so the terrain program's sampler is always valid.
 */
class TrailFieldTexture(private val device: () -> RhiDevice, private val size: Int = DeformationField.DEFAULT_SIZE) : AutoCloseable {
    private var clipmap: DeformationField? = null
    private var full: RhiTexture? = null
    private var empty: RhiTexture? = null
    private var staging: ByteBuffer? = null
    private val sources = ArrayList<TrailSource>()
    private var used = 0

    val texture: RhiTexture get() = full ?: empty ?: createEmpty()

    private fun createEmpty(): RhiTexture {
        val t = create(1)
        val zero = NativeMemory.calloc(4)
        try { t.upload(0, 0, zero) } finally { NativeMemory.free(zero) }
        empty = t
        return t
    }

    /** The shader samples it once it exists. */
    val active: Boolean get() = clipmap?.valid == true

    /** World metres. */
    val minX: Float get() = clipmap?.minX ?: 0f
    val minZ: Float get() = clipmap?.minZ ?: 0f
    val sideMetres: Float get() = clipmap?.takeIf { it.valid }?.sideMetres ?: 0f

    fun begin() { used = 0 }

    /** World position of [store]'s local origin. */
    fun add(store: TrailStore, originX: Float, originZ: Float) {
        if (used == sources.size) sources += TrailSource(store, originX, originZ)
        else sources[used].let { it.store = store; it.originX = originX; it.originZ = originZ }
        used++
    }

    /** Around the camera. */
    fun update(cameraX: Float, cameraZ: Float) {
        val list = if (used == sources.size) sources else sources.subList(0, used)
        val field = clipmap ?: run {
            if (list.none { it.store.tileCount > 0 }) return
            full = create(size).also { it.upload(0, 0, null) }
            DeformationField(size, ::write).also { clipmap = it }
        }
        field.update(cameraX, cameraZ, list)
        EngineStats.trailTexelsUploaded.set(field.texelsWritten)
    }

    private fun write(x: Int, y: Int, width: Int, height: Int, data: ByteArray, offset: Int, stride: Int) {
        val target = checkNotNull(full) { "The trail field wrote texels before its texture was created" }
        val n = width * height
        var buf = staging
        if (buf == null || buf.capacity() < n) {
            buf?.let(NativeMemory::free)
            buf = NativeMemory.alloc(maxOf(n, 64 * 1024)); staging = buf
        }
        buf.clear()
        for (r in 0 until height) buf.put(data, offset + r * stride, width)
        buf.flip()
        target.uploadRegion(x, y, width, height, buf)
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
        /** R8 over 0..this. */
        const val MAX_DEPTH = TrailStore.MAX_DEPTH
    }
}
