package com.pafoid.skate.engine.render.rhi.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryStack.stackPush
import org.lwjgl.util.vma.Vma.*
import org.lwjgl.util.vma.VmaAllocationCreateInfo
import org.lwjgl.util.vma.VmaAllocationInfo
import org.lwjgl.util.vma.VmaAllocatorCreateInfo
import org.lwjgl.util.vma.VmaVulkanFunctions
import org.lwjgl.vulkan.VK10.VK_SHARING_MODE_EXCLUSIVE
import org.lwjgl.vulkan.VK10.VK_WHOLE_SIZE
import org.lwjgl.vulkan.VK11.VK_API_VERSION_1_1
import org.lwjgl.vulkan.VkBufferCreateInfo
import org.lwjgl.vulkan.VkImageCreateInfo

private const val MIN_SIZE = 16L

/** VMA sub-allocates large device blocks, so a scene's hundreds of buffers and images stay far below `maxMemoryAllocationCount`. */
internal class VkAllocator(private val core: VkCore) : AutoCloseable {
    val handle: Long = stackPush().use { s ->
        val functions = VmaVulkanFunctions.calloc(s).set(core.instance, core.device)
        val info = VmaAllocatorCreateInfo.calloc(s)
            .physicalDevice(core.physical).device(core.device).instance(core.instance)
            .pVulkanFunctions(functions).vulkanApiVersion(VK_API_VERSION_1_1)
        val p = s.mallocPointer(1)
        vk(vmaCreateAllocator(info, p), "vmaCreateAllocator")
        p[0]
    }

    var liveAllocations = 0
        private set

    fun buffer(size: Long, usage: Int, kind: MemoryKind): VkAllocBuffer = stackPush().use { s ->
        val info = VkBufferCreateInfo.calloc(s).`sType$Default`()
            .size(maxOf(size, MIN_SIZE)).usage(usage).sharingMode(VK_SHARING_MODE_EXCLUSIVE)
        val alloc = allocationInfo(s, kind)
        val pBuffer = s.mallocLong(1)
        val pAllocation = s.mallocPointer(1)
        val result = VmaAllocationInfo.calloc(s)
        vk(vmaCreateBuffer(handle, info, alloc, pBuffer, pAllocation, result), "vmaCreateBuffer")
        liveAllocations++
        VkAllocBuffer(this, pBuffer[0], pAllocation[0], result.pMappedData(), size)
    }

    fun image(info: VkImageCreateInfo): VkAllocImage = stackPush().use { s ->
        val alloc = allocationInfo(s, MemoryKind.DEVICE)
        val pImage = s.mallocLong(1)
        val pAllocation = s.mallocPointer(1)
        vk(vmaCreateImage(handle, info, alloc, pImage, pAllocation, null), "vmaCreateImage")
        liveAllocations++
        VkAllocImage(this, pImage[0], pAllocation[0])
    }

    private fun allocationInfo(s: MemoryStack, kind: MemoryKind) = VmaAllocationCreateInfo.calloc(s).apply {
        when (kind) {
            MemoryKind.DEVICE -> usage(VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE)
            MemoryKind.HOST -> usage(VMA_MEMORY_USAGE_AUTO)
                .flags(VMA_ALLOCATION_CREATE_HOST_ACCESS_SEQUENTIAL_WRITE_BIT or VMA_ALLOCATION_CREATE_MAPPED_BIT)
            MemoryKind.READBACK -> usage(VMA_MEMORY_USAGE_AUTO)
                .flags(VMA_ALLOCATION_CREATE_HOST_ACCESS_RANDOM_BIT or VMA_ALLOCATION_CREATE_MAPPED_BIT)
        }
    }

    internal fun invalidate(allocation: Long) =
        vmaInvalidateAllocation(handle, allocation, 0, VK_WHOLE_SIZE)

    internal fun free(buffer: Long, allocation: Long) {
        vmaDestroyBuffer(handle, buffer, allocation)
        liveAllocations--
    }

    internal fun freeImage(image: Long, allocation: Long) {
        vmaDestroyImage(handle, image, allocation)
        liveAllocations--
    }

    override fun close() = vmaDestroyAllocator(handle)
}

/** [HOST] is for writing: the CPU may read it very slowly. [READBACK] is cached for reading. */
enum class MemoryKind { DEVICE, HOST, READBACK }

/** [address] is the persistent mapping of a host buffer, 0 for [MemoryKind.DEVICE]. */
internal class VkAllocBuffer(
    private val allocator: VkAllocator,
    val buffer: Long,
    private val allocation: Long,
    val address: Long,
    val requested: Long,
) : AutoCloseable {
    private var closed = false

    val size: Long get() = maxOf(requested, MIN_SIZE)

    /** Makes finished GPU writes visible at [address]. */
    fun invalidate() = allocator.invalidate(allocation)

    override fun close() {
        if (closed) return
        closed = true
        allocator.free(buffer, allocation)
    }
}

internal class VkAllocImage(private val allocator: VkAllocator, val image: Long, private val allocation: Long) : AutoCloseable {
    private var closed = false

    override fun close() {
        if (closed) return
        closed = true
        allocator.freeImage(image, allocation)
    }
}

internal fun VkCore.destroyLaterOrNow(block: () -> Unit) = destroyLater(block)
