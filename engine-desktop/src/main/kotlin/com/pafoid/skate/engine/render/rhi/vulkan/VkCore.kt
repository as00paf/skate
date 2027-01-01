package com.pafoid.skate.engine.render.rhi.vulkan

import org.lwjgl.glfw.GLFWVulkan.glfwCreateWindowSurface
import org.lwjgl.glfw.GLFWVulkan.glfwGetRequiredInstanceExtensions
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryStack.stackPush
import org.lwjgl.system.MemoryUtil.NULL
import org.lwjgl.system.MemoryUtil.memAddress
import org.lwjgl.vulkan.EXTDebugUtils.VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT
import org.lwjgl.vulkan.EXTDebugUtils.VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT
import org.lwjgl.vulkan.EXTDebugUtils.VK_DEBUG_UTILS_MESSAGE_TYPE_GENERAL_BIT_EXT
import org.lwjgl.vulkan.EXTDebugUtils.VK_DEBUG_UTILS_MESSAGE_TYPE_PERFORMANCE_BIT_EXT
import org.lwjgl.vulkan.EXTDebugUtils.VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT
import org.lwjgl.vulkan.EXTDebugUtils.VK_EXT_DEBUG_UTILS_EXTENSION_NAME
import org.lwjgl.vulkan.EXTDebugUtils.vkCreateDebugUtilsMessengerEXT
import org.lwjgl.vulkan.EXTDebugUtils.vkDestroyDebugUtilsMessengerEXT
import org.lwjgl.vulkan.EXTDepthClipControl.VK_EXT_DEPTH_CLIP_CONTROL_EXTENSION_NAME
import org.lwjgl.vulkan.KHRCreateRenderpass2.VK_KHR_CREATE_RENDERPASS_2_EXTENSION_NAME
import org.lwjgl.vulkan.KHRDepthStencilResolve.VK_KHR_DEPTH_STENCIL_RESOLVE_EXTENSION_NAME
import org.lwjgl.vulkan.KHRSurface.vkDestroySurfaceKHR
import org.lwjgl.vulkan.KHRSurface.vkGetPhysicalDeviceSurfaceSupportKHR
import org.lwjgl.vulkan.KHRSwapchain.VK_KHR_SWAPCHAIN_EXTENSION_NAME
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK11.VK_API_VERSION_1_1
import org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceFeatures2
import org.lwjgl.vulkan.VkApplicationInfo
import org.lwjgl.vulkan.VkCommandBuffer
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo
import org.lwjgl.vulkan.VkCommandBufferBeginInfo
import org.lwjgl.vulkan.VkCommandPoolCreateInfo
import org.lwjgl.vulkan.VkDebugUtilsMessengerCallbackDataEXT
import org.lwjgl.vulkan.VkDebugUtilsMessengerCallbackEXT
import org.lwjgl.vulkan.VkDebugUtilsMessengerCreateInfoEXT
import org.lwjgl.vulkan.VkDevice
import org.lwjgl.vulkan.VkDeviceCreateInfo
import org.lwjgl.vulkan.VkDeviceQueueCreateInfo
import org.lwjgl.vulkan.VkExtensionProperties
import org.lwjgl.vulkan.VkInstance
import org.lwjgl.vulkan.VkInstanceCreateInfo
import org.lwjgl.vulkan.VkLayerProperties
import org.lwjgl.vulkan.VkPhysicalDevice
import org.lwjgl.vulkan.VkPhysicalDeviceDepthClipControlFeaturesEXT
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures2
import org.lwjgl.vulkan.VkPhysicalDeviceProperties
import org.lwjgl.vulkan.VkQueue
import org.lwjgl.vulkan.VkQueueFamilyProperties
import org.lwjgl.vulkan.VkSubmitInfo
import java.util.concurrent.atomic.AtomicInteger
import java.util.logging.Logger

internal fun vk(result: Int, what: String) {
    check(result == VK_SUCCESS) { "Vulkan $what failed: $result" }
}

/**
 * Vulkan 1.1 for the negative viewport height. [submissions] counts the frame loop's submissions and runs [destroyLater]
 * blocks once the GPU is done; one-shots wait for the queue, so they need no serial.
 */
internal class VkCore private constructor(
    val instance: VkInstance,
    val physical: VkPhysicalDevice,
    val device: VkDevice,
    val queue: VkQueue,
    val queueFamily: Int,
    val commandPool: Long,
    private val messenger: Long,
    /** VK_NULL_HANDLE for an offscreen device. */
    val surface: Long,
    val validation: Boolean,
    val deviceName: String,
    val apiVersion: Int,
    val maxImageDimension2D: Int,
    val maxImageArrayLayers: Int,
    val maxAnisotropy: Float,
    val minUniformAlignment: Long,
    val depthClamp: Boolean,
    val anisotropy: Boolean,
    val wideLines: Boolean,
    val timestampQueries: Boolean,
    /** COMPRESSED textures are stored as BC3. */
    val textureCompressionBC: Boolean = false,
) : AutoCloseable {
    val submissions = SubmissionTracker()

    val depthClipControl: Boolean = device.capabilities.VK_EXT_depth_clip_control

    /** Mask of the sample counts a render target can have; 1 alone on a device that resolves no depth. */
    val attachmentSamples: Int =
        if (device.capabilities.VK_KHR_depth_stencil_resolve) {
            attachmentSampleCounts(physical)
        } else {
            VK_SAMPLE_COUNT_1_BIT
        }

    /** Set by the first call that reports it; a lost device finishes nothing more, but can still be closed. */
    var deviceLost = false

    fun checked(result: Int, what: String) {
        if (result == VK_ERROR_DEVICE_LOST) deviceLost = true
        vk(result, what)
    }

    /** Runs [block] once no submitted or still-recorded command can use what it destroys. */
    fun destroyLater(block: () -> Unit) = submissions.release(block)

    /** The device closes what is left when it closes: destroying a device with live children is a validation error. */
    private val live = LinkedHashSet<AutoCloseable>()

    fun track(resource: AutoCloseable) { live += resource }

    fun untrack(resource: AutoCloseable) { live -= resource }

    fun closeLive() {
        while (live.isNotEmpty()) live.first().let { r -> live -= r; r.close() }
    }

    fun waitIdle() {
        val result = vkDeviceWaitIdle(device)
        if (result == VK_ERROR_DEVICE_LOST) deviceLost = true else vk(result, "vkDeviceWaitIdle")
        submissions.completeAll()
    }

    fun oneShot(block: (VkCommandBuffer) -> Unit) = stackPush().use { s ->
        val cmd = allocateCommandBuffer()
        vk(vkBeginCommandBuffer(cmd, VkCommandBufferBeginInfo.calloc(s).`sType$Default`()
            .flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT)), "vkBeginCommandBuffer")
        block(cmd)
        submitAndWait(cmd)
        vkFreeCommandBuffers(device, commandPool, cmd)
    }

    fun allocateCommandBuffer(): VkCommandBuffer = stackPush().use { s ->
        val info = VkCommandBufferAllocateInfo.calloc(s).`sType$Default`()
            .commandPool(commandPool).level(VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(1)
        val p = s.mallocPointer(1)
        vk(vkAllocateCommandBuffers(device, info, p), "vkAllocateCommandBuffers")
        VkCommandBuffer(p[0], device)
    }

    /** A separate submission: it runs before any frame commands still being recorded. */
    fun submitAndWait(cmd: VkCommandBuffer) = stackPush().use { s ->
        vk(vkEndCommandBuffer(cmd), "vkEndCommandBuffer")
        val submit = VkSubmitInfo.calloc(s).`sType$Default`().pCommandBuffers(s.pointers(cmd))
        checked(vkQueueSubmit(queue, submit, VK_NULL_HANDLE), "vkQueueSubmit")
        awaitQueue()
    }

    /** How often the CPU stopped until the GPU had finished everything. */
    var queueWaits = 0L
        private set

    fun awaitQueue() {
        queueWaits++
        checked(vkQueueWaitIdle(queue), "vkQueueWaitIdle")
        submissions.completeAll()
    }

    override fun close() {
        vkDeviceWaitIdle(device)
        submissions.recording = false
        submissions.completeAll()
        submissions.releaseAll()
        vkDestroyCommandPool(device, commandPool, null)
        vkDestroyDevice(device, null)
        if (surface != VK_NULL_HANDLE) vkDestroySurfaceKHR(instance, surface, null)
        if (messenger != NULL) vkDestroyDebugUtilsMessengerEXT(instance, messenger, null)
        vkDestroyInstance(instance, null)
    }

    companion object {
        private const val VALIDATION_LAYER = "VK_LAYER_KHRONOS_validation"

        private val DEPTH_RESOLVE_EXTENSIONS =
            listOf(VK_KHR_CREATE_RENDERPASS_2_EXTENSION_NAME, VK_KHR_DEPTH_STENCIL_RESOLVE_EXTENSION_NAME)

        /** Since the JVM started, any device. */
        val validationErrors = AtomicInteger()

        val validationWarnings = AtomicInteger()

        fun validationRequested(
            property: String? = System.getProperty("skate.vk.validation"),
            env: String? = System.getenv("SKATE_VK_VALIDATION"),
        ): Boolean = (property ?: env)?.trim()?.lowercase() in setOf("1", "true", "on", "yes")

        fun create(window: Long = NULL, validation: Boolean = validationRequested()): VkCore = stackPush().use { s ->
            val layer = validation && hasLayer(s, VALIDATION_LAYER)
            if (validation && !layer) validationLog.warning("Vulkan validation requested but $VALIDATION_LAYER is not installed")
            val app = VkApplicationInfo.calloc(s).`sType$Default`()
                .pApplicationName(s.UTF8("Skate")).pEngineName(s.UTF8("Skate")).apiVersion(VK_API_VERSION_1_1)
            val info = VkInstanceCreateInfo.calloc(s).`sType$Default`().pApplicationInfo(app)
            val extensions = ArrayList<Long>()
            if (window != NULL) {
                val required = checkNotNull(glfwGetRequiredInstanceExtensions()) { "GLFW found no Vulkan loader or surface support" }
                for (i in 0 until required.remaining()) extensions += required[i]
            }
            if (layer) {
                info.ppEnabledLayerNames(s.pointers(s.UTF8(VALIDATION_LAYER)))
                extensions += memAddress(s.UTF8(VK_EXT_DEBUG_UTILS_EXTENSION_NAME))
                info.pNext(messengerInfo(s).address())
            }
            if (extensions.isNotEmpty()) {
                val names = s.mallocPointer(extensions.size)
                extensions.forEach { names.put(it) }
                info.ppEnabledExtensionNames(names.flip())
            }
            val pInstance = s.mallocPointer(1)
            vk(vkCreateInstance(info, null, pInstance), "vkCreateInstance")
            val instance = VkInstance(pInstance[0], info)
            val messenger = if (layer) messenger(s, instance) else NULL
            val surface = if (window == NULL) VK_NULL_HANDLE else {
                val p = s.mallocLong(1)
                vk(glfwCreateWindowSurface(instance, window, null, p), "glfwCreateWindowSurface")
                p[0]
            }

            val count = s.mallocInt(1)
            vkEnumeratePhysicalDevices(instance, count, null)
            check(count[0] > 0) { "No Vulkan physical device" }
            val devices = s.mallocPointer(count[0])
            vkEnumeratePhysicalDevices(instance, count, devices)
            var chosen: VkPhysicalDevice? = null
            var family = -1
            for (i in 0 until count[0]) {
                val candidate = VkPhysicalDevice(devices[i], instance)
                val f = graphicsFamily(s, candidate, surface)
                if (f >= 0) { chosen = candidate; family = f; break }
            }
            val physical = checkNotNull(chosen) { "No Vulkan device with a graphics queue" + if (surface != VK_NULL_HANDLE) " that presents to the window" else "" }

            val props = VkPhysicalDeviceProperties.calloc(s)
            vkGetPhysicalDeviceProperties(physical, props)
            val supported = VkPhysicalDeviceFeatures.calloc(s)
            vkGetPhysicalDeviceFeatures(physical, supported)
            val features = VkPhysicalDeviceFeatures.calloc(s)
                .depthClamp(supported.depthClamp())
                .samplerAnisotropy(supported.samplerAnisotropy())
                .wideLines(supported.wideLines())
                .textureCompressionBC(supported.textureCompressionBC())

            val queueInfo = VkDeviceQueueCreateInfo.calloc(1, s)
            queueInfo[0].`sType$Default`().queueFamilyIndex(family).pQueuePriorities(s.floats(1f))
            val deviceInfo = VkDeviceCreateInfo.calloc(s).`sType$Default`().pQueueCreateInfos(queueInfo).pEnabledFeatures(features)
            val deviceExtensions = ArrayList<String>()
            if (surface != VK_NULL_HANDLE) deviceExtensions += VK_KHR_SWAPCHAIN_EXTENSION_NAME
            if (supportsDepthClipControl(s, physical, props.apiVersion())) {
                deviceExtensions += VK_EXT_DEPTH_CLIP_CONTROL_EXTENSION_NAME
                val clipControl = VkPhysicalDeviceDepthClipControlFeaturesEXT.calloc(s).`sType$Default`()
                deviceInfo.pNext(clipControl.depthClipControl(true))
            }
            if (DEPTH_RESOLVE_EXTENSIONS.all { hasExtension(physical, it) }) {
                deviceExtensions += DEPTH_RESOLVE_EXTENSIONS
            }
            if (deviceExtensions.isNotEmpty()) {
                val names = s.mallocPointer(deviceExtensions.size)
                deviceExtensions.forEach { names.put(s.UTF8(it)) }
                deviceInfo.ppEnabledExtensionNames(names.flip())
            }
            val pDevice = s.mallocPointer(1)
            vk(vkCreateDevice(physical, deviceInfo, null, pDevice), "vkCreateDevice")
            val device = VkDevice(pDevice[0], physical, deviceInfo, VK_API_VERSION_1_1)
            val pQueue = s.mallocPointer(1)
            vkGetDeviceQueue(device, family, 0, pQueue)

            val poolInfo = VkCommandPoolCreateInfo.calloc(s).`sType$Default`()
                .queueFamilyIndex(family).flags(VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT)
            val pPool = s.mallocLong(1)
            vk(vkCreateCommandPool(device, poolInfo, null, pPool), "vkCreateCommandPool")

            val limits = props.limits()
            VkCore(
                instance, physical, device, VkQueue(pQueue[0], device), family, pPool[0], messenger, surface, layer,
                props.deviceNameString(), props.apiVersion(),
                limits.maxImageDimension2D(), limits.maxImageArrayLayers(), limits.maxSamplerAnisotropy(),
                limits.minUniformBufferOffsetAlignment(),
                supported.depthClamp(), supported.samplerAnisotropy(), supported.wideLines(),
                limits.timestampComputeAndGraphics(),
                supported.textureCompressionBC(),
            )
        }

        private fun graphicsFamily(s: MemoryStack, device: VkPhysicalDevice, surface: Long): Int {
            val n = s.mallocInt(1)
            vkGetPhysicalDeviceQueueFamilyProperties(device, n, null)
            val families = VkQueueFamilyProperties.malloc(n[0], s)
            vkGetPhysicalDeviceQueueFamilyProperties(device, n, families)
            val present = s.mallocInt(1)
            for (i in 0 until n[0]) {
                if (families[i].queueFlags() and VK_QUEUE_GRAPHICS_BIT == 0) continue
                if (surface == VK_NULL_HANDLE) return i
                vkGetPhysicalDeviceSurfaceSupportKHR(device, i, surface, present)
                if (present[0] == VK_TRUE) return i
            }
            return -1
        }

        private fun supportsDepthClipControl(s: MemoryStack, device: VkPhysicalDevice, apiVersion: Int): Boolean {
            val listed = hasExtension(device, VK_EXT_DEPTH_CLIP_CONTROL_EXTENSION_NAME)
            if (apiVersion < VK_API_VERSION_1_1 || !listed) return false
            val feature = VkPhysicalDeviceDepthClipControlFeaturesEXT.calloc(s).`sType$Default`()
            vkGetPhysicalDeviceFeatures2(device, VkPhysicalDeviceFeatures2.calloc(s).`sType$Default`().pNext(feature))
            return feature.depthClipControl()
        }

        private fun hasExtension(device: VkPhysicalDevice, name: String): Boolean = stackPush().use { s ->
            val n = s.mallocInt(1)
            vkEnumerateDeviceExtensionProperties(device, null as String?, n, null)
            VkExtensionProperties.calloc(n[0]).use { found ->
                vkEnumerateDeviceExtensionProperties(device, null as String?, n, found)
                (0 until n[0]).any { found[it].extensionNameString() == name }
            }
        }

        private fun hasLayer(s: MemoryStack, name: String): Boolean {
            val n = s.mallocInt(1)
            vkEnumerateInstanceLayerProperties(n, null)
            if (n[0] == 0) return false
            val layers = VkLayerProperties.malloc(n[0], s)
            vkEnumerateInstanceLayerProperties(n, layers)
            return (0 until n[0]).any { layers[it].layerNameString() == name }
        }

        /** The RHI has no engine logger, so validation messages go to java.util.logging (stderr by default). */
        private val validationLog = Logger.getLogger("skate.rhi.vulkan")

        private val debugCallback = VkDebugUtilsMessengerCallbackEXT.create { severity, _, data, _ ->
            val message = VkDebugUtilsMessengerCallbackDataEXT.create(data).pMessageString()
            if (severity >= VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT) {
                validationErrors.incrementAndGet()
                validationLog.severe(message)
            } else {
                validationWarnings.incrementAndGet()
                validationLog.warning(message)
            }
            VK_FALSE
        }

        private fun messengerInfo(s: MemoryStack): VkDebugUtilsMessengerCreateInfoEXT =
            VkDebugUtilsMessengerCreateInfoEXT.calloc(s).`sType$Default`()
                .messageSeverity(VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT or VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT)
                .messageType(VK_DEBUG_UTILS_MESSAGE_TYPE_GENERAL_BIT_EXT or VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT or
                    VK_DEBUG_UTILS_MESSAGE_TYPE_PERFORMANCE_BIT_EXT)
                .pfnUserCallback(debugCallback)

        private fun messenger(s: MemoryStack, instance: VkInstance): Long {
            val p = s.mallocLong(1)
            vk(vkCreateDebugUtilsMessengerEXT(instance, messengerInfo(s), null, p), "vkCreateDebugUtilsMessengerEXT")
            return p[0]
        }
    }
}
