package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.BlockCompression
import com.pafoid.skate.engine.render.rhi.BufferDesc
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import org.joml.Vector2fc
import org.lwjgl.system.MemoryStack.stackPush
import org.lwjgl.system.MemoryUtil
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VkBufferCopy
import org.lwjgl.vulkan.VkBufferImageCopy
import org.lwjgl.vulkan.VkCommandBuffer
import org.lwjgl.vulkan.VkFormatProperties
import org.lwjgl.vulkan.VkFramebufferCreateInfo
import org.lwjgl.vulkan.VkImageBlit
import org.lwjgl.vulkan.VkImageCreateInfo
import org.lwjgl.vulkan.VkImageMemoryBarrier
import org.lwjgl.vulkan.VkImageViewCreateInfo
import java.lang.ref.Reference
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Uploads go through host staging buffers and one-shot copies, so they belong at load time or between frames: a
 * one-shot runs before the commands already recorded in an open frame, and waits for the queue. Region uploads between
 * the passes of a frame are recorded into it instead ([uploads]).
 */
internal class VkResourceFactory(val core: VkCore, framesInFlight: Int = 1) : AutoCloseable {
    val allocator = VkAllocator(core)
    val samplers = VkSamplerCache(core)
    val layouts = DescriptorLayoutCache(core)
    val frames = VkFrameResources(core, allocator, framesInFlight)
    val uploads = VkRegionUploads(core, frames)
    private val blitFilters = HashMap<Int, Int>()

    val dummyFloatVertex: VkAllocBuffer = allocator.buffer(16, VK_BUFFER_USAGE_VERTEX_BUFFER_BIT, MemoryKind.HOST).also {
        MemoryUtil.memByteBuffer(it.address, 16).order(ByteOrder.nativeOrder()).putFloat(0f).putFloat(0f).putFloat(0f).putFloat(1f)
    }
    val dummyIntVertex: VkAllocBuffer = allocator.buffer(16, VK_BUFFER_USAGE_VERTEX_BUFFER_BIT, MemoryKind.HOST).also {
        MemoryUtil.memSet(it.address, 0, 16)
    }
    /** Indexed by `dim.ordinal * 2 + depth` (no key allocation per lookup). */
    private val dummies = arrayOfNulls<VkRhiTexture>(SpirvReflection.ImageDim.entries.size * 2)

    fun createBuffer(desc: BufferDesc): RhiBuffer = VkRhiBuffer(this, desc.usage, desc.update, desc.size)

    fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: FloatArray): RhiBuffer =
        VkRhiBuffer(this, usage, update, maxOf(data.size * 4L, 4L)).also { if (data.isNotEmpty()) it.update(0, data) }

    fun createBuffer(usage: BufferUsage, update: BufferUpdate, data: IntArray): RhiBuffer =
        VkRhiBuffer(this, usage, update, maxOf(data.size * 4L, 4L)).also { it.replace(data) }

    fun createVertexLayout(desc: VertexLayoutDesc): RhiVertexLayout = VkRhiVertexLayout(desc)

    fun createVertexInput(layout: RhiVertexLayout, vertexBuffers: List<RhiBuffer>, indexBuffer: RhiBuffer?): RhiVertexInput =
        VkRhiVertexInput(layout as VkRhiVertexLayout, vertexBuffers.map { it as VkRhiBuffer }, indexBuffer as VkRhiBuffer?)

    fun createTexture(desc: TextureDesc): RhiTexture = VkRhiTexture(this, desc)

    fun createRenderTarget(desc: RenderTargetDesc): RhiRenderTarget = VkRhiRenderTarget(this, desc)

    fun createShader(desc: ShaderDesc) = VkRhiShader(core, layouts, desc)

    /** Opaque black (GL's unbound result), or far depth. */
    fun dummyFor(d: SpirvReflection.Descriptor): VkRhiTexture {
        val dim = checkNotNull(d.dim) { "'${d.name}' is not an image" }
        val index = dim.ordinal * 2 + if (d.depth) 1 else 0
        return dummies[index] ?: createDummy(d, dim).also { dummies[index] = it }
    }

    private fun createDummy(d: SpirvReflection.Descriptor, dim: SpirvReflection.ImageDim): VkRhiTexture {
        val type = when (dim) {
            SpirvReflection.ImageDim.D2 -> TextureType.TEXTURE_2D
            SpirvReflection.ImageDim.D2_ARRAY -> TextureType.TEXTURE_2D_ARRAY
            SpirvReflection.ImageDim.CUBE -> TextureType.CUBE
            SpirvReflection.ImageDim.D3 -> TextureType.TEXTURE_3D
        }
        val layers = if (type == TextureType.CUBE) 6 else 1
        val format = if (d.depth) PixelFormat.DEPTH32F else PixelFormat.RGBA8
        val sampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.CLAMP_TO_EDGE, compare = if (d.depth) CompareFunc.LESS_EQUAL else null)
        return VkRhiTexture(this, TextureDesc(type, format, 1, 1, layers, sampler = sampler), attachment = d.depth).also { t ->
            val texel = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN)
            if (d.depth) texel.putFloat(1f) else texel.put(0).put(0).put(0).put(-1)
            texel.flip()
            for (layer in 0 until layers) t.upload(0, layer, texel.duplicate())
        }
    }

    fun blitFilter(format: Int): Int = blitFilters.getOrPut(format) {
        stackPush().use { s ->
            val props = VkFormatProperties.malloc(s)
            vkGetPhysicalDeviceFormatProperties(core.physical, format, props)
            val features = props.optimalTilingFeatures()
            check(features and VK_FORMAT_FEATURE_BLIT_SRC_BIT != 0 && features and VK_FORMAT_FEATURE_BLIT_DST_BIT != 0) {
                "Format $format cannot be blitted: no mip generation"
            }
            if (features and VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT != 0) VK_FILTER_LINEAR else VK_FILTER_NEAREST
        }
    }

    fun staging(bytes: ByteBuffer): VkAllocBuffer {
        val n = bytes.remaining()
        val b = allocator.buffer(n.toLong(), VK_BUFFER_USAGE_TRANSFER_SRC_BIT, MemoryKind.HOST)
        MemoryUtil.memCopy(MemoryUtil.memAddress(bytes), b.address, n.toLong())
        Reference.reachabilityFence(bytes)
        return b
    }

    override fun close() {
        dummies.forEach { it?.close() }
        dummies.fill(null)
        dummyFloatVertex.close()
        dummyIntVertex.close()
        frames.close()
        layouts.close()
        samplers.close()
        allocator.close()
    }
}

/**
 * Uniform: a CPU copy, snapshotted into the frame's uniform ring by each draw. Dynamic/stream: a CPU shadow, versioned
 * per write and pushed into the frame's vertex ring by the first draw after a write, so writes never race the GPU.
 */
internal class VkRhiBuffer(
    private val factory: VkResourceFactory,
    override val usage: BufferUsage,
    override val update: BufferUpdate,
    size: Long,
) : RhiBuffer {
    override var size: Long = size
        private set

    private val mode = when {
        usage == BufferUsage.UNIFORM -> Mode.UNIFORM
        update == BufferUpdate.STATIC -> Mode.DEVICE
        else -> Mode.VERSIONED
    }

    private enum class Mode { UNIFORM, DEVICE, VERSIONED }

    var contents: ByteBuffer = ByteBuffer.allocate(if (mode == Mode.UNIFORM) size.toInt().coerceAtLeast(16) else 0).order(ByteOrder.LITTLE_ENDIAN)
        private set

    private var device: VkAllocBuffer? = if (mode == Mode.DEVICE) deviceBuffer(size) else null
    private var shadow: ByteBuffer? = if (mode == Mode.VERSIONED) MemoryUtil.memCalloc(size.toInt().coerceAtLeast(16)) else null
    private val versions = BufferVersions()

    init {
        factory.core.track(this)
    }

    val versionPushes: Int get() = versions.pushes

    private fun deviceBuffer(size: Long) = factory.allocator.buffer(
        size,
        VK_BUFFER_USAGE_TRANSFER_DST_BIT or if (usage == BufferUsage.INDEX) VK_BUFFER_USAGE_INDEX_BUFFER_BIT else VK_BUFFER_USAGE_VERTEX_BUFFER_BIT,
        MemoryKind.DEVICE,
    )

    private fun deviceMemory(): VkAllocBuffer = checkNotNull(device) { "the device buffer is closed" }

    private fun shadowMemory(): ByteBuffer = checkNotNull(shadow) { "the versioned buffer is closed" }

    val boundBuffer: Long get() = if (mode == Mode.DEVICE) deviceMemory().buffer else versions.buffer
    val boundOffset: Long get() = if (mode == Mode.DEVICE) 0L else versions.offset

    fun resolve(frames: VkFrameResources) {
        when (mode) {
            Mode.DEVICE -> {}
            Mode.VERSIONED -> versions.resolve(frames.serial) { size ->
                val offset = frames.pushVertexData(shadowMemory(), size)
                versions.record(frames.serial, frames.lastVertexBuffer, offset)
            }
            Mode.UNIFORM -> error("Uniform buffers are bound through descriptors")
        }
    }

    private fun write(offset: Long, src: ByteBuffer) {
        val n = src.remaining()
        require(offset + n <= size) { "Write of $n bytes at $offset overflows a $size-byte buffer" }
        when (mode) {
            Mode.UNIFORM -> contents.duplicate().order(ByteOrder.LITTLE_ENDIAN).position(offset.toInt()).let { (it as ByteBuffer).put(src.duplicate()) }
            Mode.VERSIONED -> {
                val target = MemoryUtil.memAddress(shadowMemory()) + offset
                MemoryUtil.memCopy(MemoryUtil.memAddress(src), target, n.toLong())
                Reference.reachabilityFence(src)
                versions.written(offset, n.toLong())
            }
            Mode.DEVICE -> {
                val staging = factory.staging(src)
                try {
                    factory.core.oneShot { cmd ->
                        stackPush().use { s ->
                            val region = VkBufferCopy.calloc(1, s)
                            region[0].srcOffset(0).dstOffset(offset).size(n.toLong())
                            vkCmdCopyBuffer(cmd, staging.buffer, deviceMemory().buffer, region)
                        }
                    }
                } finally {
                    staging.close()
                }
            }
        }
    }

    private inline fun writeVia(offset: Long, n: Int, fill: (ByteBuffer) -> Unit) {
        val b = MemoryUtil.memAlloc(maxOf(n, 1)).order(ByteOrder.nativeOrder())
        try {
            fill(b)
            b.flip()
            write(offset, b)
        } finally {
            MemoryUtil.memFree(b)
        }
    }

    override fun update(offset: Long, data: FloatArray) =
        writeVia(offset, data.size * 4) { it.asFloatBuffer().put(data); it.position(data.size * 4) }

    override fun update(offset: Long, data: FloatBuffer) {
        val n = data.remaining() * 4
        if (data.isDirect) write(offset, MemoryUtil.memByteBuffer(MemoryUtil.memAddress(data), n))
        else writeVia(offset, n) { it.asFloatBuffer().put(data.duplicate()); it.position(n) }
        Reference.reachabilityFence(data)
    }

    override fun update(offset: Long, data: ByteBuffer) {
        if (data.isDirect) write(offset, data) else writeVia(offset, data.remaining()) { it.put(data.duplicate()) }
        Reference.reachabilityFence(data)
    }

    override fun resize(size: Long) {
        this.size = size
        when (mode) {
            Mode.UNIFORM -> contents = ByteBuffer.allocate(size.toInt().coerceAtLeast(16)).order(ByteOrder.LITTLE_ENDIAN)
            Mode.DEVICE -> {
                val old = device
                device = deviceBuffer(size)
                old?.let { factory.core.destroyLaterOrNow { it.close() } }
            }
            Mode.VERSIONED -> {
                shadow?.let { MemoryUtil.memFree(it) }
                shadow = MemoryUtil.memCalloc(size.toInt().coerceAtLeast(16))
                versions.resized()
            }
        }
    }

    override fun replace(data: FloatArray) {
        resize(maxOf(data.size * 4L, 4L))
        if (data.isNotEmpty()) update(0, data)
    }

    override fun replace(data: IntArray) {
        resize(maxOf(data.size * 4L, 4L))
        if (data.isEmpty()) return
        writeVia(0, data.size * 4) { it.asIntBuffer().put(data); it.position(data.size * 4) }
    }

    override fun close() {
        factory.core.untrack(this)
        device?.let { d -> factory.core.destroyLaterOrNow { d.close() } }
        device = null
        shadow?.let { MemoryUtil.memFree(it) }
        shadow = null
    }
}

/**
 * The pushed copy stays valid until the buffer is written again or a new frame starts (its ring slot may be reused);
 * only the bytes written since the last resize are pushed.
 */
class BufferVersions {
    var extent = 0L
        private set
    private var pushedSerial = -1L

    var buffer = 0L
        private set
    var offset = 0L
        private set

    var pushes = 0
        private set

    fun written(offset: Long, length: Long) {
        extent = maxOf(extent, offset + length)
        pushedSerial = -1
    }

    fun resized() {
        extent = 0
        pushedSerial = -1
    }

    inline fun resolve(serial: Long, push: (Long) -> Unit) {
        if (!isCurrent(serial)) push(maxOf(extent, 4L))
    }

    fun isCurrent(serial: Long) = pushedSerial == serial

    fun record(serial: Long, buffer: Long, offset: Long) {
        this.buffer = buffer
        this.offset = offset
        pushedSerial = serial
        pushes++
    }
}

internal class VkRhiVertexLayout(override val desc: VertexLayoutDesc) : RhiVertexLayout {
    override fun close() {}
}

internal class VkRhiVertexInput(
    override val layout: VkRhiVertexLayout,
    val vertexBuffers: List<VkRhiBuffer>,
    val indexBuffer: VkRhiBuffer?,
) : RhiVertexInput {
    override fun close() {}
}

/**
 * Rests in [sampledLayout]; uploads, mip generation, render passes and readback transition away and back. With several
 * [samples] it is an attachment no shader reads, and that layout is the attachment's.
 */
internal class VkRhiTexture(
    private val factory: VkResourceFactory,
    override val desc: TextureDesc,
    attachment: Boolean = false,
    private val samples: Int = VK_SAMPLE_COUNT_1_BIT,
) : RhiTexture {
    private val core = factory.core

    /** A COMPRESSED 2D texture on a device with BC formats: BC3 blocks encoded on the CPU, mips built there. */
    override val isBlockCompressed: Boolean =
        core.textureCompressionBC && desc.format.isCompressed && desc.type == TextureType.TEXTURE_2D && !attachment
    val format = VkTranslate.imageFormat(desc.format, isBlockCompressed)

    /** Level 0 as uploaded (RGBA8), kept to build the compressed mip chain in [generateMips]. */
    private var level0: ByteArray? = null
    val isDepth = desc.format.isDepth
    val aspect = if (isDepth) VK_IMAGE_ASPECT_DEPTH_BIT else VK_IMAGE_ASPECT_COLOR_BIT
    val sampledLayout = restingLayout(isDepth, samples)
    private val allocation: VkAllocImage
    val image: Long
    val view: Long
    private val layerViews = HashMap<Int, Long>()
    var closed = false
        private set

    /** The last submission that holds a recorded region of this texture. */
    var recordedIn = 0L

    override var sampler: SamplerDesc = desc.sampler
        private set

    var vkSampler: Long = factory.samplers.sampler(desc.sampler)
        private set

    override val nativeHandle: Long get() = image

    init {
        allocation = stackPush().use { s ->
            var usage = when {
                samples == VK_SAMPLE_COUNT_1_BIT ->
                    VK_IMAGE_USAGE_SAMPLED_BIT or VK_IMAGE_USAGE_TRANSFER_DST_BIT or VK_IMAGE_USAGE_TRANSFER_SRC_BIT
                isDepth -> 0
                else -> VK_IMAGE_USAGE_TRANSFER_SRC_BIT
            }
            if (attachment || isDepth) usage = usage or if (isDepth) VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT else VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT
            val info = VkImageCreateInfo.calloc(s).`sType$Default`()
                .imageType(imageType(desc.type)).format(format)
                .extent { it.width(desc.width).height(desc.height).depth(desc.depth) }
                .mipLevels(desc.mipLevels).arrayLayers(desc.layers)
                .samples(samples).tiling(VK_IMAGE_TILING_OPTIMAL)
                .usage(usage).sharingMode(VK_SHARING_MODE_EXCLUSIVE).initialLayout(VK_IMAGE_LAYOUT_UNDEFINED)
            if (desc.type == TextureType.CUBE) info.flags(VK_IMAGE_CREATE_CUBE_COMPATIBLE_BIT)
            factory.allocator.image(info)
        }
        image = allocation.image
        view = createView(imageViewType(desc.type), 0, desc.layers, desc.mipLevels)
        core.oneShot { cmd -> transition(cmd, VK_IMAGE_LAYOUT_UNDEFINED, sampledLayout) }
        core.track(this)
    }

    private fun createView(type: Int, baseLayer: Int, layers: Int, levels: Int): Long = stackPush().use { s ->
        val info = VkImageViewCreateInfo.calloc(s).`sType$Default`().image(image).viewType(type).format(format)
            .subresourceRange { it.aspectMask(aspect).baseMipLevel(0).levelCount(levels).baseArrayLayer(baseLayer).layerCount(layers) }
        val p = s.mallocLong(1)
        vk(vkCreateImageView(core.device, info, null, p), "vkCreateImageView")
        p[0]
    }

    fun layerView(layer: Int): Long = if (desc.layers == 1 && desc.type == TextureType.TEXTURE_2D && desc.mipLevels == 1) view
        else layerViews.getOrPut(layer) { createView(VK_IMAGE_VIEW_TYPE_2D, layer, 1, 1) }

    override fun setSampler(sampler: SamplerDesc) {
        if (sampler == this.sampler) return
        this.sampler = sampler
        vkSampler = factory.samplers.sampler(sampler)
    }

    fun transition(cmd: VkCommandBuffer, from: Int, to: Int, baseLevel: Int = 0, levels: Int = desc.mipLevels) = stackPush().use { s ->
        val barrier = VkImageMemoryBarrier.calloc(1, s)
        barrier[0].`sType$Default`().oldLayout(from).newLayout(to)
            .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).image(image)
            .subresourceRange { it.aspectMask(aspect).baseMipLevel(baseLevel).levelCount(levels).baseArrayLayer(0).layerCount(desc.layers) }
            .srcAccessMask(VK_ACCESS_MEMORY_WRITE_BIT).dstAccessMask(VK_ACCESS_MEMORY_READ_BIT or VK_ACCESS_MEMORY_WRITE_BIT)
        vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, null, null, barrier)
    }

    /** Slices of [level]: only a 3D texture has more than one, and halves them with each level. */
    private fun slices(level: Int): Int = maxOf(1, desc.depth shr level)

    /** Three-channel formats are widened to four. */
    private fun imageBytes(data: ByteBuffer): ByteBuffer = when (desc.format) {
        PixelFormat.RGB8, PixelFormat.RGB32F -> {
            val bytes = ByteArray(data.remaining()).also { data.duplicate().get(it) }
            val wide = if (desc.format == PixelFormat.RGB8) VkTranslate.widenToFour(bytes, 1, byteArrayOf(-1))
                else VkTranslate.widenToFour(bytes, 4, ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(1f).array())
            ByteBuffer.allocateDirect(wide.size).put(wide).flip()
        }
        else -> if (data.isDirect) data else ByteBuffer.allocateDirect(data.remaining()).put(data.duplicate()).flip()
    }

    override fun upload(level: Int, layer: Int, data: ByteBuffer?) {
        require(level in 0 until desc.mipLevels && layer in 0 until desc.layers) { "Level $level / layer $layer outside $desc" }
        if (data == null) return
        val w = maxOf(1, desc.width shr level)
        val h = maxOf(1, desc.height shr level)
        val bytes = if (isBlockCompressed) compressedBytes(level, w, h, data) else imageBytes(data)
        val expected = if (isBlockCompressed) BlockCompression.size(w, h) else levelBytes(level)
        require(bytes.remaining() >= expected) { "Upload of level $level needs $expected bytes, got ${bytes.remaining()}" }
        copyToImage(level, layer, w, h, bytes)
        Reference.reachabilityFence(bytes)
        Reference.reachabilityFence(data)
    }

    override fun uploadRegion(x: Int, y: Int, width: Int, height: Int, data: ByteBuffer) {
        require(desc.type == TextureType.TEXTURE_2D && !isBlockCompressed) { "Region uploads need an uncompressed 2D texture: $desc" }
        require(x >= 0 && y >= 0 && x + width <= desc.width && y + height <= desc.height) { "Region $x,$y ${width}x$height outside $desc" }
        if (width <= 0 || height <= 0) return
        val bytes = imageBytes(data)
        val size = width * height * VkTranslate.imageTexelSize(desc.format)
        require(bytes.remaining() >= size) { "A ${width}x$height region needs $size bytes, got ${bytes.remaining()}" }
        if (!factory.uploads.record(this, IntRect(x, y, width, height), bytes, size)) {
            copyToImage(0, 0, width, height, bytes, x, y)
        }
        Reference.reachabilityFence(data)
    }

    private fun levelBytes(level: Int): Int {
        val texels = maxOf(1, desc.width shr level) * maxOf(1, desc.height shr level) * slices(level)
        return texels * VkTranslate.imageTexelSize(desc.format)
    }

    private fun compressedBytes(level: Int, w: Int, h: Int, data: ByteBuffer): ByteBuffer {
        val rgba = ByteArray(w * h * 4).also { data.duplicate().get(it) }
        if (level == 0) level0 = rgba
        val blocks = BlockCompression.encode(rgba, w, h)
        return ByteBuffer.allocateDirect(blocks.size).put(blocks).flip()
    }

    private fun copyToImage(level: Int, layer: Int, w: Int, h: Int, bytes: ByteBuffer, x: Int = 0, y: Int = 0) {
        factory.uploads.settle(this)
        val staging = factory.staging(bytes)
        try {
            core.oneShot { cmd ->
                transition(cmd, sampledLayout, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
                stackPush().use { s ->
                    val region = VkBufferImageCopy.calloc(1, s)
                    region[0].bufferOffset(0)
                        .imageSubresource { it.aspectMask(aspect).mipLevel(level).baseArrayLayer(layer).layerCount(1) }
                        .imageOffset { it.x(x).y(y).z(0) }
                        .imageExtent { it.width(w).height(h).depth(slices(level)) }
                    vkCmdCopyBufferToImage(cmd, staging.buffer, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region)
                }
                transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, sampledLayout)
            }
        } finally {
            staging.close()
        }
    }

    /** Block-compressed images cannot be blitted, so their chain is downsampled and encoded on the CPU. */
    override fun generateMips() {
        if (desc.mipLevels <= 1) return
        if (isBlockCompressed) return generateCompressedMips()
        require(!isDepth) { "No mip generation for depth textures" }
        factory.uploads.settle(this)
        val filter = factory.blitFilter(format)
        core.oneShot { cmd ->
            transition(cmd, sampledLayout, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
            stackPush().use { s ->
                for (level in 1 until desc.mipLevels) {
                    transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, level - 1, 1)
                    val blit = VkImageBlit.calloc(1, s)
                    blit[0].srcSubresource { it.aspectMask(aspect).mipLevel(level - 1).baseArrayLayer(0).layerCount(desc.layers) }
                    blit[0].srcOffsets(1).set(
                        maxOf(1, desc.width shr (level - 1)), maxOf(1, desc.height shr (level - 1)), slices(level - 1),
                    )
                    blit[0].dstSubresource { it.aspectMask(aspect).mipLevel(level).baseArrayLayer(0).layerCount(desc.layers) }
                    blit[0].dstOffsets(1).set(
                        maxOf(1, desc.width shr level), maxOf(1, desc.height shr level), slices(level),
                    )
                    vkCmdBlitImage(cmd, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, blit, filter)
                }
                transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, sampledLayout, 0, desc.mipLevels - 1)
                transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, sampledLayout, desc.mipLevels - 1, 1)
            }
        }
    }

    private fun generateCompressedMips() {
        var rgba = level0 ?: return
        var w = desc.width
        var h = desc.height
        for (level in 1 until desc.mipLevels) {
            rgba = BlockCompression.downsample(rgba, w, h, desc.format.isSrgb)
            w = maxOf(1, w / 2)
            h = maxOf(1, h / 2)
            val blocks = BlockCompression.encode(rgba, w, h)
            copyToImage(level, 0, w, h, ByteBuffer.allocateDirect(blocks.size).put(blocks).flip())
        }
    }

    /** Rows top-down, slice after slice; BC3 blocks when compressed. */
    fun read(level: Int, layer: Int): ByteArray {
        factory.uploads.settle(this)
        val w = maxOf(1, desc.width shr level)
        val h = maxOf(1, desc.height shr level)
        val n = if (isBlockCompressed) BlockCompression.size(w, h) else levelBytes(level)
        val staging = factory.allocator.buffer(n.toLong(), VK_BUFFER_USAGE_TRANSFER_DST_BIT, MemoryKind.HOST)
        try {
            core.oneShot { cmd ->
                transition(cmd, sampledLayout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)
                stackPush().use { s ->
                    val region = VkBufferImageCopy.calloc(1, s)
                    region[0].imageSubresource { it.aspectMask(aspect).mipLevel(level).baseArrayLayer(layer).layerCount(1) }
                        .imageExtent { it.set(w, h, slices(level)) }
                    vkCmdCopyImageToBuffer(cmd, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, staging.buffer, region)
                }
                transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, sampledLayout)
            }
            return ByteArray(n).also { MemoryUtil.memByteBuffer(staging.address, n).get(it) }
        } finally {
            staging.close()
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        core.untrack(this)
        val views = layerViews.values.toList() + view
        layerViews.clear()
        core.destroyLaterOrNow {
            views.forEach { vkDestroyImageView(core.device, it, null) }
            allocation.close()
        }
    }
}

internal fun restingLayout(isDepth: Boolean, samples: Int) = when {
    samples > VK_SAMPLE_COUNT_1_BIT && isDepth -> VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL
    samples > VK_SAMPLE_COUNT_1_BIT -> VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL
    isDepth -> VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL
    else -> VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL
}

private fun imageViewType(type: TextureType) = when (type) {
    TextureType.TEXTURE_2D -> VK_IMAGE_VIEW_TYPE_2D
    TextureType.TEXTURE_2D_ARRAY -> VK_IMAGE_VIEW_TYPE_2D_ARRAY
    TextureType.CUBE -> VK_IMAGE_VIEW_TYPE_CUBE
    TextureType.TEXTURE_3D -> VK_IMAGE_VIEW_TYPE_3D
}

private fun imageType(type: TextureType) =
    if (type == TextureType.TEXTURE_3D) VK_IMAGE_TYPE_3D else VK_IMAGE_TYPE_2D

internal class VkRhiRenderTarget(private val factory: VkResourceFactory, desc: RenderTargetDesc) : RhiRenderTarget {
    private val core = factory.core
    override var desc: RenderTargetDesc = desc
        private set
    override val width: Int get() = desc.width
    override val height: Int get() = desc.height
    val samples: Int =
        if (desc.multisampled) {
            VkTranslate.sampleCount(desc.msaaSamples, core.attachmentSamples)
        } else {
            VK_SAMPLE_COUNT_1_BIT
        }
    override val depthSample: Vector2fc = VkTranslate.firstSample(samples)

    var colors: List<VkRhiTexture> = emptyList()
        private set
    var depth: VkRhiTexture? = null
        private set
    private val framebuffers = HashMap<Pair<Long, Int>, Long>()
    private val resolveFramebuffers = HashMap<VkRhiTexture, Long>()

    init {
        allocate()
        core.track(this)
    }

    private fun allocate() {
        colors = desc.colors.indices.map { VkRhiTexture(factory, desc.colorTexture(it), attachment = true, samples) }
        depth = desc.depthTexture()?.let { VkRhiTexture(factory, it, attachment = true, samples) }
    }

    override fun colorTexture(index: Int): RhiTexture {
        check(!desc.multisampled) { "A multisampled target has no textures: blit it into a single-sampled one" }
        return colors[index]
    }

    fun attaches(texture: VkRhiTexture): Boolean {
        if (texture === depth) return true
        for (i in colors.indices) if (colors[i] === texture) return true
        return false
    }
    override fun depthTexture(): RhiTexture? = depth.takeIf { !desc.multisampled }

    fun framebuffer(renderPass: Long, layer: Int): Long = framebuffers.getOrPut(renderPass to layer) {
        val views = colors.map { it.layerView(layer) } + listOfNotNull(depth?.layerView(layer))
        createFramebuffer(core, desc, renderPass, views)
    }

    /** This target's depth with [to], which its samples resolve into. */
    fun resolveFramebuffer(renderPass: Long, to: VkRhiTexture): Long = resolveFramebuffers[to] ?: run {
        val stale = resolveFramebuffers.filterKeys { it.closed }
        resolveFramebuffers -= stale.keys
        destroyFramebuffers(stale.values.toList())
        val from = checkNotNull(depth) { "no depth to resolve" }
        val views = listOf(from.view, to.layerView(0))
        createFramebuffer(core, desc, renderPass, views).also { resolveFramebuffers[to] = it }
    }

    private fun destroyFramebuffers(handles: List<Long>) =
        core.destroyLaterOrNow { handles.forEach { vkDestroyFramebuffer(core.device, it, null) } }

    private fun release() {
        destroyFramebuffers(framebuffers.values + resolveFramebuffers.values)
        framebuffers.clear()
        resolveFramebuffers.clear()
        colors.forEach { it.close() }
        depth?.close()
    }

    override fun resize(width: Int, height: Int) {
        if (width == desc.width && height == desc.height) return
        release()
        desc = desc.copy(width = width, height = height)
        allocate()
    }

    override fun close() {
        core.untrack(this)
        release()
    }
}

private fun createFramebuffer(core: VkCore, target: RenderTargetDesc, renderPass: Long, views: List<Long>): Long =
    stackPush().use { s ->
        val attachments = s.mallocLong(views.size)
        views.forEachIndexed { i, view -> attachments.put(i, view) }
        val info = VkFramebufferCreateInfo.calloc(s).`sType$Default`()
            .renderPass(renderPass).pAttachments(attachments)
            .width(target.width).height(target.height).layers(1)
        val p = s.mallocLong(1)
        vk(vkCreateFramebuffer(core.device, info, null, p), "vkCreateFramebuffer")
        p[0]
    }
