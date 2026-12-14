package com.pafoid.skate.android

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pafoid.skate.engine.assets.cooked.Astc
import com.pafoid.skate.engine.assets.cooked.Etc2
import com.pafoid.skate.engine.assets.cooked.Ktx2
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Cooked KTX2 levels uploaded with glCompressedTexImage2D and Ktx2.glInternalFormat, read back texel by texel
 * (texelFetch into an RGBA8 framebuffer of the level's size), match the engine's Astc and Etc2 decoders.
 */
@RunWith(AndroidJUnit4::class)
class CookedTextureUploadTest {
    private lateinit var display: EGLDisplay
    private lateinit var context: EGLContext
    private lateinit var surface: EGLSurface
    private var program = 0

    @Before
    fun setUp() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed" }
        val config = chooseConfig()
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "no ES 3 context" }
        surface = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent failed" }
        program = link()
        Log.i(PlayerActivity.TAG, "Cooked upload on ${GLES30.glGetString(GLES30.GL_RENDERER)} (${GLES30.glGetString(GLES30.GL_VERSION)})")
    }

    @After
    fun tearDown() {
        if (program != 0) GLES30.glDeleteProgram(program)
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglTerminate(display)
    }

    @Test
    fun astc_everyLevel_matchesAstcDecode() {
        val formats = compressedFormats()
        assumeTrue("no ASTC 4x4 on this GPU: $formats", Ktx2.glInternalFormat(Ktx2.ASTC_4x4_UNORM) in formats)
        assertLevelsMatch(cook(Ktx2.ASTC_4x4_UNORM))
    }

    @Test
    fun etc2Rgba_everyLevel_matchesEtc2Decode() = assertLevelsMatch(cook(Ktx2.ETC2_RGBA8_UNORM))

    @Test
    fun etc2Rgb_everyLevel_matchesEtc2Decode() = assertLevelsMatch(cook(Ktx2.ETC2_RGB8_UNORM))

    private fun assertLevelsMatch(image: Ktx2.Image) {
        val texture = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAX_LEVEL, image.levels.size - 1)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST_MIPMAP_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        val internal = Ktx2.glInternalFormat(image.vkFormat)
        image.levels.forEachIndexed { level, bytes ->
            GLES30.glCompressedTexImage2D(
                GLES30.GL_TEXTURE_2D, level, internal, image.levelWidth(level), image.levelHeight(level), 0, bytes.size, direct(bytes),
            )
            assertEquals("glCompressedTexImage2D level $level of format 0x${Integer.toHexString(internal)}", GLES30.GL_NO_ERROR, GLES30.glGetError())
        }
        try {
            for (level in image.levels.indices) {
                val w = image.levelWidth(level)
                val h = image.levelHeight(level)
                val expected = if (Ktx2.isAstc(image.vkFormat)) Astc.decode(image.levels[level], w, h)
                else Etc2.decode(image.levels[level], w, h, Ktx2.hasEtc2Alpha(image.vkFormat))
                assertTexels("level $level (${w}x$h)", expected, read(texture, level, w, h), Ktx2.isAstc(image.vkFormat))
            }
        } finally {
            GLES30.glDeleteTextures(1, intArrayOf(texture), 0)
        }
    }

    /**
     * ETC2 decodes to 8 bits exactly. ASTC LDR decodes to 16 bits, and the 8 bits a GPU writes depend on its decode
     * precision (fp16 by default, unorm8 with EXT_texture_compression_astc_decode_mode; the emulator truncates), so
     * ASTC may differ by one.
     */
    private fun assertTexels(message: String, expected: ByteArray, actual: ByteArray, astc: Boolean) {
        if (!astc) return assertArrayEquals(message, expected, actual)
        assertEquals(message, expected.size, actual.size)
        val worst = expected.indices.maxOf { Math.abs((expected[it].toInt() and 0xFF) - (actual[it].toInt() and 0xFF)) }
        assertTrue("$message: a channel differs by $worst", worst <= 1)
    }

    /** Row 0 of the result is the texture's first row. */
    private fun read(texture: Int, level: Int, width: Int, height: Int): ByteArray {
        val target = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, target)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, width, height)
        val framebuffer = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, target, 0)
        try {
            assertEquals(GLES30.GL_FRAMEBUFFER_COMPLETE, GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER))
            GLES30.glViewport(0, 0, width, height)
            GLES30.glUseProgram(program)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uSource"), 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uLevel"), level)
            // A full-screen triangle from gl_VertexID; no vertex buffer
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
            val pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
            assertEquals(GLES30.GL_NO_ERROR, GLES30.glGetError())
            return ByteArray(width * height * 4).also { pixels.get(it) }
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glDeleteFramebuffers(1, intArrayOf(framebuffer), 0)
            GLES30.glDeleteTextures(1, intArrayOf(target), 0)
        }
    }

    private fun compressedFormats(): Set<Int> {
        val count = IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_NUM_COMPRESSED_TEXTURE_FORMATS, it, 0) }[0]
        return IntArray(count).also { if (count > 0) GLES30.glGetIntegerv(GLES30.GL_COMPRESSED_TEXTURE_FORMATS, it, 0) }.toSet()
    }

    private fun link(): Int {
        fun compile(type: Int, source: String): Int = GLES30.glCreateShader(type).also { shader ->
            GLES30.glShaderSource(shader, source)
            GLES30.glCompileShader(shader)
            val ok = IntArray(1).also { GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, it, 0) }[0]
            check(ok != 0) { GLES30.glGetShaderInfoLog(shader) }
        }
        val vertex = compile(GLES30.GL_VERTEX_SHADER, VERTEX)
        val fragment = compile(GLES30.GL_FRAGMENT_SHADER, FRAGMENT)
        return GLES30.glCreateProgram().also { p ->
            GLES30.glAttachShader(p, vertex)
            GLES30.glAttachShader(p, fragment)
            GLES30.glLinkProgram(p)
            GLES30.glDeleteShader(vertex)
            GLES30.glDeleteShader(fragment)
            val ok = IntArray(1).also { GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, it, 0) }[0]
            check(ok != 0) { GLES30.glGetProgramInfoLog(p) }
        }
    }

    private fun chooseConfig(): EGLConfig {
        val attributes = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) { "no ES 3 pbuffer config" }
        return configs[0]!!
    }

    private companion object {
        const val WIDTH = 20
        const val HEIGHT = 12

        /** Gradients with a hard edge and varying alpha; a full mip chain of box-filtered levels down to 1x1. */
        fun cook(vkFormat: Int): Ktx2.Image {
            val alpha = Ktx2.hasEtc2Alpha(vkFormat) || Ktx2.isAstc(vkFormat)
            val levels = ArrayList<ByteArray>()
            var rgba = ByteArray(WIDTH * HEIGHT * 4)
            for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
                val i = (y * WIDTH + x) * 4
                rgba[i] = (x * 255 / (WIDTH - 1)).toByte()
                rgba[i + 1] = (y * 255 / (HEIGHT - 1)).toByte()
                rgba[i + 2] = (if (x > y) 220 else 30).toByte()
                rgba[i + 3] = (if (alpha) (x + y) * 255 / (WIDTH + HEIGHT - 2) else 255).toByte()
            }
            var w = WIDTH
            var h = HEIGHT
            while (true) {
                levels += if (Ktx2.isAstc(vkFormat)) Astc.encode(rgba, w, h) else Etc2.encode(rgba, w, h, Ktx2.hasEtc2Alpha(vkFormat))
                if (w == 1 && h == 1) break
                val nw = maxOf(1, w / 2)
                val nh = maxOf(1, h / 2)
                rgba = ByteArray(nw * nh * 4) { i ->
                    val p = i / 4
                    val x = minOf((p % nw) * 2, w - 1)
                    val y = minOf((p / nw) * 2, h - 1)
                    rgba[(y * w + x) * 4 + i % 4]
                }
                w = nw
                h = nh
            }
            // Through the file format, as the pack carries it
            return Ktx2.decode(Ktx2.encode(Ktx2.Image(vkFormat, WIDTH, HEIGHT, levels)))
        }

        fun direct(bytes: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.flip() }

        val VERTEX = """
            |#version 300 es
            |void main() {
            |    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
            |    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            |}
            |""".trimMargin()

        val FRAGMENT = """
            |#version 300 es
            |precision highp float;
            |uniform highp sampler2D uSource;
            |uniform int uLevel;
            |out vec4 color;
            |void main() {
            |    color = texelFetch(uSource, ivec2(gl_FragCoord.xy), uLevel);
            |}
            |""".trimMargin()
    }
}
