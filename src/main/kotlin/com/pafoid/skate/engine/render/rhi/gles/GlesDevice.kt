package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.EngineStats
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
import com.pafoid.skate.engine.render.rhi.glcommon.GlStateCache
import com.pafoid.skate.engine.render.rhi.glcommon.NoTimer
import java.nio.ByteBuffer
import java.util.logging.Logger

/**
 * The OpenGL ES 3.2 backend of the RHI (AND-2, docs/design/TLG-12.md §4), over [GlesApi] so it runs on Android
 * (`GLES32`) and in desktop tests (LWJGL `opengles`). It renders what the GL 3.3 backend renders: shaders are
 * translated by [GlslToGles], and the GL ES differences are handled in [GlesFormats] and [GlesFeatures].
 *
 * Context loss is normal on Android: [onContextLost] forgets every GL name, and [restore] rebuilds every live
 * resource in the new context behind the same RHI objects. Buffers and textures keep a CPU copy of what was uploaded
 * for that; render target attachments come back with undefined contents (the next frame renders them again).
 *
 * Main thread (the GL thread) only, like the other backends.
 */
class GlesDevice private constructor(
    internal val api: GlesApi,
    private val withoutExtensions: Set<String>,
) : RhiDevice {
    override var caps: RhiCaps = readCaps()
        private set

    var features: GlesFeatures = readFeatures()
        private set

    /** True between [onContextLost] and [restore]: GL names are invalid and nothing may be created or drawn. */
    var isContextLost = false
        private set

    var isClosed = false
        private set

    internal val state = GlStateCache(GlesStateOps(this))
    internal val bindings = BindingCache(
        glBindVao = { api.bindVertexArray(it) },
        glActiveTexture = { api.activeTexture(Gles.TEXTURE0 + it) },
        glBindTexture = { kind, id -> api.bindTexture(TEXTURE_TARGETS[kind], id) },
        onStateChange = { EngineStats.stateChanges.incrementAndGet() },
    )
    internal val programs = GlesPrograms(api)
    internal val staging = GlesStaging()
    private val commands = GlesCommandList(this)
    private val objects = LinkedHashSet<GlesObject>()

    init {
        setInitialState()
    }

    override fun beginFrame() {
        state.invalidate()
        bindings.invalidate()
        programs.invalidate()
    }

    override fun endFrame() {
        // GL ES deletes a closed resource at once
    }

    override fun createBuffer(desc: BufferDesc): RhiBuffer = register { GlesBuffer(this, desc.usage, desc.update).also { it.resize(desc.size) } }

    override fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: FloatArray): RhiBuffer =
        register { GlesBuffer(this, usage, update).also { it.replace(data) } }

    override fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: IntArray): RhiBuffer =
        register { GlesBuffer(this, usage, update).also { it.replace(data) } }

    override fun createVertexLayout(desc: VertexLayoutDesc): RhiVertexLayout = GlesVertexLayout(desc)

    override fun createVertexInput(layout: RhiVertexLayout, vertexBuffers: List<RhiBuffer>, indexBuffer: RhiBuffer?): RhiVertexInput =
        register { GlesVertexInput(this, layout as GlesVertexLayout, vertexBuffers.map { it as GlesBuffer }, indexBuffer as GlesBuffer?) }

    override fun createTexture(desc: TextureDesc): RhiTexture = register { GlesTexture(this, desc, retainContents = true) }

    override fun createShader(desc: ShaderDesc): RhiShader = register { GlesShader(this, desc) }

    override fun createTimer(): RhiTimer = if (caps.timerQueries) register { GlesTimer(this) } else NoTimer

    override fun createPipeline(desc: PipelineDesc): RhiPipeline = GlesPipeline(desc)

    override fun createRenderTarget(desc: RenderTargetDesc): RhiRenderTarget = register { GlesRenderTarget(this, desc) }

    override fun readPixels(target: RhiRenderTarget?, attachment: Int, rect: IntRect, format: PixelFormat, out: ByteBuffer) {
        require(!format.isDepth) { "readPixels reads color attachments" }
        require(out.remaining() >= rect.width * rect.height * format.bytesPerPixel) { "Readback of $rect as $format overflows the buffer" }
        val fbo = (target as GlesRenderTarget?)?.fbo ?: 0
        api.bindFramebuffer(Gles.READ_FRAMEBUFFER, fbo)
        if (fbo != 0) api.readBuffer(Gles.COLOR_ATTACHMENT0 + attachment)
        api.pixelStorei(Gles.PACK_ALIGNMENT, 1)
        val read = GlesReadback.of(format)
        if (read.direct) {
            api.readPixels(rect.x, rect.y, rect.width, rect.height, read.format, read.type, out)
        } else {
            val scratch = staging.take(rect.width * rect.height * read.bytesPerPixel)
            api.readPixels(rect.x, rect.y, rect.width, rect.height, read.format, read.type, scratch)
            GlesReadback.pack(format, scratch, rect.width * rect.height, out)
        }
        api.bindFramebuffer(Gles.READ_FRAMEBUFFER, 0)
    }

    override fun commandList(): RhiCommandList = commands

    /**
     * The context was destroyed (Android: the EGL context of a paused activity): every GL name is now invalid. Nothing
     * is deleted; call [restore] once a new context is current.
     */
    fun onContextLost() {
        if (isContextLost) return
        isContextLost = true
        objects.forEach { it.lose() }
        programs.invalidate()
        state.invalidate()
        bindings.invalidate()
    }

    /**
     * A new context is current: reads its capabilities again and rebuilds every live buffer, texture, shader, vertex
     * input, render target and timer with what it held. Calls [onContextLost] first if nobody did.
     */
    fun restore() {
        onContextLost()
        lostContentReports.clear()
        caps = readCaps()
        features = readFeatures()
        setInitialState()
        isContextLost = false
        commands.reset()
        objects.toList().forEach { it.restore() }
        bindings.invalidate()
        api.bindVertexArray(0)
    }

    /**
     * Render targets read (sampled or blitted from) after a [restore] before anything rendered into them again: content
     * drawn once, which only its owner can draw again. Each is logged once.
     */
    val targetsReadWithLostContents: List<RenderTargetDesc> get() = lostContentReports.toList()
    private val lostContentReports = LinkedHashSet<RenderTargetDesc>()

    internal fun reportLostContents(target: GlesRenderTarget) {
        if (lostContentReports.add(target.desc)) {
            log.warning("Render target ${target.desc} is read after a context loss before being rendered again: it shows nothing")
        }
    }

    /** Live resources the device rebuilds on [restore]. */
    internal val liveObjects: Int get() = objects.size

    /** Creates a resource and tracks it; nothing is created while the context is lost. */
    private inline fun <T : GlesObject> register(create: () -> T): T {
        check(!isContextLost) { "No GL ES context: create resources after restore()" }
        return create().also { objects += it }
    }

    internal fun unregister(resource: GlesObject) {
        objects -= resource
    }

    override fun close() {
        isClosed = true
        if (RhiContext.device === this) RhiContext.device = null
    }

    private fun setInitialState() {
        api.enable(Gles.BLEND)
        api.blendFuncSeparate(Gles.SRC_ALPHA, Gles.ONE_MINUS_SRC_ALPHA, Gles.SRC_ALPHA, Gles.ONE_MINUS_SRC_ALPHA)
    }

    private fun readFeatures(): GlesFeatures {
        val count = api.getInteger(Gles.NUM_EXTENSIONS)
        val extensions = (0 until count).mapNotNullTo(HashSet()) { api.getStringi(Gles.EXTENSIONS, it) } - withoutExtensions
        return GlesFeatures.of(extensions)
    }

    private fun readCaps(): RhiCaps {
        val version = api.getString(Gles.VERSION).orEmpty()
        val (major, minor) = parseGlesVersion(version) ?: error("Not an OpenGL ES context: '$version'")
        check(major > 3 || (major == 3 && minor >= 2)) { "The GL ES backend needs OpenGL ES 3.2, got '$version'" }
        val f = readFeatures()
        return RhiCaps(
            backend = BACKEND,
            renderer = api.getString(Gles.RENDERER).orEmpty(),
            version = version,
            maxTextureSize = api.getInteger(Gles.MAX_TEXTURE_SIZE),
            maxArrayLayers = api.getInteger(Gles.MAX_ARRAY_TEXTURE_LAYERS),
            maxAnisotropy = if (f.anisotropy) api.getFloat(Gles.MAX_TEXTURE_MAX_ANISOTROPY_EXT) else 1f,
            timerQueries = f.timerQueries,
            blockCompression = false,
        )
    }

    companion object {
        const val BACKEND = "OpenGL ES 3.2"

        private val log = Logger.getLogger("skate.rhi.gles")

        /** Binding cache kinds, indexed like [TEXTURE_TARGETS]. */
        internal const val KIND_2D = 0
        internal const val KIND_2D_ARRAY = 1
        internal const val KIND_CUBE = 2
        private val TEXTURE_TARGETS = intArrayOf(Gles.TEXTURE_2D, Gles.TEXTURE_2D_ARRAY, Gles.TEXTURE_CUBE_MAP)

        /**
         * The device of the GL ES 3.2 context current on this thread; it becomes [RhiContext.device].
         *
         * @param withoutExtensions Extensions to treat as absent, to exercise the fallbacks (tests)
         */
        fun create(api: GlesApi, withoutExtensions: Set<String> = emptySet()): GlesDevice =
            GlesDevice(api, withoutExtensions).also { RhiContext.device = it }
    }
}
