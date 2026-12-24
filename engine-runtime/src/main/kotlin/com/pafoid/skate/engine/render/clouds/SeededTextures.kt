package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A tiling RGBA8 noise texture: [size] texels per side ([volume]: also deep), its texels made from a seed. */
class NoiseTexture(val size: Int, val volume: Boolean, val generate: (Long) -> ByteArray)

/**
 * A set of noise textures for one seed: generated on [scope] (off the main thread), uploaded on the main thread by the
 * first [request] after they are done. Until then the previous seed's textures stay in use, or there are none; [fade]
 * eases the first ones in over [fadeSeconds].
 */
open class SeededTextures(
    private val noises: List<NoiseTexture>,
    private val scope: CoroutineScope,
    private val device: () -> RhiDevice = RhiContext::require,
    private val nanoTime: () -> Long = System::nanoTime,
    private val fadeSeconds: Float = 1f,
) {
    private class Data(val seed: Int, val texels: List<ByteArray>)

    /** The seed of the uploaded textures; null before the first upload. */
    var seed: Int? = null
        private set

    private var textures: List<RhiTexture> = emptyList()
    private var job: Deferred<Data>? = null
    private var jobSeed: Int? = null
    private var readyAt = 0L

    /**
     * While set, [request] waits for the wanted seed and [fade] is 1: a frame shows the textures as they end up, not
     * how far the generation got. For captures.
     */
    var settled = false

    /** True while a generation runs. */
    val generating: Boolean get() = job?.isCompleted == false

    protected fun texture(index: Int): RhiTexture? = textures.getOrNull(index)

    /** Main thread, once per frame: starts generating [wanted] if needed, uploads finished data. True once drawable. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun request(wanted: Int): Boolean {
        if (seed != wanted && jobSeed != wanted) {
            job?.cancel()
            jobSeed = wanted
            job = scope.async { Data(wanted, noises.map { it.generate(wanted.toLong()) }) }
        }
        if (settled) job?.let { runBlocking { it.join() } }
        val finished = job?.takeIf { it.isCompleted && !it.isCancelled }
        if (finished != null) {
            upload(finished.getCompleted())
            job = null
            jobSeed = null
        }
        return textures.isNotEmpty()
    }

    /** 0 to 1 over [fadeSeconds] after the first upload; 1 for every later seed. */
    fun fade(): Float = when {
        textures.isEmpty() -> 0f
        settled || fadeSeconds <= 0f -> 1f
        else -> ((nanoTime() - readyAt) / 1e9f / fadeSeconds).coerceIn(0f, 1f)
    }

    private fun upload(data: Data) {
        val first = textures.isEmpty()
        textures.forEach { it.close() }
        textures = noises.mapIndexed { i, noise -> create(noise, data.texels[i]) }
        seed = data.seed
        if (first) readyAt = nanoTime()
    }

    private fun create(noise: NoiseTexture, bytes: ByteArray): RhiTexture {
        val depth = if (noise.volume) noise.size else 1
        val type = if (noise.volume) TextureType.TEXTURE_3D else TextureType.TEXTURE_2D
        val mips = TextureDesc.fullMipChain(noise.size, noise.size, depth)
        val desc = TextureDesc(type, PixelFormat.RGBA8, noise.size, noise.size, 1, mips, TILING, depth = depth)
        val texture = device().createTexture(desc)
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).flip()
        texture.upload(0, 0, buffer)
        texture.generateMips()
        return texture
    }

    fun destroy() {
        job?.cancel()
        job = null
        jobSeed = null
        scope.cancel()
        textures.forEach { it.close() }
        textures = emptyList()
        seed = null
    }
}

private val TILING = SamplerDesc(Filter.LINEAR_MIPMAP_LINEAR, Filter.LINEAR, Wrap.REPEAT)
