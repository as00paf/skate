package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.BlendState
import com.pafoid.skate.engine.render.rhi.BlitMask
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PipelineDesc
import com.pafoid.skate.engine.render.rhi.PipelineState
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiPipeline
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiTimer
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.ShaderParams
import com.pafoid.skate.engine.render.rhi.Topology
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryStack.stackPush
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VkAttachmentDescription
import org.lwjgl.vulkan.VkAttachmentReference
import org.lwjgl.vulkan.VkClearValue
import org.lwjgl.vulkan.VkCommandBuffer
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo
import org.lwjgl.vulkan.VkImageBlit
import org.lwjgl.vulkan.VkImageCopy
import org.lwjgl.vulkan.VkPipelineColorBlendAttachmentState
import org.lwjgl.vulkan.VkPipelineColorBlendStateCreateInfo
import org.lwjgl.vulkan.VkPipelineDepthStencilStateCreateInfo
import org.lwjgl.vulkan.VkPipelineDynamicStateCreateInfo
import org.lwjgl.vulkan.VkPipelineInputAssemblyStateCreateInfo
import org.lwjgl.vulkan.VkPipelineMultisampleStateCreateInfo
import org.lwjgl.vulkan.VkPipelineRasterizationStateCreateInfo
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo
import org.lwjgl.vulkan.VkPipelineVertexInputStateCreateInfo
import org.lwjgl.vulkan.VkPipelineViewportDepthClipControlCreateInfoEXT
import org.lwjgl.vulkan.VkPipelineViewportStateCreateInfo
import org.lwjgl.vulkan.VkRect2D
import org.lwjgl.vulkan.VkRenderPassBeginInfo
import org.lwjgl.vulkan.VkRenderPassCreateInfo
import org.lwjgl.vulkan.VkSubpassDependency
import org.lwjgl.vulkan.VkSubpassDescription
import org.lwjgl.vulkan.VkVertexInputAttributeDescription
import org.lwjgl.vulkan.VkVertexInputBindingDescription
import org.lwjgl.vulkan.VkViewport

/** Vulkan pipelines are built per render pass on first draw: the attachment formats come from the pass. */
internal class VkRhiPipeline(override val desc: PipelineDesc) : RhiPipeline {
    class Built(val handle: Long, val dummyInputs: BooleanArray) {
        var dummyBuffers: LongArray? = null
    }
    val built = HashMap<Long, Built>()
    var destroy: (Built) -> Unit = {}

    override fun close() {
        built.values.forEach(destroy)
        built.clear()
    }
}

/** The formats and sample count of a pass over a render target. */
internal class VkPassAttachments(val colors: IntArray, val depth: Int?, val samples: Int)

/** [topFirst]: the pass draws to the back buffer ([VkOrientation]). */
internal class VkRenderPass(val handle: Long, val colors: Int, val samples: Int, val topFirst: Boolean)

/**
 * GL-style immediate state (textures per unit, uniform buffers per slot, named parameters) is resolved into one
 * descriptor set per draw. A null target is the swapchain's back buffer.
 */
internal class VkCommandList(
    private val core: VkCore,
    private val device: VulkanDevice,
) : RhiCommandList {
    private lateinit var frames: VkFrameLoop
    private var cmd: VkCommandBuffer? = null

    private val frameResources get() = device.resources.frames

    fun attach(frames: VkFrameLoop) {
        this.frames = frames
    }

    private val dummyFor: (SpirvReflection.Descriptor) -> VkRhiTexture by lazy { device.resources::dummyFor }

    private var target: VkRhiRenderTarget? = null
    private var renderPass: VkRenderPass? = null
    var inPass = false
        private set

    private var passLayer = 0
    private var passViewport: IntRect? = null
    private var passWidth = 0
    private var passHeight = 0
    private var passBackbuffer = false

    /** No image (minimized window, offscreen device): the pass's draws are dropped. */
    private var discarding = false
    private var pipeline: VkRhiPipeline? = null
    private var boundPipeline = VK_NULL_HANDLE
    private var input: VkRhiVertexInput? = null
    private val textures = arrayOfNulls<VkRhiTexture>(32)
    private val uniformBuffers = arrayOfNulls<VkRhiBuffer>(16)
    private val uniformOffsets = LongArray(16)
    private var scissor: IntRect? = null
    private val depthRegion = IntArray(6)
    private val blitClip = IntArray(8)

    private fun passCommands(): VkCommandBuffer = checkNotNull(cmd) { "no command buffer: no pass has begun" }

    private fun swapchain(): VkSwapchain = checkNotNull(frames.swapchain) { "a back buffer without a swapchain" }

    fun requireNoPass(what: String) = check(!inPass) { "$what inside a pass" }

    override fun beginPass(target: RhiRenderTarget?, layer: Int, clear: ClearValues?, viewport: IntRect?) {
        check(!inPass) { "beginPass inside a pass" }
        val cmd = frames.commandBuffer()
        this.cmd = cmd
        val t = target as VkRhiRenderTarget?
        this.target = t
        passLayer = layer
        passViewport = viewport
        inPass = true
        boundPipeline = VK_NULL_HANDLE
        passBackbuffer = t == null
        val pass: VkRenderPass
        val framebuffer: Long
        if (t == null) {
            val image = frames.acquireBackbuffer()
            discarding = image < 0
            if (discarding) return
            val sc = swapchain()
            passWidth = sc.width
            passHeight = sc.height
            pass = device.backbufferRenderPass(sc.format, clear?.color != null, frames.backbufferLayout)
            framebuffer = sc.framebuffer(pass.handle, image)
        } else {
            discarding = false
            passWidth = t.width
            passHeight = t.height
            pass = device.renderPass(t, clear?.color != null, clear?.depth != null)
            framebuffer = t.framebuffer(pass.handle, layer)
        }
        renderPass = pass
        stackPush().use { s ->
            val hasDepth = t?.depth != null
            val clears = VkClearValue.calloc(pass.colors + (if (hasDepth) 1 else 0), s)
            val color = clear?.color
            if (color != null) {
                for (i in 0 until pass.colors) {
                    clears[i].color()
                        .float32(0, color[0]).float32(1, color[1]).float32(2, color[2]).float32(3, color[3])
                }
            }
            if (hasDepth) clears[pass.colors].depthStencil().depth(clear?.depth ?: 1f).stencil(0)
            val begin = VkRenderPassBeginInfo.calloc(s).`sType$Default`()
                .renderPass(pass.handle).framebuffer(framebuffer)
                .renderArea { it.offset().set(0, 0); it.extent().set(passWidth, passHeight) }
                .pClearValues(clears)
            vkCmdBeginRenderPass(cmd, begin, VK_SUBPASS_CONTENTS_INLINE)
            val vp = viewport ?: IntRect(0, 0, passWidth, passHeight)
            val f = VkOrientation.viewport(vp.x, vp.y, vp.width, vp.height, passHeight, topFirst = passBackbuffer)
            val viewports = VkViewport.calloc(1, s)
            viewports[0].x(f[0]).y(f[1]).width(f[2]).height(f[3]).minDepth(0f).maxDepth(1f)
            vkCmdSetViewport(cmd, 0, viewports)
        }
        applyScissor()
    }

    override fun endPass() {
        if (!inPass) return
        inPass = false
        target = null
        if (discarding) {
            discarding = false
            return
        }
        vkCmdEndRenderPass(passCommands())
        if (passBackbuffer) frames.backbufferLayout = PRESENT_LAYOUT
    }

    /** Runs [block], which may submit the frame, outside the pass, then goes on with the pass where it was. */
    fun interruptPass(block: () -> Unit) {
        if (!inPass) return block()
        val target = target
        endPass()
        block()
        beginPass(target, passLayer, clear = null, passViewport)
    }

    override fun setPipeline(pipeline: RhiPipeline) {
        this.pipeline = pipeline as VkRhiPipeline
    }

    override fun setVertexInput(input: RhiVertexInput) {
        this.input = input as VkRhiVertexInput
    }

    override fun setTexture(slot: Int, texture: RhiTexture?) {
        textures[slot] = texture as VkRhiTexture?
    }

    override fun setUniformBuffer(binding: Int, buffer: RhiBuffer, offset: Long, size: Long) {
        uniformBuffers[binding] = buffer as VkRhiBuffer
        uniformOffsets[binding] = offset
    }

    override fun setParams(params: ShaderParams) {
    }

    override fun setScissor(rect: IntRect?) {
        scissor = rect
        if (inPass) applyScissor()
    }

    private fun applyScissor() = stackPush().use { s ->
        if (!inPass || discarding) return@use
        val r = scissor
        val rects = VkRect2D.calloc(1, s)
        if (r == null) rects[0].offset().set(0, 0) else {
            val c = VkOrientation.rectOffset(r.x, r.y, r.height, passHeight, topFirst = passBackbuffer)
            rects[0].offset().set(maxOf(0, c[0]), maxOf(0, c[1]))
        }
        if (r == null) rects[0].extent().set(passWidth, passHeight) else rects[0].extent().set(r.width, r.height)
        vkCmdSetScissor(passCommands(), 0, rects)
    }

    override fun draw(vertexCount: Int, firstVertex: Int, instances: Int) {
        if (!prepareDraw(indexed = false)) return
        vkCmdDraw(passCommands(), vertexCount, instances, firstVertex, 0)
        EngineStats.drawCalls.incrementAndGet()
    }

    override fun drawIndexed(indexCount: Int, firstIndex: Int, instances: Int) {
        if (!prepareDraw(indexed = true)) return
        vkCmdDrawIndexed(passCommands(), indexCount, instances, firstIndex, 0, 0)
        EngineStats.drawCalls.incrementAndGet()
    }

    private fun prepareDraw(indexed: Boolean): Boolean {
        check(inPass) { "Draw outside a pass" }
        if (discarding) return false
        val cmd = passCommands()
        val p = pipeline ?: return false
        val vi = input ?: return false
        val shader = p.desc.shader as VkRhiShader
        val compiled = shader.compiled
        val pass = checkNotNull(renderPass) { "a pass without a render pass" }
        val built = p.built.getOrPut(pass.handle) { VkPipelineBuilder.build(core, p, compiled, vi, pass) }
        if (built.handle != boundPipeline) {
            vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, built.handle)
            boundPipeline = built.handle
        }
        val dummies = built.dummyBuffers ?: LongArray(built.dummyInputs.size) {
            if (built.dummyInputs[it]) device.resources.dummyIntVertex.buffer else device.resources.dummyFloatVertex.buffer
        }.also { built.dummyBuffers = it }
        frameResources.bindVertexInput(cmd, vi, dummies, indexed)
        frameResources.bindDraw(cmd, shader, textures, uniformBuffers, uniformOffsets, dummyFor, target)
        return true
    }

    /**
     * Targets are stored in GL row order and the back buffer top row first ([VkOrientation]), so a blit to the back
     * buffer mirrors rows and a target-to-target blit copies them as they are.
     */
    override fun blit(src: RhiRenderTarget, dst: RhiRenderTarget?, srcRect: IntRect?, dstRect: IntRect?, filter: Filter, mask: BlitMask) {
        check(!inPass) { "blit inside a pass" }
        if (src.desc.multisampled) return resolve(src, dst, srcRect, dstRect, mask)
        if (mask.depth) {
            require(dst != null && filter == Filter.NEAREST) { "Depth blits go target to target with NEAREST" }
            copyDepth(src as VkRhiRenderTarget, dst as VkRhiRenderTarget, srcRect, dstRect)
        }
        if (!mask.color) return
        val cmd = frames.commandBuffer()
        this.cmd = cmd
        val from = (src as VkRhiRenderTarget).colors[0]
        val to = (dst as VkRhiRenderTarget?)?.colors?.get(0)
        val image: Int
        val dstWidth: Int
        val dstHeight: Int
        if (dst == null) {
            image = frames.acquireBackbuffer()
            if (image < 0) return
            val sc = swapchain()
            dstWidth = sc.width
            dstHeight = sc.height
        } else {
            image = -1
            dstWidth = dst.width
            dstHeight = dst.height
        }
        val sr = srcRect ?: IntRect(0, 0, src.width, src.height)
        val dr = dstRect ?: IntRect(0, 0, dstWidth, dstHeight)
        val c = blitClip
        if (!VkOrientation.clipBlit(sr.x, sr.y, sr.width, sr.height, dr.x, dr.y, dr.width, dr.height, dstWidth, dstHeight, c)) return
        from.transition(cmd, from.sampledLayout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, 0, 1)
        if (to != null) {
            to.transition(cmd, to.sampledLayout, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 0, 1)
        } else {
            swapchain().transition(cmd, image, frames.backbufferLayout, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
        }
        stackPush().use { s ->
            val region = blitRegion(s, src.height, dstHeight, dstTopFirst = to == null)
            vkCmdBlitImage(
                cmd, from.image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                to?.image ?: swapchain().images[image], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                region, VkTranslate.filter(filter),
            )
        }
        from.transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, from.sampledLayout, 0, 1)
        if (to != null) to.transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, to.sampledLayout, 0, 1)
        else {
            swapchain().transition(cmd, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, PRESENT_LAYOUT)
            frames.backbufferLayout = PRESENT_LAYOUT
        }
    }

    private fun blitRegion(s: MemoryStack, srcHeight: Int, dstHeight: Int, dstTopFirst: Boolean): VkImageBlit.Buffer {
        val c = blitClip
        val region = VkImageBlit.calloc(1, s)
        region[0].srcSubresource { it.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1) }
        val o = VkOrientation.blitOffsets(
            c[0], c[1], c[2], c[3], srcHeight, srcTopFirst = false,
            c[4], c[5], c[6], c[7], dstHeight, dstTopFirst,
        )
        region[0].srcOffsets(0).set(o[0], o[1], 0)
        region[0].srcOffsets(1).set(o[2], o[3], 1)
        region[0].dstSubresource { it.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1) }
        region[0].dstOffsets(0).set(o[4], o[5], 0)
        region[0].dstOffsets(1).set(o[6], o[7], 1)
        return region
    }

    private fun resolve(
        src: RhiRenderTarget, dst: RhiRenderTarget?, srcRect: IntRect?, dstRect: IntRect?, mask: BlitMask,
    ) {
        require(dst != null && srcRect == null && dstRect == null) {
            "A multisampled target resolves whole into another target"
        }
        val cmd = frames.commandBuffer()
        this.cmd = cmd
        device.resolver.resolve(cmd, src as VkRhiRenderTarget, dst as VkRhiRenderTarget, mask)
    }

    /** vkCmdCopyImage needs only transfer support of the depth format; blitting depth is optional in Vulkan. */
    private fun copyDepth(src: VkRhiRenderTarget, dst: VkRhiRenderTarget, srcRect: IntRect?, dstRect: IntRect?) {
        val from = checkNotNull(src.depth) { "Depth blit: the source target has no depth" }
        val to = checkNotNull(dst.depth) { "Depth blit: the destination target has no depth" }
        require(from.format == to.format) { "Depth blit needs equal depth formats" }
        val r = VkOrientation.depthCopyRegion(srcRect, src.width, src.height, dstRect, dst.width, dst.height, depthRegion)
        val cmd = frames.commandBuffer()
        this.cmd = cmd
        from.transition(cmd, from.sampledLayout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, 0, 1)
        to.transition(cmd, to.sampledLayout, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 0, 1)
        stackPush().use { s ->
            val region = VkImageCopy.calloc(1, s)
            region[0].srcSubresource { it.aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1) }
            region[0].srcOffset().set(r[0], r[1], 0)
            region[0].dstSubresource { it.aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1) }
            region[0].dstOffset().set(r[2], r[3], 0)
            region[0].extent().set(r[4], r[5], 1)
            vkCmdCopyImage(cmd, from.image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, to.image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region)
        }
        from.transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, from.sampledLayout, 0, 1)
        to.transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, to.sampledLayout, 0, 1)
    }

    override fun beginTimer(timer: RhiTimer) {}
    override fun endTimer(timer: RhiTimer) {}

    fun destroy() {
    }
}

internal object VkPipelineBuilder {
    fun backbufferPass(core: VkCore, format: Int, clear: Boolean, initialLayout: Int): Long = stackPush().use { s ->
        val attachments = VkAttachmentDescription.calloc(1, s)
        attachments[0].format(format).samples(VK_SAMPLE_COUNT_1_BIT)
            .loadOp(if (clear) VK_ATTACHMENT_LOAD_OP_CLEAR else VK_ATTACHMENT_LOAD_OP_LOAD).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
            .stencilLoadOp(VK_ATTACHMENT_LOAD_OP_DONT_CARE).stencilStoreOp(VK_ATTACHMENT_STORE_OP_DONT_CARE)
            .initialLayout(if (clear) VK_IMAGE_LAYOUT_UNDEFINED else initialLayout)
            .finalLayout(PRESENT_LAYOUT)
        val colorRefs = VkAttachmentReference.calloc(1, s)
        colorRefs[0].attachment(0).layout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL)
        val subpass = VkSubpassDescription.calloc(1, s)
        subpass[0].pipelineBindPoint(VK_PIPELINE_BIND_POINT_GRAPHICS).colorAttachmentCount(1).pColorAttachments(colorRefs)
        create(core, s, attachments, subpass)
    }

    /** Attachments rest in their [restingLayout] between passes; cleared ones start undefined. */
    fun renderPass(
        core: VkCore, target: VkPassAttachments, clearColor: Boolean, clearDepth: Boolean,
    ): Long = stackPush().use { s ->
        val colorFormats = target.colors
        val depthFormat = target.depth
        val colorLayout = restingLayout(isDepth = false, target.samples)
        val depthLayout = restingLayout(isDepth = true, target.samples)
        val count = colorFormats.size + (if (depthFormat != null) 1 else 0)
        val attachments = VkAttachmentDescription.calloc(count, s)
        colorFormats.forEachIndexed { i, f ->
            attachments[i].format(f).samples(target.samples)
                .loadOp(if (clearColor) VK_ATTACHMENT_LOAD_OP_CLEAR else VK_ATTACHMENT_LOAD_OP_LOAD).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
                .stencilLoadOp(VK_ATTACHMENT_LOAD_OP_DONT_CARE).stencilStoreOp(VK_ATTACHMENT_STORE_OP_DONT_CARE)
                .initialLayout(if (clearColor) VK_IMAGE_LAYOUT_UNDEFINED else colorLayout)
                .finalLayout(colorLayout)
        }
        if (depthFormat != null) {
            attachments[colorFormats.size].format(depthFormat).samples(target.samples)
                .loadOp(if (clearDepth) VK_ATTACHMENT_LOAD_OP_CLEAR else VK_ATTACHMENT_LOAD_OP_LOAD).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
                .stencilLoadOp(VK_ATTACHMENT_LOAD_OP_DONT_CARE).stencilStoreOp(VK_ATTACHMENT_STORE_OP_DONT_CARE)
                .initialLayout(if (clearDepth) VK_IMAGE_LAYOUT_UNDEFINED else depthLayout)
                .finalLayout(depthLayout)
        }
        val colorRefs = VkAttachmentReference.calloc(colorFormats.size, s)
        for (i in colorFormats.indices) colorRefs[i].attachment(i).layout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL)
        val subpass = VkSubpassDescription.calloc(1, s)
        subpass[0].pipelineBindPoint(VK_PIPELINE_BIND_POINT_GRAPHICS).colorAttachmentCount(colorFormats.size).pColorAttachments(colorRefs)
        if (depthFormat != null) {
            subpass[0].pDepthStencilAttachment(
                VkAttachmentReference.calloc(s).attachment(colorFormats.size).layout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL),
            )
        }
        create(core, s, attachments, subpass)
    }

    /** Both passes wait for and publish every earlier and later access (full barriers on the way in and out). */
    private fun create(core: VkCore, s: MemoryStack, attachments: VkAttachmentDescription.Buffer, subpass: VkSubpassDescription.Buffer): Long {
        val deps = VkSubpassDependency.calloc(2, s)
        deps[0].srcSubpass(VK_SUBPASS_EXTERNAL).dstSubpass(0)
            .srcStageMask(VK_PIPELINE_STAGE_ALL_COMMANDS_BIT).dstStageMask(VK_PIPELINE_STAGE_ALL_COMMANDS_BIT)
            .srcAccessMask(VK_ACCESS_MEMORY_WRITE_BIT).dstAccessMask(VK_ACCESS_MEMORY_READ_BIT or VK_ACCESS_MEMORY_WRITE_BIT)
        deps[1].srcSubpass(0).dstSubpass(VK_SUBPASS_EXTERNAL)
            .srcStageMask(VK_PIPELINE_STAGE_ALL_COMMANDS_BIT).dstStageMask(VK_PIPELINE_STAGE_ALL_COMMANDS_BIT)
            .srcAccessMask(VK_ACCESS_MEMORY_WRITE_BIT).dstAccessMask(VK_ACCESS_MEMORY_READ_BIT or VK_ACCESS_MEMORY_WRITE_BIT)
        val info = VkRenderPassCreateInfo.calloc(s).`sType$Default`().pAttachments(attachments).pSubpasses(subpass).pDependencies(deps)
        val p = s.mallocLong(1)
        vk(vkCreateRenderPass(core.device, info, null, p), "vkCreateRenderPass")
        return p[0]
    }

    /**
     * Shader inputs the vertex layout lacks read a zero stride-0 dummy buffer (GL's disabled-attribute behaviour),
     * appended after the layout's bindings.
     */
    fun build(
        core: VkCore,
        pipeline: VkRhiPipeline,
        compiled: VkRhiShader.Compiled,
        input: VkRhiVertexInput,
        pass: VkRenderPass,
    ): VkRhiPipeline.Built = stackPush().use { s ->
        val state = pipeline.desc.state
        val stages = VkPipelineShaderStageCreateInfo.calloc(2, s)
        val entry = s.UTF8("main")
        stages[0].`sType$Default`().stage(VK_SHADER_STAGE_VERTEX_BIT).module(compiled.vertexModule).pName(entry)
        stages[1].`sType$Default`().stage(VK_SHADER_STAGE_FRAGMENT_BIT).module(compiled.fragmentModule).pName(entry)
        val layout = input.layout.desc
        val provided = layout.bindings.flatMap { b -> b.attributes.map { it.location } }.toSet()
        val missing = compiled.vertexReflection.vertexInputs.filter { it.location !in provided }
        val assembly = VkPipelineInputAssemblyStateCreateInfo.calloc(s).`sType$Default`().topology(VkTranslate.topology(state.topology))
        val multisample = VkPipelineMultisampleStateCreateInfo.calloc(s).`sType$Default`()
            .rasterizationSamples(pass.samples)
        val depth = VkPipelineDepthStencilStateCreateInfo.calloc(s).`sType$Default`()
            .depthTestEnable(state.depth.test).depthWriteEnable(state.depth.test && state.depth.write)
            .depthCompareOp(VkTranslate.compareOp(state.depth.func))
        val dynamic = VkPipelineDynamicStateCreateInfo.calloc(s).`sType$Default`()
            .pDynamicStates(s.ints(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR))
        val info = VkGraphicsPipelineCreateInfo.calloc(1, s)
        info[0].`sType$Default`().pStages(stages)
            .pVertexInputState(vertexInput(s, layout, compiled.vertexReflection.vertexInputs, missing))
            .pInputAssemblyState(assembly).pViewportState(viewport(core, s))
            .pRasterizationState(raster(core, s, state, pass.topFirst)).pMultisampleState(multisample)
            .pDepthStencilState(depth).pColorBlendState(colorBlend(s, state.blend, pass.colors)).pDynamicState(dynamic)
            .layout(compiled.pipelineLayout).renderPass(pass.handle).subpass(0)
        val p = s.mallocLong(1)
        vk(vkCreateGraphicsPipelines(core.device, VK_NULL_HANDLE, info, null, p), "vkCreateGraphicsPipelines(${pipeline.desc.shader.desc.name})")
        VkRhiPipeline.Built(p[0], BooleanArray(missing.size) { missing[it].scalar != SpirvReflection.Scalar.FLOAT })
    }

    private fun vertexInput(
        s: MemoryStack, layout: VertexLayoutDesc,
        inputs: List<SpirvReflection.VertexInput>, missing: List<SpirvReflection.VertexInput>,
    ): VkPipelineVertexInputStateCreateInfo {
        val consumed = inputs.map { it.location }.toSet()
        val bindings = VkVertexInputBindingDescription.calloc(layout.bindings.size + missing.size, s)
        val attributeCount = layout.bindings.sumOf { b -> b.attributes.count { it.location in consumed } } + missing.size
        val attributes = VkVertexInputAttributeDescription.calloc(attributeCount, s)
        var a = 0
        layout.bindings.forEachIndexed { b, binding ->
            bindings[b].binding(b).stride(binding.stride)
                .inputRate(if (binding.perInstance) VK_VERTEX_INPUT_RATE_INSTANCE else VK_VERTEX_INPUT_RATE_VERTEX)
            for (attr in binding.attributes) {
                if (attr.location !in consumed) continue
                attributes[a++].location(attr.location).binding(b).format(VkTranslate.attributeFormat(attr.type)).offset(attr.offset)
            }
        }
        missing.forEachIndexed { k, m ->
            val b = layout.bindings.size + k
            val isInt = m.scalar != SpirvReflection.Scalar.FLOAT
            bindings[b].binding(b).stride(0).inputRate(VK_VERTEX_INPUT_RATE_VERTEX)
            attributes[a++].location(m.location).binding(b)
                .format(if (isInt) VK_FORMAT_R32G32B32A32_SINT else VK_FORMAT_R32G32B32A32_SFLOAT).offset(0)
        }
        return VkPipelineVertexInputStateCreateInfo.calloc(s).`sType$Default`()
            .pVertexBindingDescriptions(bindings).pVertexAttributeDescriptions(attributes)
    }

    private fun viewport(core: VkCore, s: MemoryStack): VkPipelineViewportStateCreateInfo {
        val viewport = VkPipelineViewportStateCreateInfo.calloc(s).`sType$Default`().viewportCount(1).scissorCount(1)
        if (core.depthClipControl) {
            val clipControl = VkPipelineViewportDepthClipControlCreateInfoEXT.calloc(s).`sType$Default`()
            viewport.pNext(clipControl.negativeOneToOne(true))
        }
        return viewport
    }

    private fun raster(
        core: VkCore, s: MemoryStack, state: PipelineState, topFirst: Boolean,
    ): VkPipelineRasterizationStateCreateInfo {
        val offset = state.polygonOffset
        return VkPipelineRasterizationStateCreateInfo.calloc(s).`sType$Default`()
            .depthClampEnable(state.depth.clamp && core.depthClamp)
            .polygonMode(VK_POLYGON_MODE_FILL).cullMode(VkTranslate.cullMode(state.cull))
            .frontFace(if (VkOrientation.frontFaceCounterClockwise(topFirst)) VK_FRONT_FACE_COUNTER_CLOCKWISE else VK_FRONT_FACE_CLOCKWISE)
            .depthBiasEnable(offset != null).depthBiasSlopeFactor(offset?.factor ?: 0f).depthBiasConstantFactor(offset?.units ?: 0f)
            .lineWidth(if (state.topology == Topology.LINES && core.wideLines) state.lineWidth else 1f)
    }

    private fun colorBlend(s: MemoryStack, blend: BlendState, colorCount: Int): VkPipelineColorBlendStateCreateInfo {
        val blendAttachments = VkPipelineColorBlendAttachmentState.calloc(colorCount, s)
        for (i in 0 until colorCount) {
            blendAttachments[i].blendEnable(blend.enabled)
                .srcColorBlendFactor(VkTranslate.blendFactor(blend.srcRgb)).dstColorBlendFactor(VkTranslate.blendFactor(blend.dstRgb))
                .colorBlendOp(VK_BLEND_OP_ADD)
                .srcAlphaBlendFactor(VkTranslate.blendFactor(blend.srcAlpha)).dstAlphaBlendFactor(VkTranslate.blendFactor(blend.dstAlpha))
                .alphaBlendOp(VK_BLEND_OP_ADD)
                .colorWriteMask(VK_COLOR_COMPONENT_R_BIT or VK_COLOR_COMPONENT_G_BIT or VK_COLOR_COMPONENT_B_BIT or VK_COLOR_COMPONENT_A_BIT)
        }
        return VkPipelineColorBlendStateCreateInfo.calloc(s).`sType$Default`().pAttachments(blendAttachments)
    }
}
