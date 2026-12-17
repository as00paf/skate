package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PipelineState
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiCaps
import com.pafoid.skate.engine.render.rhi.ShaderCompileError
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.gles.FakeGlesApi
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The desktop backend on [FakeGlesApi]: it makes every GL call through its `GlApi`. */
class OpenGlDeviceFakeApiTest {
    private val api = FakeGlesApi()
    private val device = OpenGlDevice(api, RhiCaps(OpenGlDevice.BACKEND, "fake", "3.3", 4096, 256, 1f, false))
    private val layout = device.createVertexLayout(VertexLayoutDesc(listOf(VertexBinding(12, listOf(VertexAttribute(0, AttributeType.VEC3, 0))))))

    private fun floats(vararg v: Float): ByteArray =
        ByteBuffer.allocate(v.size * 4).order(ByteOrder.nativeOrder()).also { b -> v.forEach { b.putFloat(it) } }.array()

    @Test
    fun Draw_BindsThePipelinesProgramAndTheInputsVao() {
        val vertices = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, FloatArray(9))
        val input = device.createVertexInput(layout, listOf(vertices), null) as GlVertexInput
        val shader = device.createShader(ShaderDesc("solid", "void main() {}", "void main() {}")) as GlShader
        val pipeline = device.createPipeline(PipelineState().desc(shader, layout))
        val target = device.createRenderTarget(RenderTargetDesc(4, 4))
        val cmd = device.commandList()

        device.beginFrame()
        cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 1f), 1f))
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(input)
        cmd.draw(3)
        cmd.endPass()

        assertEquals("draw ${shader.program} vao ${input.vao}", api.calls.last { it.startsWith("draw") })
        assertEquals(mapOf(0 to (vertices as GlBuffer).id), api.vertexArrays.getValue(input.vao))
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun Buffers_UploadArraysAndFloatBuffers_ThroughTheApi() {
        val buffer = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.DYNAMIC, floatArrayOf(1f, 2f, 3f, 4f)) as GlBuffer
        buffer.update(4, floatArrayOf(9f))
        buffer.update(8, ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).putFloat(7f).flip().asFloatBuffer())
        assertArrayEquals(floats(1f, 9f, 7f, 4f), api.buffers.getValue(buffer.id))

        val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0, 1, 2)) as GlBuffer
        val expected = ByteBuffer.allocate(12).order(ByteOrder.nativeOrder()).putInt(0).putInt(1).putInt(2).array()
        assertArrayEquals(expected, api.buffers.getValue(indices.id))
    }

    @Test
    fun ShaderParams_SetEachChangedValueOnce_WithTheirProgramCurrent() {
        val shader = device.createShader(ShaderDesc("params", "void main() {}", "void main() {}")) as GlShader
        val params = shader.parameters()
        params.set("uTint", 1f, 0.5f)
        params.setMatrix4("uModel", FloatArray(16) { it.toFloat() })
        val location = api.uniforms.keys.single { it.second == shader.program * 100 + "uTint".length }
        assertEquals("1.0 0.5", api.uniforms[location])
        assertEquals(shader.program, api.currentProgram)
        api.uniforms.clear()
        params.set("uTint", 1f, 0.5f)
        assertTrue(api.uniforms.isEmpty(), "an unchanged value is not uploaded again")
    }

    @Test
    fun ShaderCompileError_DeletesTheShadersItCreated() {
        api.failCompile = "broken"
        val error = assertThrows<ShaderCompileError> { device.createShader(ShaderDesc("bad", "void main() {}", "broken")) }
        assertTrue(error.message.orEmpty().contains("fake"), error.message)
        assertEquals(0, api.live("shader"))
        assertEquals(0, api.live("program"))
    }

    @Test
    fun ClearDepth_IsSetOnlyWhenItChanges() {
        val target = device.createRenderTarget(RenderTargetDesc(4, 4))
        val cmd = device.commandList()
        repeat(2) {
            cmd.beginPass(target, clear = ClearValues(null, 0.5f))
            cmd.endPass()
        }
        assertEquals(listOf("clearDepth 0.5"), api.calls.filter { it.startsWith("clearDepth") })
    }

    @Test
    fun Textures_AllocateAndSample_OnTheBoundTexture() {
        val texture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.R8, 4, 2, mipLevels = 2)) as GlTexture
        texture.uploadRegion(1, 1, 2, 1, ByteBuffer.allocateDirect(2).put(byteArrayOf(5, 6)).flip())
        assertEquals(1, api.textureParameters[texture.id to Gl.TEXTURE_MAX_LEVEL])
        val image = api.images.getValue(listOf(texture.id, Gl.TEXTURE_2D, 0, 0))!!
        assertArrayEquals(byteArrayOf(5, 6), image.copyOfRange(5, 7))
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun ReadPixels_ReadsTheTargetsAttachmentInItsFormat() {
        val target = device.createRenderTarget(RenderTargetDesc(2, 2))
        api.framebufferBytes = byteArrayOf(1, 2, 3, 4)
        val out = ByteBuffer.allocateDirect(4)
        device.readPixels(target, 0, IntRect(0, 0, 1, 1), PixelFormat.RGBA8, out)
        assertEquals(Gl.RGBA to Gl.UNSIGNED_BYTE, api.lastRead)
        assertEquals(3.toByte(), out.get(2))
    }

    @Test
    fun TwoDevices_KeepTheirOwnCaches() {
        val other = OpenGlDevice(api, device.caps)
        val shader = device.createShader(ShaderDesc("a", "void main() {}", "void main() {}")) as GlShader
        device.programs.use(shader.program)
        api.useProgram(0)
        // The other device never saw that bind: its tracker still binds
        other.programs.use(shader.program)
        assertEquals(shader.program, api.currentProgram)
    }
}
