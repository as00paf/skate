package com.pafoid.skate.engine.render.rhi

import org.joml.Vector2f
import org.joml.Vector2fc
import java.nio.ByteBuffer
import java.nio.FloatBuffer

/**
 * Render hardware interface. Backend-neutral: nothing in this package may use a graphics API (RhiGlIsolationGuardTest).
 * Everything runs on the main thread.
 */

/** Read once at creation. */
data class RhiCaps(
    val backend: String,
    val renderer: String,
    val version: String,
    val maxTextureSize: Int,
    val maxArrayLayers: Int,
    val maxAnisotropy: Float,
    val timerQueries: Boolean,
    /**
     * Whether COMPRESSED textures are stored block compressed (BC3, RGBA and sRGB) and take the blocks of
     * [BlockCompression] through [RhiTexture.uploadBlocks]; otherwise uncompressed. Blocks cooked offline are
     * [blockFormats].
     */
    val blockCompression: Boolean = false,
    /** Block formats [RhiTexture.uploadBlocks] takes as they are, cooked offline; empty on desktop. */
    val blockFormats: Set<BlockFormat> = emptySet(),
    /**
     * Shader array sizes this device lowers, by `#define` name ([ShaderLimits]); empty when it compiles them as
     * written. The code that fills those arrays reads [shaderLimit].
     */
    val shaderLimits: Map<String, Int> = emptyMap(),
    /** Whether [TextureType.TEXTURE_3D] textures can be created (and sampled as `sampler3D`). */
    val texture3D: Boolean = false,
    /** Whether [RhiDevice.readPixelsAsync] works; a device without it throws. */
    val asyncReadback: Boolean = false,
    /** The most samples a render target can have; 0 when the device has no multisampled targets. */
    val maxSamples: Int = 0,
) {
    /** [default] (the size the shaders declare), or less on this device. */
    fun shaderLimit(name: String, default: Int): Int = minOf(default, shaderLimits[name] ?: default)

    /** Every [RhiDevice.createTexture] calls it first: a type or block format this device does not have is refused. */
    fun requireSupported(desc: TextureDesc) {
        require(desc.type != TextureType.TEXTURE_3D || texture3D) {
            "$backend has no 3D textures ($renderer): check RhiCaps.texture3D first"
        }
        requireBlocks(desc)
    }

    /** A [TextureDesc.blocks] format this device does not store is refused. */
    fun requireBlocks(desc: TextureDesc) {
        val blocks = desc.blocks ?: return
        require(blocks in blockFormats) { "$backend does not store $blocks blocks ($renderer): check RhiCaps.blockFormats first" }
    }
}

interface RhiDevice : AutoCloseable {
    val caps: RhiCaps

    /** Forgets cached state that code outside the RHI (ImGui) may have changed. */
    fun beginFrame()

    /** Releases resources closed during the frame (deferred deletion). */
    fun endFrame()

    /** Undefined contents. */
    fun createBuffer(desc: BufferDesc): RhiBuffer

    fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: FloatArray): RhiBuffer

    fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: IntArray): RhiBuffer

    fun createVertexLayout(desc: VertexLayoutDesc): RhiVertexLayout

    /**
     * One vertex buffer per [VertexLayoutDesc.bindings] entry, same order. GL: a VAO; Vulkan: the binding list recorded
     * at draw time.
     */
    fun createVertexInput(layout: RhiVertexLayout, vertexBuffers: List<RhiBuffer>, indexBuffer: RhiBuffer? = null): RhiVertexInput

    /**
     * No contents yet: fill each level and layer with [RhiTexture.upload] (cube faces are layers 0-5 in +X, -X, +Y, -Y,
     * +Z, -Z order).
     */
    fun createTexture(desc: TextureDesc): RhiTexture

    /** Throws [ShaderCompileError] with the driver's log when a stage fails. */
    fun createShader(desc: ShaderDesc): RhiShader

    /** Never reports when the device has no timer queries. */
    fun createTimer(): RhiTimer

    /** Create once, bind with `setPipeline`. */
    fun createPipeline(desc: PipelineDesc): RhiPipeline

    fun createRenderTarget(desc: RenderTargetDesc): RhiRenderTarget

    /**
     * Null [target] is the window's back buffer. Tightly packed, bottom row first (GL order). Waits for the GPU:
     * picking, thumbnails and screenshots only.
     */
    fun readPixels(target: RhiRenderTarget?, attachment: Int, rect: IntRect, format: PixelFormat, out: ByteBuffer)

    /**
     * [readPixels] without waiting for the GPU: starts copying [rect] and returns at once. Read the result a few frames
     * later, when [RhiReadback.isReady]; the pixels are the ones drawn before this call, whatever is drawn next. Same
     * layout as [readPixels]. Close the readback when done: the device reuses its memory. Throws
     * [UnsupportedOperationException] when [RhiCaps.asyncReadback] is false.
     */
    fun readPixelsAsync(target: RhiRenderTarget?, attachment: Int, rect: IntRect, format: PixelFormat): RhiReadback =
        throw UnsupportedOperationException(
            "${caps.backend} cannot read pixels back asynchronously (${caps.renderer}): " +
                "check RhiCaps.asyncReadback first",
        )

    /** GL: one shared immediate list. */
    fun commandList(): RhiCommandList
}

/**
 * Set when a backend device is created, so code built before the window (asset loaders) can reach it lazily. Each
 * thread has its own [device], as a graphics context is current on one thread only.
 */
object RhiContext {
    private val current = ThreadLocal<RhiDevice?>()

    @Volatile
    private var newest: RhiDevice? = null

    /**
     * The device this thread may draw and upload with; null on every other thread, so a headless run beside a window
     * (the editor's Tests window) works as one without a GPU.
     */
    var device: RhiDevice?
        get() = current.get()
        set(value) {
            if (value != null) {
                newest = value
                current.set(value)
            } else {
                if (newest === current.get()) newest = null
                current.remove()
            }
        }

    /** Of this thread's device, else of the newest one: workers decode textures into the formats it takes. */
    val caps: RhiCaps? get() = (device ?: newest)?.caps

    fun require(): RhiDevice = device ?: error(
        "No RHI device on thread ${Thread.currentThread().name}: create one (OpenGlDevice.create()) once the " +
            "window's context is current, and use it on that thread only",
    )

    /** [RhiCaps.shaderLimit] of [caps]; [default] without a device. */
    fun shaderLimit(name: String, default: Int): Int = caps?.shaderLimit(name, default) ?: default
}

/** `#define` names of shader array sizes a device may lower ([RhiCaps.shaderLimits]). */
object ShaderLimits {
    /** `LightBlock` lights (`lighting.glsl`), LightPacking.MAX_LIGHTS. */
    const val MAX_LIGHTS = "MAX_LIGHTS"

    /** `ShadowBlock` local layer matrices (`lighting.glsl`), LocalShadows.MAX_LAYERS. */
    const val MAX_LOCAL_SHADOW_LAYERS = "MAX_LOCAL_SHADOW_LAYERS"

    /** `SkinBlock` joints (every skinned shader), SkeletonComponent's MAX_BONES. */
    const val MAX_BONES = "MAX_BONES"
}

/** [close] releases it once (deferred to [RhiDevice.endFrame]); further calls do nothing. */
interface RhiResource : AutoCloseable

/** A copy of pixels on its way from the GPU ([RhiDevice.readPixelsAsync]). */
interface RhiReadback : RhiResource {
    /** Bytes [read] writes. */
    val size: Int

    /** Whether [read] returns without waiting for the GPU. */
    val isReady: Boolean

    /**
     * Writes the pixels at [out]'s position without moving it, tightly packed, bottom row first; waits for the GPU
     * when not [isReady]. Throws [IllegalStateException] when closed or when the graphics context was lost since.
     */
    fun read(out: ByteBuffer)
}

interface RhiBuffer : RhiResource {
    val usage: BufferUsage
    val update: BufferUpdate

    /** Bytes. */
    val size: Long

    /** Must fit in [size]. */
    fun update(offset: Long, data: FloatArray)

    /** Must fit in [size]. */
    fun update(offset: Long, data: FloatBuffer)

    /** Must fit in [size]. */
    fun update(offset: Long, data: ByteBuffer)

    /** Undefined contents (GL: orphans the old storage). */
    fun resize(size: Long)

    fun replace(data: FloatArray)

    fun replace(data: IntArray)
}

interface RhiTexture : RhiResource {
    val desc: TextureDesc

    val sampler: SamplerDesc

    /**
     * A COMPRESSED format on a device with [RhiCaps.blockCompression]: it takes only [uploadBlocks]. False for
     * [TextureDesc.blocks] textures, which take cooked blocks the same way.
     */
    val isBlockCompressed: Boolean get() = false

    /** Null allocates without contents. */
    fun upload(level: Int, layer: Int, data: ByteBuffer?)

    /** Uncompressed formats; any row length. Allocates level 0 first when no [upload] has: texels outside the region are undefined. */
    fun uploadRegion(x: Int, y: Int, width: Int, height: Int, data: ByteBuffer)

    fun generateMips()

    /**
     * One level of a texture created with [TextureDesc.blocks], the blocks in rows from the top as cooked, or of an
     * [isBlockCompressed] one, as [BlockCompression] encodes them. The device encodes nothing and builds no mips, so
     * every level is uploaded.
     */
    fun uploadBlocks(level: Int, data: ByteBuffer) {
        val blocks = requireNotNull(desc.blocks) { "Not a block texture: $desc" }
        throw UnsupportedOperationException("This device stores no $blocks blocks")
    }

    fun setSampler(sampler: SamplerDesc)

    /** For ImGui and draw code outside [RhiCommandList] (GL: texture name). */
    val nativeHandle: Long
}

internal val PIXEL_CENTRE: Vector2fc = Vector2f()

/** Render into it between [RhiCommandList.beginPass] and `endPass`. */
interface RhiRenderTarget : RhiResource {
    val desc: RenderTargetDesc
    val width: Int
    val height: Int

    /**
     * Where the sample a depth blit keeps lies, in pixels from the pixel's centre; 0 without several samples. Depth
     * read back from such a blit belongs to this point.
     */
    val depthSample: Vector2fc get() = PIXEL_CENTRE

    /** Undefined contents; textures fetched before are closed. */
    fun resize(width: Int, height: Int)
    fun colorTexture(index: Int = 0): RhiTexture
    fun depthTexture(): RhiTexture?
}

/**
 * One table per shader. The backend uploads only values that changed (GL: at once; Vulkan: into the per-draw block at
 * `setParams`). A name the shader lacks is ignored.
 */
interface ShaderParams {
    fun set(name: String, value: Float)
    fun set(name: String, value: Int)
    fun set(name: String, x: Float, y: Float)
    fun set(name: String, x: Float, y: Float, z: Float)
    fun set(name: String, x: Float, y: Float, z: Float, w: Float)

    fun set(name: String, values: IntArray)

    /** Column-major, 16 values per matrix. */
    fun setMatrix4(name: String, values: FloatArray)
}

interface RhiShader : RhiResource {
    val desc: ShaderDesc
    fun parameters(): ShaderParams

    /** GL 3.3 has no `binding` qualifier; Vulkan declares it in the shader. False when the shader has no such block. */
    fun bindUniformBlock(blockName: String, binding: Int): Boolean
}

interface RhiVertexLayout : RhiResource {
    val desc: VertexLayoutDesc
}

/** Closing it keeps the buffers. */
interface RhiVertexInput : RhiResource {
    val layout: RhiVertexLayout
}

interface RhiPipeline : RhiResource {
    val desc: PipelineDesc
}

/** Results arrive a few frames later; [latestNs] is -1 until then. Read it after the frame's commands. */
interface RhiTimer : RhiResource {
    val latestNs: Long
}

/**
 * Immediate on GL, recorded on Vulkan. A draw uses the last [setPipeline], [setVertexInput], textures, parameters and
 * scissor.
 */
interface RhiCommandList {
    /** GL: only state that differs is changed. */
    fun setPipeline(pipeline: RhiPipeline)

    fun setVertexInput(input: RhiVertexInput)

    /** Null leaves the unit empty. */
    fun setTexture(slot: Int, texture: RhiTexture?)

    /** Target pixels, bottom-left origin; null draws unclipped. */
    fun setScissor(rect: IntRect?)

    fun draw(vertexCount: Int, firstVertex: Int = 0, instances: Int = 1)

    /** 32-bit indices. */
    fun drawIndexed(indexCount: Int, firstIndex: Int = 0, instances: Int = 1)

    /** Timers do not nest. */
    fun beginTimer(timer: RhiTimer)

    /** [RhiTimer.latestNs] picks up finished spans without waiting. */
    fun endTimer(timer: RhiTimer)

    fun setParams(params: ShaderParams)

    /**
     * Null [target] is the window's back buffer, which needs an explicit [viewport]. [clear] clears the attachments it
     * names whatever the depth-write and scissor state (Vulkan load ops); [viewport] defaults to the whole target.
     */
    fun beginPass(target: RhiRenderTarget?, layer: Int = 0, clear: ClearValues? = null, viewport: IntRect? = null)

    /** GL: back to the default framebuffer. */
    fun endPass()

    /**
     * Colour attachment 0, outside a pass. Null [dst] is the back buffer, which needs [dstRect]; null rects are the
     * whole target; [filter] applies when the sizes differ. [mask] adds the depth attachment (target to target, NEAREST
     * only).
     */
    fun blit(
        src: RhiRenderTarget, dst: RhiRenderTarget?, srcRect: IntRect? = null, dstRect: IntRect? = null,
        filter: Filter = Filter.NEAREST, mask: BlitMask = BlitMask.COLOR,
    )

    /** [size] -1 is the whole buffer. */
    fun setUniformBuffer(binding: Int, buffer: RhiBuffer, offset: Long = 0, size: Long = -1)
}
