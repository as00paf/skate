package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.CullMode
import com.pafoid.skate.engine.render.rhi.DepthState
import com.pafoid.skate.engine.render.rhi.PipelineState
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.assertAsyncReadbackEqualsReadPixels
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertEquals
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

@GpuTest
class GlAsyncReadbackGpuTest {
    @Test
    fun AsyncReadback_EqualsReadPixels_WhateverIsDrawnNext() {
        assumeTrue(glfwInit(), "no GLFW")
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(16, 16, "readback", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        try {
            compare(device)
            assertEquals(GL_NO_ERROR, glGetError())
        } finally {
            runCatching { device.close() }
            RhiContext.device = null
            glfwDestroyWindow(window)
        }
    }

    private fun compare(device: OpenGlDevice) {
        val corners = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f)
        val quad = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, corners)
        val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0, 1, 2, 2, 3, 0))
        val binding = VertexBinding(8, listOf(VertexAttribute(0, AttributeType.VEC2, 0)))
        val layout = device.createVertexLayout(VertexLayoutDesc(listOf(binding)))
        val input = device.createVertexInput(layout, listOf(quad), indices)
        val shader = device.createShader(ShaderDesc("gradient", VERTEX, GRADIENT))
        val state = PipelineState(depth = DepthState.DISABLED, cull = CullMode.NONE)
        val pipeline = device.createPipeline(state.desc(shader, layout))
        val targets = listOf(PixelFormat.RGBA8, PixelFormat.RGBA16F).map { format ->
            device.createRenderTarget(RenderTargetDesc(WIDTH, HEIGHT, colors = listOf(format), depth = null)) to format
        }
        assertAsyncReadbackEqualsReadPixels(device, draw = {
            for ((target, _) in targets) {
                device.beginFrame()
                val cmd = device.commandList()
                cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), 1f))
                cmd.setPipeline(pipeline)
                cmd.setVertexInput(input)
                cmd.drawIndexed(6)
                cmd.endPass()
                device.endFrame()
            }
        }, targets)
        (targets.map { it.first } + listOf(pipeline, input, quad, indices, shader, layout)).forEach { it.close() }
    }

    private companion object {
        const val WIDTH = 33
        const val HEIGHT = 18

        val VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec2 aPos;
            |void main() {
            |    gl_Position = vec4(aPos, 0.0, 1.0);
            |}
            |""".trimMargin()

        val GRADIENT = """
            |#version 330 core
            |out vec4 color;
            |void main() {
            |    color = vec4(gl_FragCoord.x / 40.0, gl_FragCoord.y / 20.0, fract(gl_FragCoord.x * 0.37), 0.5);
            |}
            |""".trimMargin()
    }
}
