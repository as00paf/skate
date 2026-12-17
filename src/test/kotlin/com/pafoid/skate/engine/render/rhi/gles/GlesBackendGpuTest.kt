package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.assets.loaders.ShaderLoader
import com.pafoid.skate.engine.render.PickingTexture
import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BlendState
import com.pafoid.skate.engine.render.rhi.BufferDesc
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.CullMode
import com.pafoid.skate.engine.render.rhi.DepthState
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PipelineState
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.render.shader.ShaderFeature
import com.pafoid.skate.engine.render.shader.ShaderTemplates
import com.pafoid.skate.engine.utils.EntityIdEncoder
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@GpuTest
class GlesBackendGpuTest {
    private val windows = ArrayList<Long>()

    private fun window(): Long = GlesTestContext.createWindow().also { windows += it }

    @BeforeEach
    fun setUp() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        GlesTestContext.errors.clear()
    }

    @AfterEach
    fun tearDown() {
        RhiContext.device = null
        windows.forEach { glfwDestroyWindow(it) }
        windows.clear()
        GlesTestContext.unloadFunctions()
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES context")
    }

    @Test
    fun GlesDevice_ReportsAnEs32Context() {
        window()
        val device = GlesDevice.create(LwjglGlesApi)
        println("AND-2 GL ES device: ${device.caps}, ${device.features}")
        val (major, minor) = checkNotNull(parseGlesVersion(device.caps.version))
        assertTrue(major > 3 || (major == 3 && minor >= 2), device.caps.version)
        assertTrue(RhiContext.device === device)
    }

    @Test
    fun ContextLoss_RebuildsBuffersTexturesShadersAndTargets_AndRendersTheSameFrame() {
        val first = window()
        val device = GlesDevice.create(LwjglGlesApi)
        val scene = TestScene(device)
        val before = scene.render()
        assertTrue(before.toSet().size > 8, "the test frame is not flat")
        assertEquals(Gl.NO_ERROR, LwjglGlesApi.getError())

        // The old context goes away with everything in it; nothing is re-uploaded by the caller
        glfwDestroyWindow(first)
        windows -= first
        device.onContextLost()
        window()
        device.restore()
        val after = scene.render()

        assertEquals(Gl.NO_ERROR, LwjglGlesApi.getError())
        assertArrayEquals(before, after, "the frame after the context loss differs")
        assertTrue(device.liveObjects >= 7, "objects tracked: ${device.liveObjects}")
        scene.close()
        assertEquals(0, device.liveObjects, "closed resources stay registered")
    }

    @Test
    fun DepthClamp_KeepsGeometryBeyondTheNearPlane_WithAndWithoutTheExtension() {
        window()
        for (without in listOf(emptySet(), setOf(GlesFeatures.DEPTH_CLAMP))) {
            val device = GlesDevice.create(LwjglGlesApi, withoutExtensions = without)
            if (without.isEmpty() && !device.features.depthClamp) {
                println("AND-2: no EXT_depth_clamp on this driver; only the shader fallback is checked")
                continue
            }
            val clamped = clampProbe(device, clamp = true)
            val unclamped = clampProbe(device, clamp = false)
            val mode = if (device.features.depthClamp) "EXT_depth_clamp" else "shader fallback"
            assertTrue(clamped > 0, "$mode: the clamped triangle beyond the near plane was clipped")
            assertEquals(0, unclamped, "$mode: the unclamped triangle beyond the near plane was drawn")
        }
    }

    @Test
    fun EveryEngineShader_CompilesAndLinksOnGlEs() {
        window()
        compileEveryEngineShader(GlesDevice.create(LwjglGlesApi, withoutExtensions = setOf(GlesFeatures.DEPTH_CLAMP)))
    }

    @Test
    fun EveryEngineShader_CompilesAndLinksAs300Es() {
        window()
        val device = GlesDevice.create(LwjglGlesApi, withoutExtensions = BARE_ES30, forceEs30 = true)
        assertTrue(!device.features.es32 && !device.features.depthClamp)
        compileEveryEngineShader(device)
    }

    @Test
    fun Es30Path_EveryFloatTargetTier_RendersTheEs32Frame_AndSurvivesContextLoss() {
        window()
        fun reference(format: PixelFormat) = TestScene(GlesDevice.create(LwjglGlesApi), format).let { scene -> scene.render().also { scene.close() } }
        val floatReference = reference(PixelFormat.RGBA16F)
        // A fixed-point target clamps the scene's colours above 1 before blending, a float one after: compare like with like
        val fixedReference = reference(PixelFormat.RGBA8)
        val tiers = mapOf(
            "driver extensions" to emptySet(),
            "half float only" to setOf(GlesFeatures.COLOR_BUFFER_FLOAT, GlesFeatures.PACKED_FLOAT_TARGET),
            "packed float only" to setOf(GlesFeatures.COLOR_BUFFER_FLOAT, GlesFeatures.COLOR_BUFFER_HALF_FLOAT),
            "bare 3.0" to BARE_ES30,
        )
        for ((tier, without) in tiers) {
            val device = GlesDevice.create(LwjglGlesApi, withoutExtensions = without, forceEs30 = true)
            val scene = TestScene(device)
            val frame = scene.render()
            val reference = if (device.features.colorBufferHalfFloat || device.features.packedFloatTarget) floatReference else fixedReference
            // R11F_G11F_B10F in place of RGBA16F rounds the offscreen colours: a step or two
            val worst = frame.indices.maxOf { kotlin.math.abs((frame[it].toInt() and 0xFF) - (reference[it].toInt() and 0xFF)) }
            assertTrue(worst <= 3, "$tier (${device.features}): a channel differs from the 3.2 frame by $worst")
            val old = windows.last()
            glfwDestroyWindow(old)
            windows -= old
            device.onContextLost()
            window()
            device.restore()
            assertArrayEquals(frame, scene.render(), "$tier: the frame after the context loss differs")
            scene.close()
        }
    }

    @Test
    fun PickingId_RoundTripsExactly_WithAndWithoutFloatColorBuffers() {
        window()
        for ((path, without) in listOf("3.2" to emptySet(), "bare 3.0" to BARE_ES30)) {
            val device = GlesDevice.create(LwjglGlesApi, withoutExtensions = without, forceEs30 = without.isNotEmpty())
            val fragment = "#version 330 core\n" + File("assets/Shaders/picking_id.glsl").readText() +
                "\nuniform float uEntityId;\nout vec4 color;\nvoid main() { color = encodePickId(uEntityId); }\n"
            val shader = device.createShader(ShaderDesc("pick", CLAMP_VERTEX, fragment))
            val layout = device.createVertexLayout(VertexLayoutDesc(listOf(VertexBinding(12, listOf(VertexAttribute(0, AttributeType.VEC3, 0))))))
            val vertices = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(-1f, -1f, 0f, 3f, -1f, 0f, -1f, 3f, 0f))
            val input = device.createVertexInput(layout, listOf(vertices))
            // The picking passes draw with alpha blending (PipelineStates.SPRITES): alpha 1 must keep the bytes as written
            val state = PipelineState(depth = DepthState.DISABLED, blend = BlendState.ALPHA, cull = CullMode.NONE)
            val pipeline = device.createPipeline(state.desc(shader, layout))
            val picking = PickingTexture(N, N) { device }
            try {
                for (id in listOf(0, 1, 255, 256, 2047, 2049, 65_535, 65_536, 1_234_567, (1 shl 24) - 2)) {
                    shader.parameters().set("uEntityId", EntityIdEncoder.encode(id))
                    device.beginFrame()
                    val cmd = device.commandList()
                    cmd.beginPass(picking.target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), 1f))
                    cmd.setPipeline(pipeline)
                    cmd.setVertexInput(input)
                    cmd.draw(3)
                    cmd.endPass()
                    device.endFrame()
                    assertEquals(id, picking.readPixel(N / 2, N / 2), "$path (${device.features}): id $id")
                }
            } finally {
                pipeline.close(); input.close(); vertices.close(); shader.close(); picking.destroy()
            }
        }
    }

    private fun compileEveryEngineShader(device: GlesDevice) {
        val loader = ShaderLoader(device = { device })
        val failures = ArrayList<String>()
        fun load(name: String, vararg features: ShaderFeature) {
            runCatching { loader.loadShader("/shaders/$name", features.mapTo(HashSet()) { it.name }).destroy() }
                .onFailure { failures += "$name ${features.toList()}: ${it.message}\n${it.cause?.message.orEmpty()}" }
        }
        val files = File("assets/Shaders").listFiles { f -> f.extension == "glsl" && f.readText().contains("#type") }!!
        assertTrue(files.size >= 15, "found ${files.size} shaders")
        for (f in files.sortedBy { it.name }) load(f.name)
        for (features in VARIANTS) load(features.first, *features.second)
        val template = File.createTempFile("template", ".glsl").apply { writeText(ShaderTemplates.PBR_MATERIAL); deleteOnExit() }
        runCatching { loader.loadCustomShader(template.path).destroy() }.onFailure { failures += "PBR_MATERIAL template: ${it.message}" }
        assertTrue(failures.isEmpty(), failures.joinToString("\n\n"))
    }

    /** Triangle at NDC depth -2, in front of the near plane; returns how many pixels it covered. */
    private fun clampProbe(device: GlesDevice, clamp: Boolean): Int {
        val shader = device.createShader(ShaderDesc("clamp", CLAMP_VERTEX, SOLID_FRAGMENT))
        val layout = device.createVertexLayout(VertexLayoutDesc(listOf(VertexBinding(12, listOf(VertexAttribute(0, AttributeType.VEC3, 0))))))
        val vertices = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(-1f, -1f, -2f, 3f, -1f, -2f, -1f, 3f, -2f))
        val input = device.createVertexInput(layout, listOf(vertices))
        val state = PipelineState(depth = DepthState(test = true, write = true, func = CompareFunc.ALWAYS, clamp = clamp), cull = CullMode.NONE)
        val pipeline = device.createPipeline(state.desc(shader, layout))
        val target = device.createRenderTarget(RenderTargetDesc(N, N))
        try {
            device.beginFrame()
            val cmd = device.commandList()
            cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), 1f))
            cmd.setPipeline(pipeline)
            cmd.setVertexInput(input)
            cmd.draw(3)
            cmd.endPass()
            device.endFrame()
            val pixels = ByteBuffer.allocateDirect(N * N * 4)
            device.readPixels(target, 0, IntRect(0, 0, N, N), PixelFormat.RGBA8, pixels)
            return (0 until N * N).count { pixels.get(it * 4).toInt() != 0 }
        } finally {
            pipeline.close(); input.close(); vertices.close(); shader.close(); target.close()
        }
    }

    /** Touches every kind of resource the device rebuilds. */
    private class TestScene(private val device: GlesDevice, offscreenFormat: PixelFormat = PixelFormat.RGBA16F) {
        private val texture = device.createTexture(
            TextureDesc(TextureType.TEXTURE_2D, PixelFormat.SRGBA8, 16, 16, mipLevels = TextureDesc.fullMipChain(16, 16),
                sampler = SamplerDesc(Filter.LINEAR_MIPMAP_LINEAR, Filter.LINEAR, Wrap.CLAMP_TO_EDGE)),
        ).also { t ->
            t.upload(0, 0, bytes(16 * 16 * 4) { i -> (i * 7 + (i / 64) * 13).toByte() })
            t.generateMips()
        }
        private val array = device.createTexture(
            TextureDesc(TextureType.TEXTURE_2D_ARRAY, PixelFormat.RGBA8, 4, 4, layers = 2, sampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST)),
        ).also { t ->
            t.upload(0, 0, bytes(64) { 40 })
            t.upload(0, 1, bytes(64) { i -> if (i % 4 == 1) -1 else (i * 3).toByte() })
        }
        private val glyphs = device.createTexture(
            TextureDesc(TextureType.TEXTURE_2D, PixelFormat.R8, 8, 8, sampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST)),
        ).also { t ->
            // Storage-only texels are undefined, and the frame before the loss would sample them
            t.upload(0, 0, bytes(64) { 0 })
            t.uploadRegion(2, 3, 3, 2, bytes(6) { i -> (60 + 30 * i).toByte() })
        }
        private val block = device.createBuffer(BufferDesc(BufferUsage.UNIFORM, 16, BufferUpdate.DYNAMIC)).also {
            it.update(0, floatArrayOf(0.2f, 0.6f, 0.9f, 1f))
        }
        private val quad = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f))
        private val offsets = device.createBuffer(BufferUsage.INSTANCE, BufferUpdate.STREAM, floatArrayOf(0f, 0f, 0.25f, 0.1f))
        private val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0, 1, 2, 2, 3, 0))
        private val layout = device.createVertexLayout(
            VertexLayoutDesc(listOf(
                VertexBinding(8, listOf(VertexAttribute(0, AttributeType.VEC2, 0))),
                VertexBinding(8, listOf(VertexAttribute(1, AttributeType.VEC2, 0)), perInstance = true),
            )),
        )
        private val input = device.createVertexInput(layout, listOf(quad, offsets), indices)
        private val shader = device.createShader(ShaderDesc("scene", SCENE_VERTEX, SCENE_FRAGMENT)).also { s ->
            check(s.bindUniformBlock("Tint", 3))
            s.parameters().apply {
                set("uTexture", 0)
                set("uLayers", 1)
                set("uGlyphs", 2)
                set("uScale", 0.7f)
            }
        }
        private val blend = PipelineState(depth = DepthState.DISABLED, blend = BlendState.ALPHA, cull = CullMode.NONE)
        private val pipeline = device.createPipeline(blend.desc(shader, layout))
        private val offscreen = device.createRenderTarget(RenderTargetDesc(N, N, colors = listOf(offscreenFormat)))
        private val copyShader = device.createShader(ShaderDesc("copy", COPY_VERTEX, COPY_FRAGMENT)).also { it.parameters().set("uSource", 0) }
        private val copyPipeline = device.createPipeline(PipelineState(depth = DepthState.DISABLED, cull = CullMode.NONE).desc(copyShader, layout))
        private val target = device.createRenderTarget(RenderTargetDesc(N, N))

        fun render(): ByteArray {
            device.beginFrame()
            val cmd = device.commandList()
            cmd.beginPass(offscreen, clear = ClearValues(floatArrayOf(0.1f, 0f, 0.05f, 1f), 1f))
            cmd.setPipeline(pipeline)
            cmd.setVertexInput(input)
            cmd.setTexture(0, texture)
            cmd.setTexture(1, array)
            cmd.setTexture(2, glyphs)
            cmd.setUniformBuffer(3, block)
            cmd.drawIndexed(6, instances = 2)
            cmd.endPass()
            cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 1f), 1f))
            cmd.setPipeline(copyPipeline)
            cmd.setTexture(0, offscreen.colorTexture())
            cmd.drawIndexed(6)
            cmd.endPass()
            device.endFrame()
            val pixels = ByteBuffer.allocateDirect(N * N * 4)
            device.readPixels(target, 0, IntRect(0, 0, N, N), PixelFormat.RGBA8, pixels)
            return ByteArray(N * N * 4).also { pixels.get(it) }
        }

        fun close() {
            listOf(pipeline, copyPipeline, input, quad, offsets, indices, block, shader, copyShader, texture, array, glyphs, offscreen, target)
                .forEach { it.close() }
        }
    }

    private companion object {
        const val N = 32

        /** A GL ES 3.0 device with none of the extensions the backend can use. */
        val BARE_ES30 = setOf(
            GlesFeatures.COLOR_BUFFER_FLOAT, GlesFeatures.COLOR_BUFFER_HALF_FLOAT, GlesFeatures.PACKED_FLOAT_TARGET,
            GlesFeatures.DEPTH_CLAMP, GlesFeatures.TIMER_QUERY, GlesFeatures.ASTC_LDR, GlesFeatures.FLOAT_LINEAR,
        )

        fun bytes(size: Int, value: (Int) -> Byte): ByteBuffer =
            ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()).also { b -> for (i in 0 until size) b.put(value(i)) }.flip()

        val VARIANTS: List<Pair<String, Array<ShaderFeature>>> = listOf(
            "shadow.glsl" to arrayOf(ShaderFeature.ALPHA_TEST),
            "shader_3d_default.glsl" to arrayOf(ShaderFeature.WIND),
            "shader_3d_default.glsl" to arrayOf(ShaderFeature.WIND, ShaderFeature.SKINNED),
            "shader_3d_default.glsl" to arrayOf(ShaderFeature.SKINNED),
            "shadow.glsl" to arrayOf(ShaderFeature.WIND),
            "shadow.glsl" to arrayOf(ShaderFeature.WIND, ShaderFeature.ALPHA_TEST),
            "shader_3d_picking.glsl" to arrayOf(ShaderFeature.WIND),
            "water.glsl" to arrayOf(ShaderFeature.PICKING),
            "shader_3d_default.glsl" to arrayOf(ShaderFeature.INSTANCED),
            "shader_3d_default.glsl" to arrayOf(ShaderFeature.INSTANCED, ShaderFeature.WIND),
            "shader_3d_default.glsl" to arrayOf(ShaderFeature.IMPOSTOR, ShaderFeature.INSTANCED),
            "shadow.glsl" to arrayOf(ShaderFeature.INSTANCED),
            "shader_3d_picking.glsl" to arrayOf(ShaderFeature.INSTANCED),
            "terrain.glsl" to arrayOf(ShaderFeature.PICKING),
            "terrain.glsl" to arrayOf(ShaderFeature.DEPTH_ONLY),
        )

        val SCENE_VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec2 aPos;
            |layout(location = 1) in vec2 aOffset;
            |uniform float uScale;
            |out vec2 vUv;
            |void main() {
            |    vUv = aPos * 0.5 + 0.5;
            |    gl_Position = vec4(aPos * uScale + aOffset, 0.0, 1.0);
            |}
            |""".trimMargin()

        val SCENE_FRAGMENT = """
            |#version 330 core
            |in vec2 vUv;
            |uniform sampler2D uTexture;
            |uniform sampler2DArray uLayers;
            |uniform sampler2D uGlyphs;
            |layout(std140) uniform Tint { vec4 tint; };
            |out vec4 color;
            |void main() {
            |    vec4 base = texture(uTexture, vUv);
            |    vec4 layer = texture(uLayers, vec3(vUv, 1.0));
            |    float glyph = texture(uGlyphs, vUv).r;
            |    color = vec4(base.rgb * 0.5 + layer.rgb * 0.25 + tint.rgb * 0.25 + vec3(glyph), 0.8);
            |}
            |""".trimMargin()

        val COPY_VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec2 aPos;
            |out vec2 vUv;
            |void main() {
            |    vUv = aPos * 0.5 + 0.5;
            |    gl_Position = vec4(aPos, 0.0, 1.0);
            |}
            |""".trimMargin()

        val COPY_FRAGMENT = """
            |#version 330 core
            |in vec2 vUv;
            |uniform sampler2D uSource;
            |out vec4 color;
            |void main() {
            |    color = vec4(texture(uSource, vUv).rgb, 1.0);
            |}
            |""".trimMargin()

        val CLAMP_VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec3 aPos;
            |void main() {
            |    gl_Position = vec4(aPos, 1.0);
            |}
            |""".trimMargin()

        val SOLID_FRAGMENT = """
            |#version 330 core
            |out vec4 color;
            |void main() {
            |    color = vec4(1.0);
            |}
            |""".trimMargin()
    }
}
