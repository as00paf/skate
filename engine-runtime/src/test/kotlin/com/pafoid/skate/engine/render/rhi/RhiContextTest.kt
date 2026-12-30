package com.pafoid.skate.engine.render.rhi

import com.pafoid.skate.engine.assets.loaders.TextureLoader
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture

class RhiContextTest {
    @AfterEach
    fun tearDown() { RhiContext.device = null }

    @Test
    fun AWorkerHasNoDevice_ButDecodesIntoTheFormatsOfTheWindowsDevice() {
        val device = device(BlockFormat.ASTC_4X4)
        RhiContext.device = device

        assertNull(onWorker { RhiContext.device })
        assertEquals(setOf(BlockFormat.ASTC_4X4), onWorker { TextureLoader().blockFormats() })
        assertSame(device, RhiContext.require())
    }

    @Test
    fun AWorkerWithoutADevice_CannotTakeTheWindowsDeviceAway() {
        val device = device()
        RhiContext.device = device

        onWorker { RhiContext.device = null }

        assertSame(device, RhiContext.device)
        assertSame(device.caps, RhiContext.caps)
        RhiContext.device = null
        assertNull(RhiContext.caps)
    }

    private fun device(vararg blocks: BlockFormat): RhiDevice = mockk {
        every { caps } returns RhiCaps("fake", "fake", "0", 4096, 256, 16f, false, blockFormats = blocks.toSet())
    }

    private fun <T> onWorker(body: () -> T): T = CompletableFuture.supplyAsync(body).get()
}
