package com.pafoid.skate.engine.render.rhi

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.ShaderLoader
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.RhiBackend
import com.pafoid.skate.engine.render.rhi.vulkan.VkRhiTexture
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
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
import org.lwjgl.opengl.EXTTextureCompressionS3TC.GL_COMPRESSED_RGBA_S3TC_DXT5_EXT
import org.lwjgl.opengl.EXTTextureSRGB.GL_COMPRESSED_SRGB_ALPHA_S3TC_DXT5_EXT
import org.lwjgl.opengl.GL11.GL_TEXTURE_2D
import org.lwjgl.opengl.GL11.GL_TEXTURE_INTERNAL_FORMAT
import org.lwjgl.opengl.GL11.glBindTexture
import org.lwjgl.opengl.GL11.glGetError
import org.lwjgl.opengl.GL11.glGetTexLevelParameteri
import org.lwjgl.opengl.GL13.GL_TEXTURE_COMPRESSED
import org.lwjgl.vulkan.VK10
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * REN-56 on real devices: a 16x16 gradient uploaded in each texture format is drawn 1:1 (nearest) into an RGBA8 target
 * by a pass-through shader, on OpenGL and on Vulkan (Vulkan when `SKATE_RHI=vulkan`).
 * - RGBA8 samples the bytes as uploaded; SRGBA8 samples them gamma-decoded (hardware sRGB to linear);
 * - COMPRESSED and COMPRESSED_SRGBA are stored block compressed (GL internal format DXT5, Vulkan BC3) and sample what
 *   the BC3 blocks decode to, gamma-decoded for the sRGB one; their mip chains build;
 * - both backends sample the same values.
 */
@GpuTest
class TextureFormatsGpuTest {
    private val formats = listOf(PixelFormat.RGBA8, PixelFormat.SRGBA8, PixelFormat.COMPRESSED_RGBA, PixelFormat.COMPRESSED_SRGBA)

    private val source = ByteArray(N * N * 4).also { b ->
        for (y in 0 until N) for (x in 0 until N) {
            val p = (y * N + x) * 4
            b[p] = (x * 17).toByte(); b[p + 1] = (y * 17).toByte(); b[p + 2] = ((x + y) * 8).toByte(); b[p + 3] = -1
        }
    }

    @Test
    fun TextureFormats_SampleGammaCorrectAndBlockCompressed_OnBothBackends() {
        assumeTrue(glfwInit(), "no GLFW")
        val gl = withGl { device -> formats.associateWith { draw(device, it) } }
        val failures = ArrayList<String>()
        check("gl", gl, failures)
        if (RhiBackend.selected() == RhiBackend.VULKAN) {
            val created = runCatching { VulkanDevice.create() }
            assumeTrue(created.isSuccess, "no Vulkan driver")
            val vk = created.getOrThrow().use { device -> formats.associateWith { draw(device, it) } }
            check("vulkan", vk, failures)
            for (format in formats) {
                val diff = maxDiff(gl.getValue(format).pixels, vk.getValue(format).pixels)
                println("REN-56 %-16s gl vs vulkan max diff %d".format(format, diff))
                if (diff > 2) failures += "$format: OpenGL and Vulkan differ by $diff"
            }
        } else {
            println("REN-56: Vulkan half skipped (set SKATE_RHI=vulkan)")
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    private class Result(val pixels: ByteArray, val compressed: Boolean, val nativeCompressed: Boolean)

    private fun check(backend: String, results: Map<PixelFormat, Result>, failures: MutableList<String>) {
        val decoded = BlockCompression.decode(BlockCompression.encode(source, N, N), N, N)
        for ((format, result) in results) {
            val raw = if (format.isCompressed) decoded else source
            val expected = if (format.isSrgb) srgbDecoded(raw) else raw
            val error = maxDiff(expected, result.pixels)
            val vsSource = maxDiff(source, result.pixels)
            println("REN-56 %-7s %-16s error %d (vs uploaded bytes %d), block compressed %s / native %s"
                .format(backend, format, error, vsSource, result.compressed, result.nativeCompressed))
            if (error > 2) failures += "$backend $format: sampled values off by $error"
            if (format.isCompressed && !(result.compressed && result.nativeCompressed)) failures += "$backend $format is not stored block compressed"
            if (!format.isCompressed && result.compressed) failures += "$backend $format is block compressed"
        }
    }

    private fun srgbDecoded(rgba: ByteArray) = ByteArray(rgba.size) { i ->
        val v = rgba[i].toInt() and 0xFF
        if (i % 4 == 3) v.toByte() else {
            val c = v / 255f
            val linear = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
            (linear * 255f).roundToInt().toByte()
        }
    }

    private fun maxDiff(a: ByteArray, b: ByteArray) = a.indices.maxOf { abs((a[it].toInt() and 0xFF) - (b[it].toInt() and 0xFF)) }

    /** Uploads [source] as [format] (with its mip chain), draws it 1:1 into an RGBA8 target and reads the target back. */
    private fun draw(device: RhiDevice, format: PixelFormat): Result {
        val texture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, format, N, N, mipLevels = TextureDesc.fullMipChain(N, N),
            sampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.CLAMP_TO_EDGE)))
        texture.upload(0, 0, ByteBuffer.allocateDirect(source.size).put(source).flip())
        texture.generateMips()
        val target = device.createRenderTarget(RenderTargetDesc(N, N, depth = null))
        val shader = ShaderLoader(device = { device }).loadShader(EngineDefaults.Shaders.POST_GAMMA)
        val loader = VAOLoader { device }
        val quad = loader.loadToVAO(
            positions = floatArrayOf(-1f, -1f, 0f, 1f, -1f, 0f, 1f, 1f, 0f, -1f, 1f, 0f),
            textureCoords = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f),
            normals = FloatArray(12),
            indices = intArrayOf(0, 1, 2, 2, 3, 0),
        )
        val input = checkNotNull(quad.input)
        val pipeline = device.createPipeline(PipelineStates.FULLSCREEN.desc(shader.rhi!!, input.layout))
        try {
            device.beginFrame()
            val cmd = device.commandList()
            cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 0f)))
            shader.start()
            shader.uploadFloat(Uniforms.GAMMA_VALUE, 1f)
            shader.uploadTexture(Uniforms.TEXTURE, 0)
            cmd.setTexture(0, texture)
            cmd.setPipeline(pipeline)
            cmd.setVertexInput(input)
            cmd.drawIndexed(quad.vertexCount)
            shader.stop()
            cmd.endPass()
            device.endFrame()
            val pixels = ByteBuffer.allocateDirect(N * N * 4)
            device.readPixels(target, 0, IntRect(0, 0, N, N), PixelFormat.RGBA8, pixels)
            return Result(ByteArray(N * N * 4).also { pixels.get(it) }, texture.isBlockCompressed, nativeCompressed(texture))
        } finally {
            pipeline.close(); loader.deleteVAO(quad.vaoId); shader.destroy(); target.close(); texture.close()
        }
    }

    /** What the backend itself reports: GL's compressed flag and DXT5 internal format, or Vulkan's BC3 image format. */
    private fun nativeCompressed(texture: RhiTexture): Boolean = when (texture) {
        is VkRhiTexture -> texture.format == VK10.VK_FORMAT_BC3_UNORM_BLOCK || texture.format == VK10.VK_FORMAT_BC3_SRGB_BLOCK
        else -> {
            glBindTexture(GL_TEXTURE_2D, texture.nativeHandle.toInt())
            val compressed = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_COMPRESSED) == 1
            val internal = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_INTERNAL_FORMAT)
            val lastLevel = glGetTexLevelParameteri(GL_TEXTURE_2D, TextureDesc.fullMipChain(N, N) - 1, GL_TEXTURE_COMPRESSED) == 1
            glBindTexture(GL_TEXTURE_2D, 0)
            check(glGetError() == 0) { "GL error after the texture queries" }
            compressed && lastLevel && (internal == GL_COMPRESSED_RGBA_S3TC_DXT5_EXT || internal == GL_COMPRESSED_SRGB_ALPHA_S3TC_DXT5_EXT)
        }
    }

    private fun <T> withGl(block: (RhiDevice) -> T): T {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(64, 64, "ren56", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        try {
            return block(device)
        } finally {
            runCatching { device.close() }
            glfwDestroyWindow(window)
        }
    }

    private companion object {
        const val N = 16
    }
}
