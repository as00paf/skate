package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.CullMode
import com.pafoid.skate.engine.render.rhi.DepthState
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PipelineState
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.ShaderParams
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.opengl.GL11.GL_NO_ERROR
import org.lwjgl.opengl.GL11.glGetError
import java.nio.ByteBuffer

/** A 3D texture uploads every slice, binds as `sampler3D` and wraps along R as its sampler says. */
@GpuTest
class GlTexture3DGpuTest {
    @Test
    fun Texture3D_TexelFetch_ReadsEverySlice() {
        assumeTrue(glfwInit(), "no GLFW")
        withGl { device ->
            assertTrue(device.caps.texture3D)
            val volume = volume(device, SamplerDesc(Filter.NEAREST, Filter.NEAREST))
            for (slice in 0 until SIZE) {
                val pixels = render(device, volume, FETCH) { it.set("uSlice", slice) }
                for (y in 0 until SIZE) for (x in 0 until SIZE) {
                    val i = (y * SIZE + x) * 4
                    assertEquals(x * STEP, pixels[i].toInt() and 0xFF, "R at $x,$y slice $slice")
                    assertEquals(y * STEP, pixels[i + 1].toInt() and 0xFF, "G at $x,$y slice $slice")
                    assertEquals(slice * STEP, pixels[i + 2].toInt() and 0xFF, "B at $x,$y slice $slice")
                }
            }
            assertEquals(GL_NO_ERROR, glGetError())
            volume.close()
        }
    }

    @Test
    fun Texture3D_Sampler_WrapsAlongR() {
        assumeTrue(glfwInit(), "no GLFW")
        withGl { device ->
            val repeat = volume(device, SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.REPEAT))
            val wrapped = render(device, repeat, SAMPLE) { it.set("uZ", -0.3f) }
            assertEquals(2 * STEP, wrapped[2].toInt() and 0xFF, "z -0.3 repeats to 0.7, slice 2")

            repeat.setSampler(SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.CLAMP_TO_EDGE))
            val clamped = render(device, repeat, SAMPLE) { it.set("uZ", -0.3f) }
            assertEquals(0, clamped[2].toInt() and 0xFF, "z -0.3 clamps to slice 0")
            assertEquals(GL_NO_ERROR, glGetError())
            repeat.close()
        }
    }

    private fun volume(device: OpenGlDevice, sampler: SamplerDesc): RhiTexture {
        val desc = TextureDesc(TextureType.TEXTURE_3D, PixelFormat.RGBA8, SIZE, SIZE, sampler = sampler, depth = SIZE)
        val texture = device.createTexture(desc)
        val data = ByteBuffer.allocateDirect(SIZE * SIZE * SIZE * 4)
        for (z in 0 until SIZE) for (y in 0 until SIZE) for (x in 0 until SIZE) {
            data.put((x * STEP).toByte()).put((y * STEP).toByte()).put((z * STEP).toByte()).put(-1)
        }
        texture.upload(0, 0, data.flip())
        assertEquals(GL_NO_ERROR, glGetError(), "the 3D upload raised a GL error")
        return texture
    }

    private fun render(
        device: OpenGlDevice,
        texture: RhiTexture,
        fragment: String,
        params: (ShaderParams) -> Unit,
    ): ByteArray {
        val corners = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f)
        val quad = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, corners)
        val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0, 1, 2, 2, 3, 0))
        val binding = VertexBinding(8, listOf(VertexAttribute(0, AttributeType.VEC2, 0)))
        val layout = device.createVertexLayout(VertexLayoutDesc(listOf(binding)))
        val input = device.createVertexInput(layout, listOf(quad), indices)
        val shader = device.createShader(ShaderDesc("volume", VERTEX, fragment))
        val state = PipelineState(depth = DepthState.DISABLED, cull = CullMode.NONE)
        val pipeline = device.createPipeline(state.desc(shader, layout))
        val target = device.createRenderTarget(RenderTargetDesc(SIZE, SIZE, depth = null))
        try {
            device.beginFrame()
            val cmd = device.commandList()
            cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), 1f))
            cmd.setPipeline(pipeline)
            val p = shader.parameters()
            p.set("uVolume", 3)
            params(p)
            cmd.setVertexInput(input)
            cmd.setTexture(3, texture)
            cmd.drawIndexed(6)
            cmd.endPass()
            device.endFrame()
            val pixels = ByteBuffer.allocateDirect(SIZE * SIZE * 4)
            device.readPixels(target, 0, IntRect(0, 0, SIZE, SIZE), PixelFormat.RGBA8, pixels)
            return ByteArray(SIZE * SIZE * 4).also { pixels.get(it) }
        } finally {
            listOf(target, pipeline, input, quad, indices, shader, layout).forEach { it.close() }
        }
    }

    private fun withGl(block: (OpenGlDevice) -> Unit) {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(16, 16, "texture3d", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        try {
            block(device)
        } finally {
            runCatching { device.close() }
            RhiContext.device = null
            glfwDestroyWindow(window)
        }
    }

    private companion object {
        const val SIZE = 4
        const val STEP = 60

        val VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec2 aPos;
            |void main() {
            |    gl_Position = vec4(aPos, 0.0, 1.0);
            |}
            |""".trimMargin()

        val FETCH = """
            |#version 330 core
            |uniform sampler3D uVolume;
            |uniform int uSlice;
            |out vec4 color;
            |void main() {
            |    color = texelFetch(uVolume, ivec3(ivec2(gl_FragCoord.xy), uSlice), 0);
            |}
            |""".trimMargin()

        val SAMPLE = """
            |#version 330 core
            |uniform sampler3D uVolume;
            |uniform float uZ;
            |out vec4 color;
            |void main() {
            |    color = texture(uVolume, vec3(0.1, 0.1, uZ));
            |}
            |""".trimMargin()
    }
}
