package com.pafoid.skate.editor.capture

import com.pafoid.skate.engine.render.capture.StreamingSettler
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.lang.reflect.Proxy

/**
 * CLI-29: the render host's device is [RhiContext.device] only while its render thread works, so a headless run on
 * the caller's thread after a capture sees no device and makes no GL calls.
 */
class GlRenderHostDeviceTest {
    @AfterEach
    fun reset() { RhiContext.device = null }

    @Test
    fun DeviceIsCurrentDuringTheBody_AndGoneAfter() {
        val host = device()
        val during = GlRenderHost.lendingDevice(host) { RhiContext.device }
        assertSame(host, during)
        assertNull(RhiContext.device, "a headless run after the capture must see no device")
    }

    @Test
    fun ADeviceCreatedInTheBody_IsGoneAfter() {
        // The first capture opens the window, whose device sets RhiContext.device itself
        GlRenderHost.lendingDevice(null) { RhiContext.device = device() }
        assertNull(RhiContext.device)
    }

    @Test
    fun AFailingBody_StillPutsBackTheDeviceFromBefore() {
        val outside = device()
        RhiContext.device = outside
        assertThrows<IllegalStateException> { GlRenderHost.lendingDevice(device()) { error("capture failed") } }
        assertSame(outside, RhiContext.device)
    }

    @Test
    fun TimeoutMessage_NamesFrameSecondsAndDetail() {
        assertEquals(
            "Terrain streaming did not settle within 30 s after frame 12 (Island: 2 loading): " +
                "this and later shots may differ from run to run",
            GlRenderHost.timeoutMessage(12, StreamingSettler.DEFAULT_TIMEOUT_NANOS, "Island: 2 loading"),
        )
    }

    private fun device(): RhiDevice = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(RhiDevice::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.get(0)
            "toString" -> "fake device"
            else -> throw UnsupportedOperationException(method.name)
        }
    } as RhiDevice
}
