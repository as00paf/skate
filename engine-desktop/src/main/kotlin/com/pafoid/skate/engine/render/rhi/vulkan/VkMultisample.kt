package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.BlitMask
import org.lwjgl.system.MemoryStack.stackPush
import org.lwjgl.vulkan.KHRCreateRenderpass2.vkCreateRenderPass2KHR
import org.lwjgl.vulkan.VK10.VK_ACCESS_MEMORY_READ_BIT
import org.lwjgl.vulkan.VK10.VK_ACCESS_MEMORY_WRITE_BIT
import org.lwjgl.vulkan.VK10.VK_ATTACHMENT_LOAD_OP_DONT_CARE
import org.lwjgl.vulkan.VK10.VK_ATTACHMENT_LOAD_OP_LOAD
import org.lwjgl.vulkan.VK10.VK_ATTACHMENT_STORE_OP_DONT_CARE
import org.lwjgl.vulkan.VK10.VK_ATTACHMENT_STORE_OP_STORE
import org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_COLOR_BIT
import org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_DEPTH_BIT
import org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL
import org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL
import org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL
import org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_UNDEFINED
import org.lwjgl.vulkan.VK10.VK_PIPELINE_BIND_POINT_GRAPHICS
import org.lwjgl.vulkan.VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT
import org.lwjgl.vulkan.VK10.VK_SAMPLE_COUNT_1_BIT
import org.lwjgl.vulkan.VK10.VK_SUBPASS_CONTENTS_INLINE
import org.lwjgl.vulkan.VK10.VK_SUBPASS_EXTERNAL
import org.lwjgl.vulkan.VK10.vkCmdBeginRenderPass
import org.lwjgl.vulkan.VK10.vkCmdEndRenderPass
import org.lwjgl.vulkan.VK10.vkCmdResolveImage
import org.lwjgl.vulkan.VK10.vkDestroyRenderPass
import org.lwjgl.vulkan.VK10.vkGetPhysicalDeviceProperties
import org.lwjgl.vulkan.VK12.VK_RESOLVE_MODE_NONE
import org.lwjgl.vulkan.VK12.VK_RESOLVE_MODE_SAMPLE_ZERO_BIT
import org.lwjgl.vulkan.VkAttachmentDescription2
import org.lwjgl.vulkan.VkAttachmentReference2
import org.lwjgl.vulkan.VkCommandBuffer
import org.lwjgl.vulkan.VkImageResolve
import org.lwjgl.vulkan.VkPhysicalDevice
import org.lwjgl.vulkan.VkPhysicalDeviceProperties
import org.lwjgl.vulkan.VkRenderPassBeginInfo
import org.lwjgl.vulkan.VkRenderPassCreateInfo2
import org.lwjgl.vulkan.VkSubpassDependency2
import org.lwjgl.vulkan.VkSubpassDescription2
import org.lwjgl.vulkan.VkSubpassDescriptionDepthStencilResolve

/** The counts colour and depth attachments share; each `VK_SAMPLE_COUNT_n_BIT` is the number n. */
internal fun attachmentSampleCounts(physical: VkPhysicalDevice): Int = stackPush().use { s ->
    val props = VkPhysicalDeviceProperties.calloc(s)
    vkGetPhysicalDeviceProperties(physical, props)
    props.limits().framebufferColorSampleCounts() and props.limits().framebufferDepthSampleCounts()
}

/**
 * Resolves multisampled targets into single-sampled ones. Colour is averaged by a transfer; core Vulkan 1.1 resolves no
 * depth, so that is an empty pass with `VK_KHR_depth_stencil_resolve` that keeps sample 0.
 */
internal class VkResolver(private val core: VkCore) : AutoCloseable {
    private val depthPasses = HashMap<Long, Long>()

    fun resolve(cmd: VkCommandBuffer, src: VkRhiRenderTarget, dst: VkRhiRenderTarget, mask: BlitMask) {
        require(!dst.desc.multisampled && src.width == dst.width && src.height == dst.height) {
            "A multisampled target resolves into a single-sampled one of its size: ${src.desc} -> ${dst.desc}"
        }
        if (mask.color) color(cmd, src.colors[0], dst.colors[0], src.width, src.height)
        if (mask.depth) depth(cmd, src, dst)
    }

    private fun color(cmd: VkCommandBuffer, from: VkRhiTexture, to: VkRhiTexture, width: Int, height: Int) {
        require(from.format == to.format) { "A resolve needs equal colour formats" }
        from.transition(cmd, from.sampledLayout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)
        to.transition(cmd, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 0, 1)
        stackPush().use { s ->
            val region = VkImageResolve.calloc(1, s)
            region[0].srcSubresource { it.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1) }
            region[0].dstSubresource { it.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1) }
            region[0].extent().set(width, height, 1)
            vkCmdResolveImage(
                cmd, from.image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                to.image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region,
            )
        }
        from.transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, from.sampledLayout)
        to.transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, to.sampledLayout, 0, 1)
    }

    private fun depth(cmd: VkCommandBuffer, src: VkRhiRenderTarget, dst: VkRhiRenderTarget) {
        val from = checkNotNull(src.depth) { "Depth resolve: the source target has no depth" }
        val to = checkNotNull(dst.depth) { "Depth resolve: the destination target has no depth" }
        require(from.format == to.format) { "A resolve needs equal depth formats" }
        val key = from.format.toLong() shl Int.SIZE_BITS or src.samples.toLong()
        val pass = depthPasses.getOrPut(key) { createDepthPass(from, to, src.samples) }
        stackPush().use { s ->
            val begin = VkRenderPassBeginInfo.calloc(s).`sType$Default`()
                .renderPass(pass).framebuffer(src.resolveFramebuffer(pass, to))
                .renderArea { it.extent().set(src.width, src.height) }
            vkCmdBeginRenderPass(cmd, begin, VK_SUBPASS_CONTENTS_INLINE)
            vkCmdEndRenderPass(cmd)
        }
    }

    private fun createDepthPass(from: VkRhiTexture, to: VkRhiTexture, samples: Int): Long = stackPush().use { s ->
        val attachments = VkAttachmentDescription2.calloc(2, s)
        attachments[0].`sType$Default`().format(from.format).samples(samples)
            .loadOp(VK_ATTACHMENT_LOAD_OP_LOAD).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
            .initialLayout(from.sampledLayout).finalLayout(from.sampledLayout)
        attachments[1].`sType$Default`().format(to.format).samples(VK_SAMPLE_COUNT_1_BIT)
            .loadOp(VK_ATTACHMENT_LOAD_OP_DONT_CARE).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
            .initialLayout(VK_IMAGE_LAYOUT_UNDEFINED).finalLayout(to.sampledLayout)
        for (i in 0..1) {
            attachments[i].stencilLoadOp(VK_ATTACHMENT_LOAD_OP_DONT_CARE)
                .stencilStoreOp(VK_ATTACHMENT_STORE_OP_DONT_CARE)
        }
        fun reference(attachment: Int) = VkAttachmentReference2.calloc(s).`sType$Default`().attachment(attachment)
            .layout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL).aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT)
        val resolve = VkSubpassDescriptionDepthStencilResolve.calloc(s).`sType$Default`()
            .depthResolveMode(VK_RESOLVE_MODE_SAMPLE_ZERO_BIT).stencilResolveMode(VK_RESOLVE_MODE_NONE)
            .pDepthStencilResolveAttachment(reference(1))
        val subpass = VkSubpassDescription2.calloc(1, s)
        subpass[0].`sType$Default`().pNext(resolve).pipelineBindPoint(VK_PIPELINE_BIND_POINT_GRAPHICS)
            .pDepthStencilAttachment(reference(0))
        val info = VkRenderPassCreateInfo2.calloc(s).`sType$Default`()
            .pAttachments(attachments).pSubpasses(subpass)
            .pDependencies(
                VkSubpassDependency2.calloc(2, s).also {
                    barrier(it[0], VK_SUBPASS_EXTERNAL, 0)
                    barrier(it[1], 0, VK_SUBPASS_EXTERNAL)
                },
            )
        val p = s.mallocLong(1)
        vk(vkCreateRenderPass2KHR(core.device, info, null, p), "vkCreateRenderPass2KHR")
        p[0]
    }

    private fun barrier(dependency: VkSubpassDependency2, from: Int, to: Int) {
        dependency.`sType$Default`().srcSubpass(from).dstSubpass(to)
            .srcStageMask(VK_PIPELINE_STAGE_ALL_COMMANDS_BIT).dstStageMask(VK_PIPELINE_STAGE_ALL_COMMANDS_BIT)
            .srcAccessMask(VK_ACCESS_MEMORY_WRITE_BIT)
            .dstAccessMask(VK_ACCESS_MEMORY_READ_BIT or VK_ACCESS_MEMORY_WRITE_BIT)
    }

    override fun close() {
        depthPasses.values.forEach { vkDestroyRenderPass(core.device, it, null) }
        depthPasses.clear()
    }
}
