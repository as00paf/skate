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
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiShader
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiTimer
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import org.lwjgl.system.MemoryStack.stackPush
import org.lwjgl.system.MemoryUtil.NULL
import org.lwjgl.system.MemoryUtil
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VkBufferImageCopy
import org.lwjgl.vulkan.VkCommandBuffer
import org.lwjgl.vulkan.VkImageMemoryBarrier
import java.nio.ByteBuffer

/**
 * Opt-in only ([RhiBackend]): the editor always uses OpenGL. A window must be created with
 * `GLFW_CLIENT_API = GLFW_NO_API`; without one the device renders offscreen only.
 */
class VulkanDevice private constructor(
    private val core: VkCore,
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
    )

    internal val resources = VkResourceFactory(core, framesInFlight)

    private val commands = VkCommandList(core, this, framesInFlight)
    private val frames = VkFrameLoop(
        core,
        if (window != NULL) VkSwapchain(core, window, vsync, framesInFlight) else null,
        framesInFlight,
        ::onFrameSlotReady,
    ).also { commands.attach(it) }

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

    private fun onFrameSlotReady(slot: Int) {
        resources.frames.beginFrame(slot)
    }
    private val renderPasses = HashMap<List<Any>, Long>()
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
        caps.requireBlocks(desc)
        return resources.createTexture(desc)
    }

    override fun createShader(desc: ShaderDesc): RhiShader = resources.createShader(desc)

    override fun createTimer(): RhiTimer = NoVkTimer

    override fun createPipeline(desc: PipelineDesc): RhiPipeline = VkRhiPipeline(desc).also { p ->
        // Once the GPU is done with it (VUID-vkDestroyPipeline-pipeline-00765)
        p.destroy = { b -> core.destroyLater { vkDestroyPipeline(core.device, b.handle, null) } }
        pipelines += p
    }

    override fun createRenderTarget(desc: RenderTargetDesc): RhiRenderTarget = resources.createRenderTarget(desc)

    internal fun renderPass(target: VkRhiRenderTarget, clearColor: Boolean, clearDepth: Boolean): Long {
        val colors = target.colors.map { it.format }.toIntArray()
        val depth = target.depth?.format
        return renderPasses.getOrPut(listOf(colors.toList(), depth ?: -1, clearColor, clearDepth)) {
            VkPipelineBuilder.renderPass(core, colors, depth, clearColor, clearDepth)
        }
    }

    internal fun backbufferRenderPass(format: Int, clear: Boolean, initialLayout: Int): Long =
        renderPasses.getOrPut(listOf("backbuffer", format, clear, if (clear) VK_IMAGE_LAYOUT_UNDEFINED else initialLayout)) {
            VkPipelineBuilder.backbufferPass(core, format, clear, initialLayout)
        }

    internal fun buildPipeline(p: VkRhiPipeline, compiled: VkRhiShader.Compiled, input: VkRhiVertexInput, renderPass: Long, colors: Int, topFirst: Boolean) =
        VkPipelineBuilder.build(core, p, compiled, input, renderPass, colors, topFirst)

    /** Bottom row first like GL, so readback matches the OpenGL backend byte for byte. */
    override fun readPixels(target: RhiRenderTarget?, attachment: Int, rect: IntRect, format: PixelFormat, out: ByteBuffer) {
        frames.flushAndWait()
        val t = target as VkRhiRenderTarget?
        val image: Long
        val aspect: Int
        val texel: Int
        val height: Int
        val restLayout: Int
        var swapRedBlue = false
        val topFirst = t == null
        if (t != null) {
            val tex = t.colors[attachment]
            image = tex.image
            aspect = tex.aspect
            texel = VkTranslate.imageTexelSize(tex.desc.format)
            height = t.height
            restLayout = tex.sampledLayout
        } else {
            val sc = checkNotNull(frames.swapchain) { "An offscreen Vulkan device has no back buffer to read" }
            check(frames.backbuffer >= 0 && frames.backbufferLayout == PRESENT_LAYOUT) {
                "Read the back buffer after drawing to it and before endFrame"
            }
            check(sc.readable) { "This surface's swapchain images cannot be read back" }
            image = sc.images[frames.backbuffer]
            aspect = VK_IMAGE_ASPECT_COLOR_BIT
            texel = 4
            height = sc.height
            restLayout = PRESENT_LAYOUT
            swapRedBlue = sc.format == VK_FORMAT_B8G8R8A8_UNORM || sc.format == VK_FORMAT_B8G8R8A8_SRGB
        }
        val rowBytes = rect.width * texel
        val staging = core.hostBuffer(rowBytes.toLong() * rect.height, VK_BUFFER_USAGE_TRANSFER_DST_BIT)
        try {
            core.oneShot { cmd ->
                stackPush().use { s ->
                    imageBarrier(cmd, image, aspect, restLayout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)
                    val region = VkBufferImageCopy.calloc(1, s)
                    region[0].imageSubresource { it.aspectMask(aspect).mipLevel(0).baseArrayLayer(0).layerCount(1) }
                        .imageOffset { val o = VkOrientation.rectOffset(rect.x, rect.y, rect.height, height, topFirst); it.set(o[0], o[1], 0) }
                        .imageExtent { it.set(rect.width, rect.height, 1) }
                    vkCmdCopyImageToBuffer(cmd, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, staging.buffer, region)
                    imageBarrier(cmd, image, aspect, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, restLayout)
                }
            }
            val src = MemoryUtil.memByteBuffer(staging.address, rowBytes * rect.height)
            val outTexel = format.bytesPerPixel
            val base = out.position()
            for (row in 0 until rect.height) {
                val srcRow = VkOrientation.readRow(row, rect.height, topFirst)
                for (x in 0 until rect.width) for (b in 0 until outTexel) {
                    val from = if (swapRedBlue && b < 3) 2 - b else b
                    out.put(base + (row * rect.width + x) * outTexel + b, src.get(srcRow * rowBytes + x * texel + from))
                }
            }
        } finally {
            staging.close()
        }
    }

    private fun imageBarrier(cmd: VkCommandBuffer, image: Long, aspect: Int, from: Int, to: Int) = stackPush().use { s ->
        val barrier = VkImageMemoryBarrier.calloc(1, s)
        barrier[0].`sType$Default`().oldLayout(from).newLayout(to)
            .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).image(image)
            .subresourceRange { it.aspectMask(aspect).baseMipLevel(0).levelCount(1).baseArrayLayer(0).layerCount(1) }
            .srcAccessMask(VK_ACCESS_MEMORY_WRITE_BIT).dstAccessMask(VK_ACCESS_MEMORY_READ_BIT or VK_ACCESS_MEMORY_WRITE_BIT)
        vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, null, null, barrier)
    }

    override fun commandList(): RhiCommandList = commands

    override fun close() {
        frames.close()
        // What the engine left open is the device's to free (VUID-vkDestroyDevice-device-05137)
        core.closeLive()
        pipelines.forEach { it.close() }
        renderPasses.values.forEach { vkDestroyRenderPass(core.device, it, null) }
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

        fun validationLayerInstalled(): Boolean = VkCore.validationLayerInstalled()
    }
}

/** Only the Vulkan tests honour it so far; the editor and game windows use OpenGL. */
object RhiBackend {
    const val OPENGL = "opengl"
    const val VULKAN = "vulkan"

    fun selected(property: String? = System.getProperty("skate.rhi"), env: String? = System.getenv("SKATE_RHI")): String =
        (property ?: env)?.trim()?.lowercase()?.takeIf { it == VULKAN } ?: OPENGL
}
