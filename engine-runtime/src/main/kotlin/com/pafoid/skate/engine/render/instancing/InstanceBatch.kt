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
 * only when it changed; the GPU buffer grows by doubling, so steady frames allocate nothing.
 */
class InstanceBatch(
    val part: MeshPart,
    val material: Material = part.material,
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

    var onRelease: ((RhiBuffer) -> Unit)? = null

    fun clear() {
        if (count != 0) dirty = true
        count = 0
    }

    fun add(world: Matrix4f, tint: Float = 0f, random: Float = 0f, windPhase: Float = 0f, lodFade: Float = 1f) {
        val needed = (count + 1) * InstancePacking.FLOATS
        if (needed > data.size) data = data.copyOf(maxOf(needed, data.size * 2))
        InstancePacking.put(world, data, count * InstancePacking.FLOATS, tint, random, windPhase, lodFade)
        count++
        dirty = true
    }

    fun addRecord(src: FloatArray, offset: Int, lodFade: Float = src[offset + InstancePacking.FLOATS - 1]) {
        val needed = (count + 1) * InstancePacking.FLOATS
        if (needed > data.size) data = data.copyOf(maxOf(needed, data.size * 2))
        val o = count * InstancePacking.FLOATS
        System.arraycopy(src, offset, data, o, InstancePacking.FLOATS)
        data[o + InstancePacking.FLOATS - 1] = lodFade
        count++
        dirty = true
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
        val s = staging!!
        s.clear()
        s.put(data, 0, count * InstancePacking.FLOATS)
        s.flip()
        gpu.update(0L, s)
        dirty = false
        return gpu
    }

    override fun close() {
        buffer?.let { b -> onRelease?.invoke(b); b.close() }
        buffer = null
        staging?.let { NativeMemory.free(it) }
        staging = null
        gpuCapacity = 0
        count = 0
    }
}

private const val INITIAL_CAPACITY = 64
