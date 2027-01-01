package com.pafoid.skate.engine.render.rhi.vulkan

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
import com.pafoid.skate.engine.render.rhi.glcommon.readbackBytes
import org.lwjgl.system.MemoryUtil.NULL
import org.lwjgl.vulkan.VK10.*
import java.nio.ByteBuffer

/**
 * Opt-in only (the project's graphics backend; `SKATE_RHI` in the GPU tests): the editor always uses OpenGL. A window must be created with
 * `GLFW_CLIENT_API = GLFW_NO_API`; without one the device renders offscreen only.
 */
class VulkanDevice private constructor(
    internal val core: VkCore,
    window: Long,
    vsync: Boolean,
    val framesInFlight: Int,
) : RhiDevice {

    override val caps = RhiCaps(
        backend = BACKEND,
        renderer = core.deviceName,
        version = "Vulkan ${core.apiVersion ushr 22}.${(core.apiVersion ushr 12) and 0x3FF}.${core.apiVersion and 0xFFF}",
        maxTextureSize = core.maxImageDimension2D,
        maxArrayLayers = core.maxImageArrayLayers,
        maxAnisotropy = if (core.anisotropy) core.maxAnisotropy else 1f,
        timerQueries = false,
        blockCompression = core.textureCompressionBC,
        asyncReadback = true,
        texture3D = true,
        maxSamples = Integer.highestOneBit(core.attachmentSamples).takeIf { it > 1 } ?: 0,
    )

    internal val resources = VkResourceFactory(core, framesInFlight)
    internal val resolver = VkResolver(core)

    private val commands = VkCommandList(core, this)
    private val frames = VkFrameLoop(
        core,
        if (window != NULL) VkSwapchain(core, window, vsync, framesInFlight) else null,
        framesInFlight,
        resources.uploads,
        ::onFrameSlotReady,
    ).also {
        commands.attach(it)
        resources.uploads.attach(it, commands)
    }
    internal val readbacks = VkReadbackPool(core, resources.allocator, frames) {
        commands.requireNoPass("Reading a readback of the open frame")
    }

    var vsync: Boolean
        get() = frames.swapchain?.vsync ?: false
        set(value) { frames.swapchain?.vsync = value }

    val presents: Boolean get() = frames.swapchain != null

    /** 0x0 before the first frame, offscreen, or while minimized. */
    val backbufferWidth: Int get() = frames.swapchain?.width ?: 0
    val backbufferHeight: Int get() = frames.swapchain?.height ?: 0

    val swapchainGeneration: Int get() = frames.swapchain?.generation ?: 0

    val frameCount: Long get() = frames.ring.frameCount

    val validation: Boolean get() = core.validation

    /** Uploads outside a frame, uploads inside a pass and [readPixels] each add one; a frame's own fence does not. */
    val queueWaits: Long get() = core.queueWaits

    private fun onFrameSlotReady(slot: Int) {
        resources.frames.beginFrame(slot)
    }
    private val renderPasses = HashMap<List<Any>, VkRenderPass>()
    private val pipelines = ArrayList<VkRhiPipeline>()

    override fun beginFrame() = frames.beginFrame()

    override fun endFrame() = frames.endFrame()

    override fun createBuffer(desc: BufferDesc): RhiBuffer = resources.createBuffer(desc)

    override fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: FloatArray): RhiBuffer =
        resources.createBuffer(usage, update, data)

    override fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: IntArray): RhiBuffer =
        resources.createBuffer(usage, update, data)

    override fun createVertexLayout(desc: VertexLayoutDesc): RhiVertexLayout = resources.createVertexLayout(desc)

    override fun createVertexInput(layout: RhiVertexLayout, vertexBuffers: List<RhiBuffer>, indexBuffer: RhiBuffer?): RhiVertexInput =
        resources.createVertexInput(layout, vertexBuffers, indexBuffer)

    override fun createTexture(desc: TextureDesc): RhiTexture {
        caps.requireSupported(desc)
        return resources.createTexture(desc)
    }

    override fun createShader(desc: ShaderDesc): RhiShader = resources.createShader(desc)

    override fun createTimer(): RhiTimer = NoVkTimer

    override fun createPipeline(desc: PipelineDesc): RhiPipeline = VkRhiPipeline(desc).also { p ->
        p.destroy = { b -> core.destroyLater { vkDestroyPipeline(core.device, b.handle, null) } }
        pipelines += p
    }

    override fun createRenderTarget(desc: RenderTargetDesc): RhiRenderTarget = resources.createRenderTarget(desc)

    internal fun renderPass(target: VkRhiRenderTarget, clearColor: Boolean, clearDepth: Boolean): VkRenderPass {
        val colors = target.colors.map { it.format }.toIntArray()
        val depth = target.depth?.format
        return renderPasses.getOrPut(listOf(colors.toList(), depth ?: -1, clearColor, clearDepth, target.samples)) {
            val attachments = VkPassAttachments(colors, depth, target.samples)
            val handle = VkPipelineBuilder.renderPass(core, attachments, clearColor, clearDepth)
            VkRenderPass(handle, colors.size, target.samples, topFirst = false)
        }
    }

    internal fun backbufferRenderPass(format: Int, clear: Boolean, initialLayout: Int): VkRenderPass =
        renderPasses.getOrPut(listOf("backbuffer", format, clear, if (clear) VK_IMAGE_LAYOUT_UNDEFINED else initialLayout)) {
            val handle = VkPipelineBuilder.backbufferPass(core, format, clear, initialLayout)
            VkRenderPass(handle, colors = 1, VK_SAMPLE_COUNT_1_BIT, topFirst = true)
        }

    /** Bottom row first like GL, so readback matches the OpenGL backend byte for byte. */
    override fun readPixels(target: RhiRenderTarget?, attachment: Int, rect: IntRect, format: PixelFormat, out: ByteBuffer) {
        require(out.remaining() >= rect.width * rect.height * format.readbackBytes) {
            "Readback of $rect as $format overflows the buffer"
        }
        commands.requireNoPass("readPixels")
        val source = readSource(target, attachment, format)
        source.requireContains(rect)
        frames.flushAndWait()
        val bytes = source.bytes(rect).toLong()
        resources.allocator.buffer(bytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT, MemoryKind.READBACK).use { staging ->
            core.oneShot { cmd -> source.copy(cmd, rect, staging) }
            source.unpack(staging, rect, out)
        }
    }

    override fun readPixelsAsync(
        target: RhiRenderTarget?, attachment: Int, rect: IntRect, format: PixelFormat,
    ): RhiReadback {
        commands.requireNoPass("readPixelsAsync")
        return readbacks.start(readSource(target, attachment, format), rect)
    }

    private fun readSource(target: RhiRenderTarget?, attachment: Int, format: PixelFormat): ReadSource {
        require(!format.isDepth) { "readPixels reads color attachments" }
        if (target == null) return backbufferSource(format)
        val texture = target.colorTexture(attachment) as VkRhiTexture
        val stored = texture.desc.format
        val halves = stored == PixelFormat.RGBA16F
        require(halves == (format == PixelFormat.RGBA16F)) { "Cannot read a $stored attachment as $format" }
        val layout = ReadLayout(VkTranslate.imageTexelSize(stored), format.readbackBytes, halves = halves)
        return ReadSource(
            texture.image, texture.aspect, target.width, target.height, texture.sampledLayout, layout,
        )
    }

    private fun backbufferSource(format: PixelFormat): ReadSource {
        val chain = checkNotNull(frames.swapchain) { "An offscreen Vulkan device has no back buffer to read" }
        check(frames.backbuffer >= 0 && frames.backbufferLayout == PRESENT_LAYOUT) {
            "Read the back buffer after drawing to it and before endFrame"
        }
        check(chain.readable) { "This surface's swapchain images cannot be read back" }
        val bgra = chain.format == VK_FORMAT_B8G8R8A8_UNORM || chain.format == VK_FORMAT_B8G8R8A8_SRGB
        val layout = ReadLayout(BACKBUFFER_TEXEL, format.readbackBytes, topFirst = true, swapRedBlue = bgra)
        return ReadSource(
            chain.images[frames.backbuffer], VK_IMAGE_ASPECT_COLOR_BIT, chain.width, chain.height,
            PRESENT_LAYOUT, layout,
        )
    }

    override fun commandList(): RhiCommandList = commands

    override fun close() {
        frames.close()
        readbacks.close()
        core.closeLive()
        pipelines.forEach { it.close() }
        renderPasses.values.forEach { vkDestroyRenderPass(core.device, it.handle, null) }
        resolver.close()
        commands.destroy()
        resources.close()
        if (RhiContext.device === this) RhiContext.device = null
        core.close()
    }

    private object NoVkTimer : RhiTimer {
        override val latestNs: Long = -1
        override fun close() {}
    }

    companion object {
        const val BACKEND = "Vulkan 1.1"
        private const val BACKBUFFER_TEXEL = 4

        /** [window]: a GLFW no-API window, or 0 for offscreen. Throws when Vulkan is unavailable. */
        fun create(
            window: Long = NULL,
            vsync: Boolean = true,
            framesInFlight: Int = DEFAULT_FRAMES_IN_FLIGHT,
            validation: Boolean = VkCore.validationRequested(),
        ): VulkanDevice {
            val core = VkCore.create(window, validation)
            return try {
                VulkanDevice(core, window, vsync, framesInFlight).also { RhiContext.device = it }
            } catch (e: Throwable) {
                runCatching { core.close() }
                throw e
            }
        }

        val validationErrors: Int get() = VkCore.validationErrors.get()
    }
}
