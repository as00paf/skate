package com.pafoid.skate.engine.render.material

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.BlendState
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.rhi.PipelineState
import com.pafoid.skate.engine.render.state.PipelineStates
import org.joml.Vector2f
import org.joml.Vector3f
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.cos
import kotlin.math.sin

/**
 * One layer of a [TextureComposite] (a tattoo, GPL-24 §6.4): an RGBA image with a transparent background, placed in
 * the base texture's UV space. Its [0, 1]² square is scaled by [uvScale], turned by [rotationDeg] (counter-clockwise)
 * about its centre, and its lower-left corner (before turning) sits at [uvOffset]. [opacity] scales its alpha.
 */
data class CompositeLayer(
    val texture: Texture,
    val uvOffset: Vector2f = Vector2f(),
    val uvScale: Vector2f = Vector2f(1f),
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
) {
    /**
     * The affine map from base UV to this layer's UV, as two rows (`u = r[0]·x + r[1]·y + r[2]`,
     * `v = r[3]·x + r[4]·y + r[5]`), written into [out]. Inverse of placing the layer: `base = c + R(θ)·((l − ½)·s)`
     * with `c = offset + s/2`, so `l = R(−θ)·(base − c) / s + ½`.
     */
    fun baseToLayer(out: FloatArray = FloatArray(6)): FloatArray {
        val sx = if (uvScale.x == 0f) 1e-6f else uvScale.x
        val sy = if (uvScale.y == 0f) 1e-6f else uvScale.y
        val cx = uvOffset.x + uvScale.x * 0.5f
        val cy = uvOffset.y + uvScale.y * 0.5f
        val a = Math.toRadians(rotationDeg.toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        // R(−θ) = [[c, s], [−s, c]]
        out[0] = c / sx; out[1] = s / sx; out[2] = -(c * cx + s * cy) / sx + 0.5f
        out[3] = -s / sy; out[4] = c / sy; out[5] = -(-s * cx + c * cy) / sy + 0.5f
        return out
    }
}

/**
 * A per-character texture: a base colour texture with [CompositeLayer]s drawn over it in order (GPL-24 §6.4, REN-32,
 * human decision 4: tattoos applied live, baked once per change). [set] queues a bake that [TextureCompositor] runs at
 * the start of the next rendered frame; [texture] then holds the result (same size as the base, its alpha kept) and
 * can be used as a material's base colour texture, typically through `RenderComponent.materialOverrides`.
 *
 * The [texture] object stays the same across re-bakes, so a material pointing at it picks up every change. Call
 * [release] when the character goes away. Safe to call from any thread.
 */
class TextureComposite {
    /** The composited texture; its `rhi` is null until the first bake. */
    val texture = Texture()

    @Volatile
    internal var base: Texture? = null
        private set
    @Volatile
    internal var layers: List<CompositeLayer> = emptyList()
        private set

    /** Bumped by [set]; [bakedVersion] catches up when the bake ran. */
    @Volatile
    var version = 0L
        private set
    @Volatile
    var bakedVersion = 0L
        internal set

    /** True once the latest [set] has been baked. */
    val ready: Boolean get() = version != 0L && bakedVersion == version

    internal var target: RhiRenderTarget? = null
    @Volatile
    internal var released = false

    /** Composites [layers] over [base] on the next frame. */
    fun set(base: Texture, layers: List<CompositeLayer>) {
        this.base = base
        this.layers = layers.toList()
        version++
        released = false
        TextureCompositor.requests.add(this)
    }

    /** Frees the GPU texture on the next frame. */
    fun release() {
        released = true
        TextureCompositor.requests.add(this)
    }
}

/**
 * Runs queued [TextureComposite] bakes (REN-32), at most [budget] per frame, outside any render pass: one draw copies
 * the base, then one blended draw per layer. The colour blends "over" while the target alpha stays the base's.
 *
 * @param shader `texture_composite.glsl`; null (tests without shaders, missing asset) leaves the requests queued.
 */
class TextureCompositor(
    private val shader: () -> Shader?,
    private val device: () -> RhiDevice? = { RhiContext.device },
    private val budget: Int = 4,
) {
    private val copyPipelines = PipelineCache(PipelineStates.FULLSCREEN)
    private val layerPipelines = PipelineCache(LAYER_STATE)
    private var quadBuffer: RhiBuffer? = null
    private var quad: RhiVertexInput? = null
    private val transform = FloatArray(6)

    /** Bakes up to [budget] queued composites; returns how many were baked. */
    fun process(): Int {
        if (requests.isEmpty()) return 0
        val d = device() ?: return 0
        val program = shader() ?: return 0
        var baked = 0
        while (baked < budget) {
            val c = requests.poll() ?: break
            if (c.released) { free(c); continue }
            if (c.ready) continue
            if (bake(d, program, c)) baked++
        }
        return baked
    }

    private fun bake(d: RhiDevice, program: Shader, c: TextureComposite): Boolean {
        val version = c.version
        val base = c.base?.rhi ?: return false.also { c.bakedVersion = version } // nothing to draw over
        val w = base.desc.width
        val h = base.desc.height
        val target = c.target?.also { if (it.width != w || it.height != h) it.resize(w, h) }
            ?: d.createRenderTarget(RenderTargetDesc(w, h, depth = null, colorSampler = SAMPLER)).also { c.target = it }
        val input = quad ?: d.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, QUAD).let { buffer ->
            quadBuffer = buffer
            d.createVertexInput(d.createVertexLayout(VertexLayouts.FULLSCREEN_2D), listOf(buffer)).also { quad = it }
        }
        val cmd = d.commandList()
        cmd.beginPass(target)
        program.start()
        program.uploadInt(TEXTURE, 0)
        // The base, copied as is
        IDENTITY.copyInto(transform)
        draw(cmd, program, input, copyPipelines, base, transform, 1f, clip = false)
        for (layer in c.layers) {
            val texture = layer.texture.rhi ?: continue
            if (layer.opacity <= 0f) continue
            draw(cmd, program, input, layerPipelines, texture, layer.baseToLayer(transform), layer.opacity.coerceAtMost(1f), clip = true)
        }
        program.stop()
        cmd.endPass()
        cmd.setTexture(0, null)
        c.texture.width = w
        c.texture.height = h
        c.texture.channels = 4
        c.texture.rhi = target.colorTexture()
        c.texture.texId = target.colorTexture().nativeHandle.toInt()
        c.bakedVersion = version
        EngineStats.textureComposites.incrementAndGet()
        return true
    }

    private fun draw(
        cmd: RhiCommandList, program: Shader, input: RhiVertexInput, pipelines: PipelineCache,
        texture: RhiTexture, t: FloatArray, opacity: Float, clip: Boolean,
    ) {
        val pipeline = pipelines.get(program, input.layout) ?: return
        program.uploadVec3f(ROW_U, row.set(t[0], t[1], t[2]))
        program.uploadVec3f(ROW_V, row.set(t[3], t[4], t[5]))
        program.uploadFloat(OPACITY, opacity)
        program.uploadInt(CLIP, if (clip) 1 else 0)
        cmd.setTexture(0, texture)
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(input)
        cmd.draw(QUAD.size / 2)
    }

    private val row = Vector3f()

    private fun free(c: TextureComposite) {
        c.target?.close()
        c.target = null
        c.texture.rhi = null
        c.texture.texId = -1
        c.bakedVersion = 0
    }

    fun destroy() {
        copyPipelines.close()
        layerPipelines.close()
        quad?.close(); quad = null
        quadBuffer?.close(); quadBuffer = null
    }

    companion object {
        /** Composites waiting for a frame; [TextureComposite.set] and [TextureComposite.release] add to it. */
        internal val requests = ConcurrentLinkedQueue<TextureComposite>()

        const val TEXTURE = "uTexture"
        const val ROW_U = "uRowU"
        const val ROW_V = "uRowV"
        const val OPACITY = "uOpacity"
        const val CLIP = "uClip"

        /** Colour "over", target alpha kept (the base's: a skin texture's alpha stays as authored). */
        val LAYER_STATE: PipelineState = PipelineStates.FULLSCREEN.copy(
            blend = BlendState(true, BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ZERO, BlendFactor.ONE),
        )

        private val IDENTITY = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f)
        private val SAMPLER = SamplerDesc(Filter.LINEAR, Filter.LINEAR, Wrap.REPEAT)
        private val QUAD = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
    }
}
