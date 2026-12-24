package com.pafoid.skate.engine.render.instancing

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import org.joml.Matrix4f
import java.nio.FloatBuffer

/**
 * One mesh part × material × instance buffer, drawn with one instanced call. The staging array is reused and uploaded
 * only when a record differs from what the GPU holds; the GPU buffer grows by doubling, so steady frames allocate
 * nothing.
 */
class InstanceBatch(
    val part: MeshPart,
    /** May change between draws (a group drawn with the current value of an edited material). */
    var material: Material = part.material,
    private val device: () -> RhiDevice = RhiContext::require,
) : AutoCloseable {
    var count = 0
        private set

    /** [InstancePacking.FLOATS] per instance; valid up to [count]. */
    var data = FloatArray(INITIAL_CAPACITY * InstancePacking.FLOATS)
        private set

    var buffer: RhiBuffer? = null
        private set

    private var gpuCapacity = 0
    private var staging: FloatBuffer? = null
    private var dirty = false

    /** Records 0 until this match [data] on the GPU while not [dirty]. */
    private var uploaded = 0
    private val record = FloatArray(InstancePacking.FLOATS)

    var onRelease: ((RhiBuffer) -> Unit)? = null

    fun clear() {
        count = 0
    }

    fun add(world: Matrix4f, tint: Float = 0f, random: Float = 0f, windPhase: Float = 0f, lodFade: Float = 1f) {
        InstancePacking.put(world, record, 0, tint, random, windPhase, lodFade)
        addRecord(record, 0)
    }

    fun addRecord(src: FloatArray, offset: Int, lodFade: Float = src[offset + InstancePacking.FLOATS - 1]) {
        val needed = (count + 1) * InstancePacking.FLOATS
        if (needed > data.size) data = data.copyOf(maxOf(needed, data.size * 2))
        val o = count * InstancePacking.FLOATS
        val last = InstancePacking.FLOATS - 1
        if (!dirty && (count >= uploaded || !sameRecord(src, offset, o, lodFade))) dirty = true
        System.arraycopy(src, offset, data, o, last)
        data[o + last] = lodFade
        count++
    }

    private fun sameRecord(src: FloatArray, offset: Int, o: Int, lodFade: Float): Boolean {
        val last = InstancePacking.FLOATS - 1
        for (i in 0 until last) if (data[o + i] != src[offset + i]) return false
        return data[o + last] == lodFade
    }

    /** Returns null when empty. */
    fun upload(): RhiBuffer? {
        if (count == 0) return buffer
        val gpu = buffer ?: device().createBuffer(BufferUsage.INSTANCE, BufferUpdate.DYNAMIC, FloatArray(0)).also { buffer = it }
        if (!dirty) return gpu
        if (count > gpuCapacity) {
            gpuCapacity = maxOf(count, gpuCapacity * 2, INITIAL_CAPACITY)
            gpu.resize(gpuCapacity.toLong() * InstancePacking.FLOATS * Float.SIZE_BYTES)
            staging?.let { NativeMemory.free(it) }
            staging = NativeMemory.allocFloats(gpuCapacity * InstancePacking.FLOATS)
        }
        val s = checkNotNull(staging) { "No staging buffer for $count instances" }
        s.clear()
        s.put(data, 0, count * InstancePacking.FLOATS)
        s.flip()
        gpu.update(0L, s)
        dirty = false
        uploaded = count
        return gpu
    }

    override fun close() {
        buffer?.let { b -> onRelease?.invoke(b); b.close() }
        buffer = null
        staging?.let { NativeMemory.free(it) }
        staging = null
        gpuCapacity = 0
        count = 0
        uploaded = 0
        dirty = false
    }
}

private const val INITIAL_CAPACITY = 64
