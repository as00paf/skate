package com.pafoid.skate.engine.render.rhi.gles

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
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.render.rhi.glcommon.GlApiStateOps
import com.pafoid.skate.engine.render.rhi.glcommon.GlPassOps
import com.pafoid.skate.engine.render.rhi.glcommon.GlPixelPacker
import com.pafoid.skate.engine.render.rhi.glcommon.GlPixelRead
import com.pafoid.skate.engine.render.rhi.glcommon.GlProgramTracker
import com.pafoid.skate.engine.render.rhi.glcommon.GlReadbackPool
import com.pafoid.skate.engine.render.rhi.glcommon.GlStateCache
import com.pafoid.skate.engine.render.rhi.glcommon.NoTimer
import com.pafoid.skate.engine.render.rhi.glcommon.readbackBytes
import java.nio.ByteBuffer
import java.util.logging.Logger

/**
 * The OpenGL ES RHI backend over [GlesApi]: the full renderer on 3.2, fallbacks on 3.0 and 3.1 ([GlesFeatures]).
 * [onContextLost] forgets every GL name and [restore] rebuilds each live resource behind the same RHI object; render
 * target contents come back undefined. GL thread only.
 */
class GlesDevice private constructor(
    internal val api: GlesApi,
    private val withoutExtensions: Set<String>,
    private val forceEs30: Boolean,
) : RhiDevice {
    internal val staging = GlesStaging()

    /** Read with [caps]. */
    var features: GlesFeatures = GlesFeatures.NONE
        private set

    override var caps: RhiCaps = readCaps()
        private set

    var isContextLost = false
        private set

    var isClosed = false
        private set

    /** Without EXT_depth_clamp the clamp lives in the shaders of the pipelines that ask for it ([GlslToGles]). */
    internal val state = GlStateCache(GlApiStateOps(api) { features.depthClamp })
    internal val bindings = GlPassOps.bindings(api)
    internal val programs = GlProgramTracker(api)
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

    override fun endFrame() = Unit

    override fun createBuffer(desc: BufferDesc): RhiBuffer = register { GlesBuffer(this, desc.usage, desc.update).also { it.resize(desc.size) } }

    override fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: FloatArray): RhiBuffer =
        register { GlesBuffer(this, usage, update).also { it.replace(data) } }

    override fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: IntArray): RhiBuffer =
        register { GlesBuffer(this, usage, update).also { it.replace(data) } }

    override fun createVertexLayout(desc: VertexLayoutDesc): RhiVertexLayout = GlesVertexLayout(desc)

    override fun createVertexInput(layout: RhiVertexLayout, vertexBuffers: List<RhiBuffer>, indexBuffer: RhiBuffer?): RhiVertexInput =
        register { GlesVertexInput(this, layout as GlesVertexLayout, vertexBuffers.map { it as GlesBuffer }, indexBuffer as GlesBuffer?) }

    override fun createTexture(desc: TextureDesc): RhiTexture {
        caps.requireSupported(desc)
        return register { GlesTexture(this, desc, retainContents = true) }
    }

    override fun createShader(desc: ShaderDesc): RhiShader = register { GlesShader(this, desc) }

    override fun createTimer(): RhiTimer = if (caps.timerQueries) register { GlesTimer(this) } else NoTimer

    override fun createPipeline(desc: PipelineDesc): RhiPipeline {
        val pipeline = GlesPipeline(desc)
        if (desc.state.depth.clamp && !features.depthClamp) pipeline.shader.clampInShader()
        return pipeline
    }

    override fun createRenderTarget(desc: RenderTargetDesc): RhiRenderTarget = register { GlesRenderTarget(this, desc) }

    override fun readPixels(target: RhiRenderTarget?, attachment: Int, rect: IntRect, format: PixelFormat, out: ByteBuffer) {
        require(!format.isDepth) { "readPixels reads color attachments" }
        require(out.remaining() >= rect.width * rect.height * format.readbackBytes) {
            "Readback of $rect as $format overflows the buffer"
        }
        val fbo = (target as GlesRenderTarget?)?.fbo ?: 0
        api.bindFramebuffer(Gl.READ_FRAMEBUFFER, fbo)
        if (fbo != 0) api.readBuffer(Gl.COLOR_ATTACHMENT0 + attachment)
        api.pixelStorei(Gl.PACK_ALIGNMENT, 1)
        val stored = (target as GlesRenderTarget?)?.colorFormat(attachment) ?: Gl.RGBA8
        val read = readOf(format, stored)
        if (read.direct) {
            api.readPixels(rect.x, rect.y, rect.width, rect.height, read.format, read.type, out)
        } else {
            val scratch = staging.take(rect.width * rect.height * read.bytesPerPixel)
            api.readPixels(rect.x, rect.y, rect.width, rect.height, read.format, read.type, scratch)
            GlesReadback.pack(format, scratch, rect.width * rect.height, out, read)
        }
        api.bindFramebuffer(Gl.READ_FRAMEBUFFER, 0)
    }

    private val readbacks = GlReadbackPool(api)

    override fun readPixelsAsync(
        target: RhiRenderTarget?, attachment: Int, rect: IntRect, format: PixelFormat,
    ): RhiReadback {
        require(!format.isDepth) { "readPixelsAsync reads color attachments" }
        check(!isContextLost) { "No GL ES context: read pixels after restore()" }
        val stored = (target as GlesRenderTarget?)?.colorFormat(attachment) ?: Gl.RGBA8
        return readbacks.start(target?.fbo ?: 0, attachment, rect) {
            val read = readOf(format, stored)
            val convert = GlPixelPacker { raw, pixels, out -> GlesReadback.pack(format, raw, pixels, out, read) }
            val pack = convert.takeUnless { read.direct }
            GlPixelRead(read.format, read.type, read.bytesPerPixel, format.readbackBytes, pack)
        }
    }

    /** With the attachment bound for reading. */
    private fun readOf(format: PixelFormat, stored: Int): GlesReadback.Read =
        if (GlesReadback.needsImplementationRead(format, stored, features)) {
            implementationRead(stored)
        } else {
            GlesReadback.of(format, stored)
        }

    override fun commandList(): RhiCommandList = commands

    /** Per stored float format (RGBA16F, R11F_G11F_B10F): the read the driver named, asked once per context. */
    private var halfFloatRead: GlesReadback.Read? = null
    private var packedFloatRead: GlesReadback.Read? = null

    /**
     * Asked with the attachment bound for reading, since the pair depends on its format. A failed query leaves its
     * error behind (and would leave a stale value), so each one is checked and a failure reads [GlesReadback.FALLBACK].
     */
    private fun implementationRead(stored: Int): GlesReadback.Read {
        val half = stored == Gl.RGBA16F
        (if (half) halfFloatRead else packedFloatRead)?.let { return it }
        val format = api.getInteger(Gles.IMPLEMENTATION_COLOR_READ_FORMAT)
        val formatError = api.getError()
        val type = api.getInteger(Gles.IMPLEMENTATION_COLOR_READ_TYPE)
        val typeError = api.getError()
        val read = if (formatError == Gl.NO_ERROR && typeError == Gl.NO_ERROR) {
            GlesReadback.implementation(format, type)
        } else {
            GlesReadback.FALLBACK
        }
        if (half) halfFloatRead = read else packedFloatRead = read
        return read
    }

    /** The EGL context was destroyed: GL names are invalid, and nothing is deleted. */
    fun onContextLost() {
        if (isContextLost) return
        isContextLost = true
        objects.forEach { it.lose() }
        readbacks.lose()
        halfFloatRead = null
        packedFloatRead = null
        programs.invalidate()
        state.invalidate()
        bindings.invalidate()
    }

    /** Rebuilds every live resource on the new current context; calls [onContextLost] first if nobody did. */
    fun restore() {
        onContextLost()
        lostContentReports.clear()
        caps = readCaps()
        setInitialState()
        isContextLost = false
        commands.reset()
        objects.toList().forEach { it.restore() }
        bindings.invalidate()
        api.bindVertexArray(0)
    }

    /**
     * Targets read after [restore] before anything rendered into them: drawn once, so only their owner can draw them
     * again. Each is logged once.
     */
    val targetsReadWithLostContents: List<RenderTargetDesc> get() = lostContentReports.toList()
    private val lostContentReports = LinkedHashSet<RenderTargetDesc>()

    internal fun reportLostContents(target: GlesRenderTarget) {
        if (lostContentReports.add(target.desc)) {
            log.warning("Render target ${target.desc} is read after a context loss before being rendered again: it shows nothing")
        }
    }

    internal val liveObjects: Int get() = objects.size

    private val warned = HashSet<String>()

    internal fun warnOnce(message: String) {
        if (warned.add(message)) log.warning(message)
    }

    private inline fun <T : GlesObject> register(create: () -> T): T {
        check(!isContextLost) { "No GL ES context: create resources after restore()" }
        return create().also { objects += it }
    }

    internal fun unregister(resource: GlesObject) {
        objects -= resource
    }

    /**
     * The context goes with the device (the player destroys it next): resources still alive are dropped, not deleted,
     * so their retained texture levels and buffer copies are not kept for a restore that never comes.
     */
    override fun close() {
        isClosed = true
        readbacks.lose()
        objects.clear()
        lostContentReports.clear()
        if (RhiContext.device === this) RhiContext.device = null
    }

    private fun setInitialState() {
        api.enable(Gl.BLEND)
        api.blendFuncSeparate(Gl.SRC_ALPHA, Gl.ONE_MINUS_SRC_ALPHA, Gl.SRC_ALPHA, Gl.ONE_MINUS_SRC_ALPHA)
    }

    private fun readFeatures(): GlesFeatures {
        val count = api.getInteger(Gl.NUM_EXTENSIONS)
        val extensions =
            (0 until count).mapNotNullTo(HashSet()) { api.getStringi(Gl.EXTENSIONS, it) } - withoutExtensions
        val formatCount = api.getInteger(Gl.NUM_COMPRESSED_TEXTURE_FORMATS)
        val listed = api.getIntegers(Gl.COMPRESSED_TEXTURE_FORMATS, formatCount).toSet()
        val debugOutput = isEs32() || KHR_DEBUG in extensions
        val astc = GlesFeatures.ASTC_LDR !in withoutExtensions && ASTC_FORMATS.all { it in listed && accepts(it, debugOutput) }
        return GlesFeatures.of(extensions, astc, es32 = !forceEs30 && isEs32())
    }

    /**
     * Uploads one zero block: a driver may list a format and still refuse it (the Intel Arc desktop driver answers
     * GL_INVALID_ENUM to ASTC). The refusal is expected, so it stays out of the debug output.
     */
    private fun accepts(blockFormat: Int, debugOutput: Boolean): Boolean {
        val debug = debugOutput && api.isEnabled(Gles.DEBUG_OUTPUT)
        if (debug) api.disable(Gles.DEBUG_OUTPUT)
        var drained = 0
        while (drained++ < MAX_PENDING_ERRORS && api.getError() != Gl.NO_ERROR) Unit
        val texture = api.genTexture()
        api.bindTexture(Gl.TEXTURE_2D, texture)
        val zeroBlock = staging.take(PROBE_BLOCK_BYTES).also { it.put(ByteArray(PROBE_BLOCK_BYTES)).flip() }
        api.compressedTexImage2D(Gl.TEXTURE_2D, 0, blockFormat, 4, 4, zeroBlock)
        val accepted = api.getError() == Gl.NO_ERROR
        api.bindTexture(Gl.TEXTURE_2D, 0)
        api.deleteTexture(texture)
        if (debug) api.enable(Gles.DEBUG_OUTPUT)
        return accepted
    }

    private fun isEs32(): Boolean {
        val (major, minor) = parseGlesVersion(api.getString(Gl.VERSION).orEmpty()) ?: return false
        return major > 3 || (major == 3 && minor >= 2)
    }

    private fun readCaps(): RhiCaps {
        val version = api.getString(Gl.VERSION).orEmpty()
        val (major, _) = parseGlesVersion(version) ?: error("Not an OpenGL ES context: '$version'")
        check(major >= 3) { "The GL ES backend needs OpenGL ES 3.0 or newer, got '$version'" }
        val f = readFeatures()
        features = f
        return RhiCaps(
            backend = if (f.es32) BACKEND else BACKEND_ES30,
            renderer = api.getString(Gl.RENDERER).orEmpty(),
            version = version,
            maxTextureSize = api.getInteger(Gl.MAX_TEXTURE_SIZE),
            maxArrayLayers = api.getInteger(Gl.MAX_ARRAY_TEXTURE_LAYERS),
            maxAnisotropy = if (f.anisotropy) api.getFloat(Gl.MAX_TEXTURE_MAX_ANISOTROPY) else 1f,
            timerQueries = f.timerQueries,
            blockCompression = false,
            blockFormats = GlesFormats.blockFormats(f),
            asyncReadback = true,
            maxSamples = api.getInteger(Gl.MAX_SAMPLES),
            shaderLimits = if (f.es32) emptyMap() else GlslToGles.ES30_LIMITS,
        )
    }

    companion object {
        const val BACKEND = "OpenGL ES 3.2"
        const val BACKEND_ES30 = "OpenGL ES 3.0"

        private val log = Logger.getLogger("skate.rhi.gles")

        private val ASTC_FORMATS = intArrayOf(Gles.COMPRESSED_RGBA_ASTC_4x4, Gles.COMPRESSED_SRGB8_ALPHA8_ASTC_4x4)
        private const val PROBE_BLOCK_BYTES = 16
        private const val MAX_PENDING_ERRORS = 8
        private const val KHR_DEBUG = "GL_KHR_debug"

        /**
         * Also sets [RhiContext.device]. [withoutExtensions] are treated as absent, and [forceEs30] takes the GL ES 3.0
         * path on a newer context, to exercise the fallbacks.
         */
        fun create(api: GlesApi, withoutExtensions: Set<String> = emptySet(), forceEs30: Boolean = false): GlesDevice =
            GlesDevice(api, withoutExtensions, forceEs30).also { RhiContext.device = it }
    }
}
