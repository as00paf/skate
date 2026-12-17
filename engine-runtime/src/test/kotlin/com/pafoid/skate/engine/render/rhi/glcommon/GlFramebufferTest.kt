package com.pafoid.skate.engine.render.rhi.glcommon

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class GlFramebufferTest {
    private val api = mockk<GlApi>(relaxed = true) {
        every { genFramebuffer() } returns FBO
        every { checkFramebufferStatus(Gl.FRAMEBUFFER) } returns Gl.FRAMEBUFFER_COMPLETE
    }

    @Test
    fun Create_AttachesEveryColorAndTheDepth_AndDrawsToAllColors() {
        val framebuffer = GlFramebuffer(api, layered = false)
        framebuffer.create(intArrayOf(5, 6), depth = 7, label = "target")
        assertEquals(FBO, framebuffer.fbo)
        verifyOrder {
            api.bindFramebuffer(Gl.FRAMEBUFFER, FBO)
            api.framebufferTexture2D(Gl.FRAMEBUFFER, Gl.COLOR_ATTACHMENT0, Gl.TEXTURE_2D, 5, 0)
            api.framebufferTexture2D(Gl.FRAMEBUFFER, Gl.COLOR_ATTACHMENT0 + 1, Gl.TEXTURE_2D, 6, 0)
            api.framebufferTexture2D(Gl.FRAMEBUFFER, Gl.DEPTH_ATTACHMENT, Gl.TEXTURE_2D, 7, 0)
            api.drawBuffers(intArrayOf(Gl.COLOR_ATTACHMENT0, Gl.COLOR_ATTACHMENT0 + 1))
            api.checkFramebufferStatus(Gl.FRAMEBUFFER)
            api.bindFramebuffer(Gl.FRAMEBUFFER, 0)
        }
    }

    @Test
    fun DepthOnly_DrawsAndReadsNoColor() {
        GlFramebuffer(api, layered = false).create(IntArray(0), depth = 7, label = "shadow")
        verify { api.drawBuffers(intArrayOf(Gl.NONE)) }
        verify { api.readBuffer(Gl.NONE) }
    }

    @Test
    fun SingleColor_KeepsGlsDefaultDrawBuffer() {
        GlFramebuffer(api, layered = false).create(intArrayOf(5), depth = 0, label = "color")
        verify(exactly = 0) { api.drawBuffers(any()) }
        verify(exactly = 0) { api.framebufferTexture2D(any(), Gl.DEPTH_ATTACHMENT, any(), any(), any()) }
    }

    @Test
    fun Incomplete_ThrowsWithTheStatus_AfterUnbinding() {
        every { api.checkFramebufferStatus(Gl.FRAMEBUFFER) } returns INCOMPLETE_ATTACHMENT
        val error = assertThrows<IllegalStateException> {
            GlFramebuffer(api, layered = false).create(intArrayOf(5), depth = 0, label = "hdr")
        }
        assertEquals("Framebuffer for hdr is not complete. Status: $INCOMPLETE_ATTACHMENT", error.message)
        verify { api.bindFramebuffer(Gl.FRAMEBUFFER, 0) }
    }

    @Test
    fun Layered_AttachesOneLayer_AndOnlyReattachesAnotherOne() {
        val framebuffer = GlFramebuffer(api, layered = true)
        framebuffer.create(IntArray(0), depth = 7, label = "cascades")
        framebuffer.attachLayer(0)
        framebuffer.attachLayer(2)
        verify(exactly = 1) { api.framebufferTextureLayer(Gl.FRAMEBUFFER, Gl.DEPTH_ATTACHMENT, 7, 0, 0) }
        verify(exactly = 1) { api.framebufferTextureLayer(Gl.FRAMEBUFFER, Gl.DEPTH_ATTACHMENT, 7, 0, 2) }
        assertEquals(2, framebuffer.attachedLayer)
    }

    @Test
    fun Lose_KeepsTheLayerForTheNextCreate_WhileDeleteStartsOver() {
        val framebuffer = GlFramebuffer(api, layered = true)
        framebuffer.create(IntArray(0), depth = 7, label = "cascades")
        framebuffer.attachLayer(3)
        framebuffer.lose()
        assertEquals(0, framebuffer.fbo)
        framebuffer.create(IntArray(0), depth = 9, label = "cascades")
        verify { api.framebufferTextureLayer(Gl.FRAMEBUFFER, Gl.DEPTH_ATTACHMENT, 9, 0, 3) }

        framebuffer.delete()
        verify { api.deleteFramebuffer(FBO) }
        assertEquals(0, framebuffer.attachedLayer)
        verify(exactly = 0) { api.deleteFramebuffer(0) }
    }

    @Test
    fun Delete_AfterTheContextIsGone_ForgetsTheNameWithoutACall() {
        val framebuffer = GlFramebuffer(api, layered = false)
        framebuffer.create(intArrayOf(5), depth = 0, label = "color")
        framebuffer.delete(deleteName = false)
        verify(exactly = 0) { api.deleteFramebuffer(any()) }
        assertEquals(0, framebuffer.fbo)
    }

    private companion object {
        const val FBO = 11
        const val INCOMPLETE_ATTACHMENT = 0x8CD6
    }
}
