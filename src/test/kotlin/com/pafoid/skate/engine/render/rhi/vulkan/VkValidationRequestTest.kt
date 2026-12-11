package com.pafoid.skate.engine.render.rhi.vulkan

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * QA-32: :testGpu passes `-Dskate.vk.validation` from SKATE_VK_VALIDATION (default true, VK-07), and the build queue sets
 * SKATE_VK_VALIDATION=0 on a host without the Khronos layer. That only turns validation off because the property wins
 * over the environment and reads "0" as off.
 */
class VkValidationRequestTest {

    @Test
    fun ValidationRequest_PropertyFromTheBuildQueueOffSwitch_TurnsItOff() {
        assertFalse(VkCore.validationRequested(property = "0", env = "1"))
        assertFalse(VkCore.validationRequested(property = "false", env = null))
    }

    @Test
    fun ValidationRequest_TestGpuDefault_TurnsItOn() {
        assertTrue(VkCore.validationRequested(property = "true", env = null))
        assertTrue(VkCore.validationRequested(property = " TRUE ", env = "0"))
    }

    @Test
    fun ValidationRequest_NeitherSet_IsOff() {
        assertFalse(VkCore.validationRequested(property = null, env = null))
        assertTrue(VkCore.validationRequested(property = null, env = "1"))
    }
}
