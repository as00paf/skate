package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.BufferDesc
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PipelineDesc
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiCaps
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiPipeline
import com.pafoid.skate.engine.render.rhi.RhiReadback
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiShader
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiTimer
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.glcommon.BindingCache
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.render.rhi.glcommon.GlApi
import com.pafoid.skate.engine.render.rhi.glcommon.GlApiStateOps
import com.pafoid.skate.engine.render.rhi.glcommon.GlPassOps
import com.pafoid.skate.engine.render.rhi.glcommon.GlPixelRead
import com.pafoid.skate.engine.render.rhi.glcommon.GlProgramTracker
import com.pafoid.skate.engine.render.rhi.glcommon.GlReadbackPool
import com.pafoid.skate.engine.render.rhi.glcommon.GlStateCache
import com.pafoid.skate.engine.render.rhi.glcommon.GlTimer
import com.pafoid.skate.engine.render.rhi.glcommon.GpuTimerRing
import com.pafoid.skate.engine.render.rhi.glcommon.NoTimer
import com.pafoid.skate.engine.render.rhi.glcommon.readbackBytes
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL13.GL_MULTISAMPLE
import org.lwjgl.opengl.GL32.GL_TEXTURE_CUBE_MAP_SEAMLESS
import org.lwjgl.opengl.GLUtil
import java.io.PrintStream
import java.nio.ByteBuffer

/**
 * OpenGL 3.3 core over [api]. Create it with [create] once the window's context is current (it replaces
 * `GL.createCapabilities()`). The device owns every per-context cache, like `GlesDevice`; its resources reach them
 * through it.
 */
class OpenGlDevice internal constructor(
    internal val api: GlApi,
    override val caps: RhiCaps,
) : RhiDevice {

    var isClosed = false
        private set

    internal val state = GlStateCache(GlApiStateOps(api))
    internal val bindings: BindingCache = GlPassOps.bindings(api)
    internal val programs = GlProgramTracker(api)
    private val commands = GlCommandList(this)

    /** ImGui and the window system change them between frames. */
    override fun beginFrame() {
        state.invalidate()
        bindings.invalidate()
        programs.invalidate()
    }

    /** GL deletes a closed resource at once. */
    override fun endFrame() = Unit

    override fun createBuffer(desc: BufferDesc): RhiBuffer = GlBuffer.create(this, desc.usage, desc.update, desc.size)

    override fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: FloatArray): RhiBuffer =
        GlBuffer.create(this, usage, update, data)

    override fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: IntArray): RhiBuffer =
        GlBuffer.create(this, usage, update, data)

    override fun createVertexLayout(desc: VertexLayoutDesc): RhiVertexLayout = GlVertexLayout(desc)

    override fun createVertexInput(layout: RhiVertexLayout, vertexBuffers: List<RhiBuffer>, indexBuffer: RhiBuffer?): RhiVertexInput =
        GlVertexInput(this, layout as GlVertexLayout, vertexBuffers, indexBuffer)

    override fun createTexture(desc: TextureDesc): RhiTexture {
        caps.requireSupported(desc)
        return GlTexture(this, desc, caps.maxAnisotropy > 1f, caps.blockCompression)
    }

    override fun createShader(desc: ShaderDesc): RhiShader = GlShader(this, desc)

    override fun createTimer(): RhiTimer = if (caps.timerQueries) GlTimer(GpuTimerRing(GlTimerQueries)) else NoTimer

    override fun createPipeline(desc: PipelineDesc): RhiPipeline = GlPipeline(desc)

    override fun createRenderTarget(desc: RenderTargetDesc): RhiRenderTarget = GlRenderTarget(this, desc, caps.maxAnisotropy > 1f)

    override fun readPixels(target: RhiRenderTarget?, attachment: Int, rect: IntRect, format: PixelFormat, out: ByteBuffer) {
        require(!format.isDepth) { "readPixels reads color attachments" }
        require(out.remaining() >= rect.width * rect.height * format.readbackBytes) {
            "Readback of $rect as $format overflows the buffer"
        }
        val fbo = (target as GlRenderTarget?)?.fbo ?: 0
        api.bindFramebuffer(Gl.READ_FRAMEBUFFER, fbo)
        if (fbo != 0) api.readBuffer(Gl.COLOR_ATTACHMENT0 + attachment)
        api.pixelStorei(Gl.PACK_ALIGNMENT, 1)
        val (_, glFormat, glType) = GlFormats.texture(format)
        api.readPixels(rect.x, rect.y, rect.width, rect.height, glFormat, glType, out)
        api.bindFramebuffer(Gl.READ_FRAMEBUFFER, 0)
    }

    private val readbacks = GlReadbackPool(api)

    override fun readPixelsAsync(
        target: RhiRenderTarget?, attachment: Int, rect: IntRect, format: PixelFormat,
    ): RhiReadback {
        require(!format.isDepth) { "readPixelsAsync reads color attachments" }
        val (_, glFormat, glType) = GlFormats.texture(format)
        val pixels = GlPixelRead(glFormat, glType, format.readbackBytes, format.readbackBytes)
        return readbacks.start((target as GlRenderTarget?)?.fbo ?: 0, attachment, rect) { pixels }
    }

    override fun commandList(): RhiCommandList = commands

    /** The context itself belongs to the window. */
    override fun close() {
        isClosed = true
        readbacks.close()
        if (RhiContext.device === this) RhiContext.device = null
    }

    companion object {
        const val BACKEND = "OpenGL 3.3 core"

        /**
         * Block compression needs both S3TC (BC3 RGBA) and EXT_texture_sRGB (its sRGB variant).
         *
         * @param debugOutput Receives KHR_debug messages (debug contexts only)
         * @param shaderLimits [RhiCaps.shaderLimits]: the CPU side fills no more than another device's arrays, while
         * the GL shaders keep their sizes (a parity reference for the GL ES 3.0 path)
         * @param allowBlockCompression BC3 needs S3TC for RGBA and EXT_texture_sRGB for its sRGB variant: both or
         * neither
         */
        fun create(
            debugOutput: PrintStream? = null,
            shaderLimits: Map<String, Int> = emptyMap(),
            allowBlockCompression: Boolean = true,
        ): OpenGlDevice {
            val capabilities = GL.createCapabilities()
            debugOutput?.let { GLUtil.setupDebugMessageCallback(it) }

            val api = LwjglGlApi
            api.enable(Gl.BLEND)
            api.blendFuncSeparate(Gl.SRC_ALPHA, Gl.ONE_MINUS_SRC_ALPHA, Gl.SRC_ALPHA, Gl.ONE_MINUS_SRC_ALPHA)
            api.enable(GL_TEXTURE_CUBE_MAP_SEAMLESS)
            api.enable(GL_MULTISAMPLE)

            val anisotropic = capabilities.GL_EXT_texture_filter_anisotropic || capabilities.GL_ARB_texture_filter_anisotropic
            val caps = RhiCaps(
                backend = BACKEND,
                renderer = api.getString(Gl.RENDERER).orEmpty(),
                version = api.getString(Gl.VERSION).orEmpty(),
                maxTextureSize = api.getInteger(Gl.MAX_TEXTURE_SIZE),
                maxArrayLayers = api.getInteger(Gl.MAX_ARRAY_TEXTURE_LAYERS),
                maxAnisotropy = if (anisotropic) api.getFloat(Gl.MAX_TEXTURE_MAX_ANISOTROPY) else 1f,
                timerQueries = capabilities.OpenGL33 || capabilities.GL_ARB_timer_query,
                blockCompression = allowBlockCompression &&
                    capabilities.GL_EXT_texture_compression_s3tc && capabilities.GL_EXT_texture_sRGB,
                shaderLimits = shaderLimits,
                texture3D = true,
                asyncReadback = true,
                maxSamples = api.getInteger(Gl.MAX_SAMPLES),
            )
            return OpenGlDevice(api, caps).also { RhiContext.device = it }
        }
    }
}
