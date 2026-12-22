package com.pafoid.skate.engine.render.rhi

/** One target per format, each filled by [draw] with a gradient that differs in every row and column. */
class GradientTargets(private val device: RhiDevice, formats: List<PixelFormat>) : AutoCloseable {
    private val corners = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f)
    private val quad = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, corners)
    private val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0, 1, 2, 2, 3, 0))
    private val binding = VertexBinding(8, listOf(VertexAttribute(0, AttributeType.VEC2, 0)))
    private val layout = device.createVertexLayout(VertexLayoutDesc(listOf(binding)))
    private val input = device.createVertexInput(layout, listOf(quad), indices)
    private val shader = device.createShader(ShaderDesc("gradient", VERTEX, GRADIENT))
    private val state = PipelineState(depth = DepthState.DISABLED, cull = CullMode.NONE)
    private val pipeline = device.createPipeline(state.desc(shader, layout))

    val targets: List<Pair<RhiRenderTarget, PixelFormat>> = formats.map { format ->
        device.createRenderTarget(RenderTargetDesc(WIDTH, HEIGHT, colors = listOf(format), depth = null)) to format
    }

    /** One frame per target. */
    fun draw() {
        for ((target, _) in targets) {
            device.beginFrame()
            record(target)
            device.endFrame()
        }
    }

    /** Into the open frame. */
    fun record(target: RhiRenderTarget?) {
        val cmd = device.commandList()
        cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), 1f))
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(input)
        cmd.drawIndexed(6)
        cmd.endPass()
    }

    override fun close() =
        (targets.map { it.first } + listOf(pipeline, input, quad, indices, shader, layout)).forEach { it.close() }

    companion object {
        const val WIDTH = 33
        const val HEIGHT = 18

        private val VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec2 aPos;
            |void main() {
            |    gl_Position = vec4(aPos, 0.0, 1.0);
            |}
            |""".trimMargin()

        private val GRADIENT = """
            |#version 330 core
            |out vec4 color;
            |void main() {
            |    color = vec4(gl_FragCoord.x / 40.0, gl_FragCoord.y / 20.0, fract(gl_FragCoord.x * 0.37), 0.5);
            |}
            |""".trimMargin()
    }
}

/** [assertAsyncReadbackEqualsReadPixels] on an RGBA8 and an RGBA16F gradient. */
fun assertAsyncReadbackOfGradients(device: RhiDevice) =
    GradientTargets(device, listOf(PixelFormat.RGBA8, PixelFormat.RGBA16F)).use { gradients ->
        assertAsyncReadbackEqualsReadPixels(device, gradients::draw, gradients.targets)
    }
