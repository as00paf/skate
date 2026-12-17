package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.BlitMask
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.TextureType
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class GlPassOpsTest {
    private val api = mockk<GlApi>(relaxed = true)
    private val state = GlStateCache(GlApiStateOps(api))
    private val pass = GlPassOps(api, state)

    private class Target(override val fbo: Int, override val width: Int, override val height: Int) : GlTarget {
        val layers = ArrayList<Int>()
        override fun attachLayer(layer: Int) {
            layers += layer
        }
    }

    @Test
    fun BeginPass_BindsTheTargetAndAttachesTheLayer_BeforeTheViewport() {
        val target = Target(4, 64, 32)
        pass.beginPass(target, 2, null, null)
        verifyOrder {
            api.bindFramebuffer(Gl.FRAMEBUFFER, 4)
            api.viewport(0, 0, 64, 32)
        }
        assertEquals(listOf(2), target.layers)
    }

    @Test
    fun BackBufferPass_NeedsAViewport() {
        assertThrows<IllegalArgumentException> { pass.beginPass(null, 0, null, null) }
        pass.beginPass(null, 0, null, IntRect(1, 2, 3, 4))
        verify { api.viewport(1, 2, 3, 4) }
    }

    @Test
    fun Clear_IsALoadOp_WholeAttachmentWithDepthWritesOn() {
        state.setScissor(0, 0, 8, 8)
        state.setDepthWrite(false)
        pass.beginPass(Target(4, 8, 8), 0, ClearValues(floatArrayOf(0.1f, 0.2f, 0.3f, 1f), 1f), null)
        verifyOrder {
            api.clearColor(0.1f, 0.2f, 0.3f, 1f)
            api.depthMask(true)
            api.disable(Gl.SCISSOR_TEST)
            api.clear(Gl.COLOR_BUFFER_BIT or Gl.DEPTH_BUFFER_BIT)
        }
    }

    @Test
    fun ClearDepth_IsSetOnlyWhenItChanges_AndAgainAfterReset() {
        val target = Target(4, 8, 8)
        repeat(2) { pass.beginPass(target, 0, ClearValues(depth = 0f), null) }
        pass.beginPass(target, 0, ClearValues(depth = 1f), null)
        verify(exactly = 1) { api.clearDepthf(0f) }
        verify(exactly = 1) { api.clearDepthf(1f) }
        pass.reset()
        pass.beginPass(target, 0, ClearValues(depth = 0f), null)
        verify(exactly = 2) { api.clearDepthf(0f) }
    }

    @Test
    fun EmptyClear_ClearsNothing() {
        pass.beginPass(Target(4, 8, 8), 0, ClearValues(), null)
        verify(exactly = 0) { api.clear(any()) }
    }

    @Test
    fun Draws_UseThePipelinesTopology_AndIndexOffsetsInBytes() {
        pass.mode = Gl.LINES
        pass.draw(6, 3, 1)
        pass.draw(6, 0, 4)
        pass.drawIndexed(12, 5, 1)
        pass.drawIndexed(12, 0, 2)
        verify { api.drawArrays(Gl.LINES, 3, 6) }
        verify { api.drawArraysInstanced(Gl.LINES, 0, 6, 4) }
        verify { api.drawElements(Gl.LINES, 12, Gl.UNSIGNED_INT, 20L) }
        verify { api.drawElementsInstanced(Gl.LINES, 12, Gl.UNSIGNED_INT, 0L, 2) }
    }

    @Test
    fun UniformBuffer_WholeBufferBindsTheBase_ARangeRunsToTheEnd() {
        pass.setUniformBuffer(1, 9, 256, 0, -1)
        pass.setUniformBuffer(2, 9, 256, 64, -1)
        pass.setUniformBuffer(3, 9, 256, 0, 32)
        verify { api.bindBufferBase(Gl.UNIFORM_BUFFER, 1, 9) }
        verify { api.bindBufferRange(Gl.UNIFORM_BUFFER, 2, 9, 64, 192) }
        verify { api.bindBufferRange(Gl.UNIFORM_BUFFER, 3, 9, 0, 32) }
    }

    @Test
    fun Blit_DefaultsToWholeTargets_AndUnbindsAfter() {
        pass.blit(Target(4, 64, 32), Target(5, 16, 8), null, null, Filter.LINEAR, BlitMask.COLOR)
        verifyOrder {
            api.bindFramebuffer(Gl.READ_FRAMEBUFFER, 4)
            api.bindFramebuffer(Gl.DRAW_FRAMEBUFFER, 5)
            api.blitFramebuffer(0, 0, 64, 32, 0, 0, 16, 8, Gl.COLOR_BUFFER_BIT, Gl.LINEAR)
            api.bindFramebuffer(Gl.FRAMEBUFFER, 0)
        }
    }

    @Test
    fun Blit_ToTheBackBuffer_UsesTheDestinationRect() {
        val src = Target(4, 64, 32)
        pass.blit(src, null, IntRect(1, 2, 10, 10), IntRect(5, 6, 20, 20), Filter.NEAREST, BlitMask.COLOR)
        verify { api.bindFramebuffer(Gl.DRAW_FRAMEBUFFER, 0) }
        verify { api.blitFramebuffer(1, 2, 11, 12, 5, 6, 25, 26, Gl.COLOR_BUFFER_BIT, Gl.NEAREST) }
    }

    @Test
    fun Blit_RefusesWhatGlWouldDropSilently() {
        val src = Target(4, 8, 8)
        assertThrows<IllegalArgumentException> { pass.blit(src, null, null, null, Filter.NEAREST, BlitMask.COLOR) }
        val dst = Target(5, 8, 8)
        assertThrows<IllegalArgumentException> { pass.blit(src, dst, null, null, Filter.LINEAR, BlitMask.DEPTH) }
        assertThrows<IllegalArgumentException> {
            pass.blit(src, dst, null, null, Filter.LINEAR_MIPMAP_LINEAR, BlitMask.COLOR)
        }
        verify(exactly = 0) {
            api.blitFramebuffer(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun TextureKinds_BindTheirTargets() {
        val bindings = GlPassOps.bindings(api)
        bindings.bindTexture(0, 3, GlPassOps.textureKind(TextureType.CUBE))
        bindings.bindTexture(1, 4, GlPassOps.textureKind(TextureType.TEXTURE_2D_ARRAY))
        verify { api.bindTexture(Gl.TEXTURE_CUBE_MAP, 3) }
        verify { api.bindTexture(Gl.TEXTURE_2D_ARRAY, 4) }
        assertEquals(Gl.COLOR_BUFFER_BIT or Gl.DEPTH_BUFFER_BIT, GlPassOps.blitBits(BlitMask.COLOR_DEPTH))
    }
}
