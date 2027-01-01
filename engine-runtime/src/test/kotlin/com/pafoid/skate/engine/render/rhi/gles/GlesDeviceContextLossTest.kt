package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BufferDesc
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.DepthState
import com.pafoid.skate.engine.render.rhi.PipelineState
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.PolygonOffset
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.ShaderCompileError
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GlesDeviceContextLossTest {
    private val api = FakeGlesApi()
    private val device = GlesDevice.create(api)

    @AfterEach
    fun tearDown() {
        RhiContext.device = null
    }

    private fun restoreInNewContext() {
        device.onContextLost()
        api.loseContext()
        device.restore()
    }

    private fun floats(vararg v: Float): ByteArray =
        ByteBuffer.allocate(v.size * 4).order(ByteOrder.nativeOrder()).also { b -> v.forEach { b.putFloat(it) } }.array()

    private fun direct(bytes: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).flip()

    @Test
    fun Create_BecomesTheContextDevice_AndRejectsGlEsBelow30() {
        assertSame(device, RhiContext.device)
        assertEquals(GlesDevice.BACKEND, device.caps.backend)
        val error = assertThrows<IllegalStateException> { GlesDevice.create(FakeGlesApi(version = "OpenGL ES 2.0 Fake")) }
        assertTrue(error.message.orFail().contains("3.0"), error.message)
        assertThrows<IllegalStateException> { GlesDevice.create(FakeGlesApi(version = "4.6.0 NVIDIA")) }
    }

    @Test
    fun Buffer_AfterContextLoss_HoldsItsLatestContents() {
        val buffer = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.DYNAMIC, floatArrayOf(1f, 2f, 3f, 4f)) as GlesBuffer
        buffer.update(4, floatArrayOf(9f))
        buffer.update(8, direct(floats(7f)))
        val old = buffer.id
        restoreInNewContext()
        assertNotEquals(old, buffer.id)
        assertArrayEquals(floats(1f, 9f, 7f, 4f), api.buffers.getValue(buffer.id))
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun IndexBuffer_UploadsThroughCopyWrite_AndKeepsItsIndicesAcrossLoss() {
        val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0, 1, 2)) as GlesBuffer
        restoreInNewContext()
        val expected = ByteBuffer.allocate(12).order(ByteOrder.nativeOrder()).putInt(0).putInt(1).putInt(2).array()
        assertArrayEquals(expected, api.buffers.getValue(indices.id))
    }

    @Test
    fun Buffer_UpdateOutsideItsSize_Throws() {
        val buffer = device.createBuffer(BufferDesc(BufferUsage.UNIFORM, 8))
        assertThrows<IllegalArgumentException> { buffer.update(4, floatArrayOf(1f, 2f)) }
    }

    @Test
    fun Texture_AfterContextLoss_ReuploadsLevelsLayersAndRegions_AndRegeneratesMips() {
        val texture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.R8, 4, 2, mipLevels = 3)) as GlesTexture
        texture.upload(0, 0, ByteBuffer.wrap(ByteArray(8) { it.toByte() }))
        texture.uploadRegion(1, 1, 2, 1, direct(byteArrayOf(50, 51)))
        texture.generateMips()
        val array = device.createTexture(TextureDesc(TextureType.TEXTURE_2D_ARRAY, PixelFormat.RGBA8, 1, 1, layers = 2)) as GlesTexture
        array.upload(0, 1, direct(byteArrayOf(1, 2, 3, 4)))

        restoreInNewContext()

        assertArrayEquals(byteArrayOf(0, 1, 2, 3, 4, 50, 51, 7), api.images[listOf(texture.id, Gl.TEXTURE_2D, 0, 0)])
        assertEquals(emptyList<String>(), api.stale)
        assertEquals(listOf(texture.id), api.mipmapsGenerated.filter { it == texture.id }.take(1))
        assertEquals(2, api.textureParameters[texture.id to Gl.TEXTURE_MAX_LEVEL])
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), api.images[listOf(array.id, Gl.TEXTURE_2D_ARRAY, 0, 1)])
        assertTrue(listOf(array.id, Gl.TEXTURE_2D_ARRAY, 0, 0) in api.images, "layer 0 storage is allocated again")
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun Texture_OnAnApiThatReadsHeapBuffers_IsRestoredFromItsOwnCopy_WithoutStaging() {
        api.readsHeapBuffers = true
        val texture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 2, 1)) as GlesTexture
        val pixels = ByteArray(8) { (it + 1).toByte() }
        texture.upload(0, 0, ByteBuffer.wrap(pixels))
        api.texImageDirect.clear()
        restoreInNewContext()
        assertEquals(listOf<Boolean?>(false), api.texImageDirect)
        assertArrayEquals(pixels, api.images[listOf(texture.id, Gl.TEXTURE_2D, 0, 0)])
    }

    @Test
    fun Texture_RegionsOfAnOddWidthTexture_AreRestoredWithFourByteAlignedRows() {
        val mask = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.R8, 3, 2)) as GlesTexture
        mask.upload(0, 0, null)
        mask.uploadRegion(0, 0, 3, 2, direct(byteArrayOf(1, 2, 3, 4, 5, 6)))
        restoreInNewContext()
        assertArrayEquals(byteArrayOf(1, 2, 3, 0, 4, 5, 6, 0), api.images[listOf(mask.id, Gl.TEXTURE_2D, 0, 0)])
    }

    @Test
    fun Texture_RegionIntoAFreshTexture_AllocatesLevel0First_AndSurvivesContextLoss() {
        val mask = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.R8, 4, 2)) as GlesTexture
        mask.uploadRegion(1, 0, 2, 2, direct(byteArrayOf(1, 2, 3, 4)))
        assertEquals(Gl.R8, api.internalFormats[listOf(mask.id, 0)], "level 0 has storage")
        assertTrue(listOf(mask.id, Gl.TEXTURE_2D, 0, 0) in api.images)
        restoreInNewContext()
        assertArrayEquals(byteArrayOf(0, 1, 2, 0, 0, 3, 4, 0), api.images[listOf(mask.id, Gl.TEXTURE_2D, 0, 0)])
    }

    @Test
    fun Texture_LevelUploadedAfterGenerating_IsRestoredAfterTheGeneratedChain() {
        val texture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 2, 2, mipLevels = 2)) as GlesTexture
        texture.upload(0, 0, direct(ByteArray(16) { 1 }))
        texture.generateMips()
        texture.upload(1, 0, direct(byteArrayOf(9, 9, 9, 9)))
        api.mipmapsGenerated.clear()
        restoreInNewContext()
        assertEquals(emptyList<Int>(), api.mipmapsGenerated, "no level is generated any more")
        assertArrayEquals(byteArrayOf(9, 9, 9, 9), api.images[listOf(texture.id, Gl.TEXTURE_2D, 1, 0)])
    }

    @Test
    fun Shader_AfterContextLoss_RelinksWithItsUniformsAndBlockBindings() {
        val shader = device.createShader(ShaderDesc("s", SOURCE, SOURCE)) as GlesShader
        val params = shader.parameters()
        params.set("uTexture", 3)
        params.set("uTint", 0.5f, 0.25f, 1f)
        params.setMatrix4("uModel", FloatArray(16) { it.toFloat() })
        params.set("missingUniform", 1f)
        assertTrue(shader.bindUniformBlock("Lights", 2))
        assertFalse(shader.bindUniformBlock("missingBlock", 1))
        val old = shader.program

        restoreInNewContext()

        val program = shader.program
        assertNotEquals(old, program)
        assertEquals("i3", api.uniforms[program to program * 100 + "uTexture".length])
        assertEquals("0.5 0.25 1.0", api.uniforms[program to program * 100 + "uTint".length])
        assertEquals("m${List(16) { it.toFloat() }}", api.uniforms[program to program * 100 + "uModel".length])
        assertEquals(2, api.blockBindings[program to "Lights".length])
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun Shader_IsTranslatedToGlslEs_AndReportsCompileErrors() {
        val shader = device.createShader(ShaderDesc("s", SOURCE, SOURCE)) as GlesShader
        assertTrue(api.sources.values.all { it.startsWith(GlslToGles.VERSION) }, "sources were not translated")
        assertFalse(shader.clampsInShader, "no clamping pipeline draws with it: it keeps early depth tests")
        api.failCompile = "BROKEN"
        val error = assertThrows<ShaderCompileError> { device.createShader(ShaderDesc("b", SOURCE, "$SOURCE\n// BROKEN")) }
        assertEquals("FRAGMENT", error.stage.name)
        assertEquals(1, api.live("program"))
        assertEquals(0, api.live("shader"), "stages are deleted with their program or on failure")
    }

    @Test
    fun VertexInputAndTarget_AfterContextLoss_PointAtTheRestoredObjects() {
        val vertices = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(0f, 0f, 0f)) as GlesBuffer
        val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0)) as GlesBuffer
        val layout = device.createVertexLayout(VertexLayoutDesc(listOf(VertexBinding(12, listOf(VertexAttribute(0, AttributeType.VEC3, 0))))))
        val input = device.createVertexInput(layout, listOf(vertices), indices) as GlesVertexInput
        val target = device.createRenderTarget(RenderTargetDesc(4, 4, colors = listOf(PixelFormat.RGBA8, PixelFormat.RGB32F), layers = 2)) as GlesRenderTarget
        val color = target.colorTexture(1)

        restoreInNewContext()

        assertEquals(vertices.id, api.vertexArrays.getValue(input.vao)[0])
        assertEquals(indices.id, api.elementBuffers[input.vao])
        assertSame(color, target.colorTexture(1), "callers keep the same texture objects")
        val attachments = api.framebuffers.getValue(target.fbo)
        assertEquals((color as GlesTexture).id, attachments[Gl.COLOR_ATTACHMENT0 + 1])
        assertEquals((target.depthTexture() as GlesTexture).id, attachments[Gl.DEPTH_ATTACHMENT])
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun MultisampledTarget_AfterContextLoss_HasNewRenderbuffers_AndFreesThem() {
        val target = device.createRenderTarget(RenderTargetDesc(4, 4, msaaSamples = 4)) as GlesRenderTarget
        assertEquals(2, api.live("renderbuffer"))

        restoreInNewContext()

        assertEquals(2, api.live("renderbuffer"))
        assertEquals(2, api.framebuffers.getValue(target.fbo).size)
        target.close()
        assertEquals(0, api.live("renderbuffer"))
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun Draw_AfterContextLoss_UsesOnlyNamesOfTheNewContext() {
        val shader = device.createShader(ShaderDesc("s", SOURCE, SOURCE))
        val layout = device.createVertexLayout(VertexLayoutDesc(listOf(VertexBinding(12, listOf(VertexAttribute(0, AttributeType.VEC3, 0))))))
        val vertices = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(0f, 0f, 0f))
        val input = device.createVertexInput(layout, listOf(vertices))
        val pipeline = device.createPipeline(PipelineState().desc(shader, layout))
        val target = device.createRenderTarget(RenderTargetDesc(4, 4))
        val texture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 1, 1))
        val timer = device.createTimer()
        fun frame() {
            device.beginFrame()
            val cmd = device.commandList()
            cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 1f), 0.5f))
            cmd.beginTimer(timer)
            cmd.setPipeline(pipeline)
            cmd.setVertexInput(input)
            cmd.setTexture(0, texture)
            cmd.draw(3)
            cmd.endTimer(timer)
            cmd.endPass()
            device.endFrame()
        }
        frame()
        restoreInNewContext()
        api.calls.clear()
        frame()
        assertEquals(emptyList<String>(), api.stale)
        assertTrue("clearDepth 0.5" in api.calls, "the new context's clear depth is set again: ${api.calls}")
        assertTrue(api.calls.any { it.startsWith("draw ${(shader as GlesShader).program} vao ${(input as GlesVertexInput).vao}") }, api.calls.toString())
    }

    @Test
    fun ContextLoss_WhileLost_NothingIsDeletedOrCreated_AndClosedResourcesStayClosed() {
        val kept = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(1f))
        val dropped = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 1, 1))
        device.onContextLost()
        api.loseContext()
        dropped.close()
        assertThrows<IllegalStateException> { device.createBuffer(BufferDesc(BufferUsage.VERTEX, 4)) }
        device.restore()
        assertEquals(1, device.liveObjects)
        assertEquals(1, api.live("buffer"))
        assertEquals(0, api.live("texture"))
        assertEquals(emptyList<String>(), api.stale)
        kept.close()
        assertEquals(0, api.live("buffer"))
    }

    @Test
    fun BeginPass_OnALayerOutOfRange_KeepsTheLostContentsFlag() {
        val target = device.createRenderTarget(RenderTargetDesc(4, 4, layers = 2)) as GlesRenderTarget
        restoreInNewContext()
        device.beginFrame()
        val cmd = device.commandList()

        assertThrows<IllegalArgumentException> { cmd.beginPass(target, layer = 2) }
        assertTrue(target.contentsLost, "a pass that never began must not mark the target as rendered")
        cmd.beginPass(target, layer = 1)
        cmd.endPass()
        device.endFrame()
        assertFalse(target.contentsLost)
    }

    @Test
    fun Shader_ProgramIsTheUniformWritersName_BeforeAndAfterContextLoss() {
        val shader = device.createShader(ShaderDesc("s", SOURCE, SOURCE)) as GlesShader
        assertEquals(shader.params.program, shader.program)
        restoreInNewContext()
        assertEquals(shader.params.program, shader.program)
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun Close_DropsLiveResources_SoTheirRetainedCopiesAreNotKept() {
        device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(1f))
        device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 1, 1))
        assertEquals(2, device.liveObjects)
        device.close()
        assertTrue(device.isClosed)
        assertEquals(0, device.liveObjects, "a closed device keeps nothing for a restore")
        assertEquals(null, RhiContext.device)
    }

    @Test
    fun DepthClampFallback_SetsTheShaderUniformPerPipeline() {
        val shader = device.createShader(ShaderDesc("s", SOURCE, SOURCE)) as GlesShader
        val layout = device.createVertexLayout(VertexLayoutDesc(listOf(VertexBinding(12, listOf(VertexAttribute(0, AttributeType.VEC3, 0))))))
        val plain = device.createPipeline(PipelineState().desc(shader, layout))
        assertFalse(shader.clampsInShader)
        shader.parameters().set("uTexture", 3)
        val casters = PipelineState(depth = DepthState(clamp = true), polygonOffset = PolygonOffset(1.5f, 2f))
        val clamped = device.createPipeline(casters.desc(shader, layout))
        val linked = shader.program
        device.createPipeline(casters.desc(shader, layout))
        assertEquals(linked, shader.program, "relinked once")
        assertEquals(1, api.live("program"), "the first program is deleted")
        assertEquals("i3", api.uniforms[linked to linked * 100 + "uTexture".length], "uniforms survive the relink")
        val offset = linked * 100 + GlslToGles.DEPTH_OFFSET_UNIFORM.length
        val location = shader.program * 100 + GlslToGles.DEPTH_CLAMP_UNIFORM.length
        device.commandList().setPipeline(clamped)
        assertEquals("i1", api.uniforms[shader.program to location])
        assertEquals("1.5 2.0", api.uniforms[linked to offset])
        device.commandList().setPipeline(plain)
        assertEquals("i0", api.uniforms[shader.program to location])
        assertEquals("0.0 0.0", api.uniforms[linked to offset])
        assertFalse(api.calls.any { it == "enable ${Gl.DEPTH_CLAMP}" }, "no extension: GL_DEPTH_CLAMP is never enabled")
    }

    @Test
    fun DepthClampExtension_EnablesTheCapability_AndLeavesShadersAlone() {
        val api = FakeGlesApi(extensions = listOf(GlesFeatures.DEPTH_CLAMP, GlesFeatures.TIMER_QUERY))
        val device = GlesDevice.create(api)
        assertTrue(device.caps.timerQueries)
        val shader = device.createShader(ShaderDesc("s", SOURCE, SOURCE)) as GlesShader
        assertFalse(shader.clampsInShader)
        assertFalse(api.sources.values.any { it.contains(GlslToGles.DEPTH_CLAMP_UNIFORM) })
        val layout = device.createVertexLayout(VertexLayoutDesc(listOf(VertexBinding(12, listOf(VertexAttribute(0, AttributeType.VEC3, 0))))))
        device.commandList().setPipeline(device.createPipeline(PipelineState(depth = DepthState(clamp = true)).desc(shader, layout)))
        assertTrue("enable ${Gl.DEPTH_CLAMP}" in api.calls, api.calls.toString())
        val timer = device.createTimer()
        device.commandList().beginTimer(timer)
        device.commandList().endTimer(timer)
        assertEquals(0xFFFF_FFFFL, timer.latestNs, "a 32-bit result reads unsigned")
    }

    private companion object {
        val SOURCE = """
            |#version 330 core
            |void main() {
            |    gl_Position = vec4(0.0);
            |}
            |""".trimMargin()
    }
}
