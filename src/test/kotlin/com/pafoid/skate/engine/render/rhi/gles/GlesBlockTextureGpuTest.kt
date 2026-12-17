package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.assets.cooked.Astc
import com.pafoid.skate.engine.assets.cooked.Etc2
import com.pafoid.skate.engine.assets.cooked.Ktx2
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BlockFormat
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
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import java.nio.ByteBuffer

/**
 * Cooked KTX2 levels uploaded as they are and read back texel by texel (texelFetch into an RGBA8 target of the level's
 * size) match the engine's own decoders, so the desktop fallback and the GPU show the same texels.
 */
@GpuTest
class GlesBlockTextureGpuTest {
    private var window = 0L

    @BeforeEach
    fun setUp() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        GlesTestContext.errors.clear()
        window = GlesTestContext.createWindow()
    }

    @AfterEach
    fun tearDown() {
        RhiContext.device = null
        if (window != 0L) glfwDestroyWindow(window)
        GlesTestContext.unloadFunctions()
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES context")
    }

    @Test
    fun Astc_EveryLevel_MatchesAstcDecode() {
        val device = GlesDevice.create(LwjglGlesApi)
        assumeTrue(BlockFormat.ASTC_4X4 in device.caps.blockFormats, "no ASTC on ${device.caps.renderer}")
        assertLevelsMatch(device, cook(TextureCooker.Format.ASTC, alpha = true))
    }

    @Test
    fun Etc2Rgba_EveryLevel_MatchesEtc2Decode() {
        val device = GlesDevice.create(LwjglGlesApi)
        val image = cook(TextureCooker.Format.ETC2, alpha = true)
        assertEquals(Ktx2.ETC2_RGBA8_UNORM, image.vkFormat)
        assertLevelsMatch(device, image)
    }

    @Test
    fun Etc2Rgb_EveryLevel_MatchesEtc2Decode() {
        val device = GlesDevice.create(LwjglGlesApi)
        val image = cook(TextureCooker.Format.ETC2, alpha = false)
        assertEquals(Ktx2.ETC2_RGB8_UNORM, image.vkFormat)
        assertLevelsMatch(device, image)
    }

    @Test
    fun Etc2_AfterContextLoss_StillMatchesEtc2Decode() {
        val device = GlesDevice.create(LwjglGlesApi)
        val image = cook(TextureCooker.Format.ETC2, alpha = true)
        val texture = upload(device, image)
        device.onContextLost()
        glfwDestroyWindow(window)
        window = GlesTestContext.createWindow()
        device.restore()
        Readback(device).use { readback ->
            for (level in image.levels.indices) {
                assertTexels(image, decode(image, level), readback.read(texture, level, image.levelWidth(level), image.levelHeight(level)), "level $level")
            }
        }
        texture.close()
    }

    private fun assertLevelsMatch(device: GlesDevice, image: Ktx2.Image) {
        val texture = upload(device, image)
        Readback(device).use { readback ->
            for (level in image.levels.indices) {
                val w = image.levelWidth(level)
                val h = image.levelHeight(level)
                assertTexels(image, decode(image, level), readback.read(texture, level, w, h), "level $level (${w}x$h)")
            }
        }
        texture.close()
    }

    /**
     * ETC2 decodes to 8 bits exactly. ASTC LDR decodes to 16 bits, and the 8 bits a GPU writes depend on its decode
     * precision (fp16 by default, unorm8 with EXT_texture_compression_astc_decode_mode), so ASTC may differ by one.
     */
    private fun assertTexels(image: Ktx2.Image, expected: ByteArray, actual: ByteArray, message: String) {
        if (!Ktx2.isAstc(image.vkFormat)) return assertArrayEquals(expected, actual, message)
        assertEquals(expected.size, actual.size, message)
        val worst = expected.indices.maxOf { kotlin.math.abs((expected[it].toInt() and 0xFF) - (actual[it].toInt() and 0xFF)) }
        assertTrue(worst <= 1, "$message: a channel differs by $worst")
    }

    private fun upload(device: GlesDevice, image: Ktx2.Image): RhiTexture {
        val blocks = when {
            Ktx2.isAstc(image.vkFormat) -> BlockFormat.ASTC_4X4
            Ktx2.hasEtc2Alpha(image.vkFormat) -> BlockFormat.ETC2_RGBA8
            else -> BlockFormat.ETC2_RGB8
        }
        val texture = device.createTexture(TextureDesc(
            TextureType.TEXTURE_2D, if (image.srgb) PixelFormat.SRGBA8 else PixelFormat.RGBA8, image.width, image.height,
            mipLevels = image.levels.size, sampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST), blocks = blocks,
        ))
        image.levels.forEachIndexed { level, bytes ->
            texture.uploadBlocks(level, ByteBuffer.allocateDirect(bytes.size).put(bytes).flip())
            val upload = "upload of level $level as $blocks on ${device.caps.renderer}"
            assertEquals(Gl.NO_ERROR, LwjglGlesApi.getError(), upload)
        }
        return texture
    }

    private fun decode(image: Ktx2.Image, level: Int): ByteArray {
        val w = image.levelWidth(level)
        val h = image.levelHeight(level)
        return if (Ktx2.isAstc(image.vkFormat)) Astc.decode(image.levels[level], w, h)
        else Etc2.decode(image.levels[level], w, h, Ktx2.hasEtc2Alpha(image.vkFormat))
    }

    /** Draws one texture level into an RGBA8 target of its size; row 0 is the texture's first row. */
    private class Readback(private val device: GlesDevice) : AutoCloseable {
        private val quad = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f))
        private val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0, 1, 2, 2, 3, 0))
        private val layout = device.createVertexLayout(VertexLayoutDesc(listOf(VertexBinding(8, listOf(VertexAttribute(0, AttributeType.VEC2, 0))))))
        private val input = device.createVertexInput(layout, listOf(quad), indices)
        private val shader = device.createShader(ShaderDesc("fetch", VERTEX, FRAGMENT)).also { it.parameters().set("uSource", 0) }
        private val pipeline = device.createPipeline(PipelineState(depth = DepthState.DISABLED, cull = CullMode.NONE).desc(shader, layout))

        fun read(texture: RhiTexture, level: Int, width: Int, height: Int): ByteArray {
            val target = device.createRenderTarget(RenderTargetDesc(width, height, depth = null))
            try {
                device.beginFrame()
                val cmd = device.commandList()
                cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), 1f))
                cmd.setPipeline(pipeline)
                shader.parameters().set("uLevel", level)
                cmd.setVertexInput(input)
                cmd.setTexture(0, texture)
                cmd.drawIndexed(6)
                cmd.endPass()
                device.endFrame()
                val pixels = ByteBuffer.allocateDirect(width * height * 4)
                device.readPixels(target, 0, IntRect(0, 0, width, height), PixelFormat.RGBA8, pixels)
                return ByteArray(width * height * 4).also { pixels.get(it) }
            } finally {
                target.close()
            }
        }

        override fun close() {
            listOf(pipeline, input, quad, indices, shader).forEach { it.close() }
        }
    }

    private companion object {
        const val WIDTH = 20
        const val HEIGHT = 12

        /** Gradients with a hard edge, so blocks pick different endpoints and modes; non-multiple-of-4 lower levels. */
        fun cook(format: TextureCooker.Format, alpha: Boolean): Ktx2.Image {
            val rgba = ByteArray(WIDTH * HEIGHT * 4)
            for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
                val i = (y * WIDTH + x) * 4
                rgba[i] = (x * 255 / (WIDTH - 1)).toByte()
                rgba[i + 1] = (y * 255 / (HEIGHT - 1)).toByte()
                rgba[i + 2] = (if (x > y) 220 else 30).toByte()
                rgba[i + 3] = (if (alpha) (x + y) * 255 / (WIDTH + HEIGHT - 2) else 255).toByte()
            }
            val cooked = TextureCooker.cookAll(rgba, WIDTH, HEIGHT, TextureImportSettings(srgb = false, mipmaps = true), setOf(format))
            return Ktx2.decode(cooked.getValue(format))
        }

        val VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec2 aPos;
            |void main() {
            |    gl_Position = vec4(aPos, 0.0, 1.0);
            |}
            |""".trimMargin()

        val FRAGMENT = """
            |#version 330 core
            |uniform sampler2D uSource;
            |uniform int uLevel;
            |out vec4 color;
            |void main() {
            |    color = texelFetch(uSource, ivec2(gl_FragCoord.xy), uLevel);
            |}
            |""".trimMargin()
    }
}
