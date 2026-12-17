package com.pafoid.skate.android

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BufferDesc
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
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.render.rhi.gles.Gles
import com.pafoid.skate.engine.render.rhi.gles.GlesApi
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesFeatures
import com.pafoid.skate.engine.render.rhi.gles.parseGlesVersion
import com.pafoid.skate.engine.render.shader.ResolvedSource
import com.pafoid.skate.engine.render.shader.ShaderPreprocessor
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
 * The GL ES backend on the device's own driver (the emulator's is GL ES 3.0): the path it takes, every engine shader
 * compiled by the device's GLSL ES compiler, and a scene whose texels are known, before and after a real context loss.
 */
@RunWith(AndroidJUnit4::class)
class GlesBackendDeviceTest {
    private val egl = PbufferContext()

    @Before
    fun setUp() = egl.create()

    @After
    fun tearDown() {
        RhiContext.device = null
        egl.destroy()
    }

    @Test
    fun device_takesThePathOfItsContextVersion() {
        val device = GlesDevice.create(AndroidGlesApi)
        Log.i(PlayerActivity.TAG, "GL ES backend: ${device.caps}, ${device.features}")
        val (major, minor) = checkNotNull(parseGlesVersion(device.caps.version)) { device.caps.version }
        val es32 = major > 3 || (major == 3 && minor >= 2)
        assertEquals(device.caps.toString(), es32, device.features.es32)
        assertEquals(if (es32) GlesDevice.BACKEND else GlesDevice.BACKEND_ES30, device.caps.backend)
    }

    @Test
    fun everyEngineShader_compilesAndLinksOnTheDevice() {
        val device = GlesDevice.create(AndroidGlesApi)
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        fun read(name: String): String? = runCatching { assets.open("shaders/${name.substringAfterLast('/')}").bufferedReader().readText() }.getOrNull()
        val files = assets.list("shaders").orEmpty().filter { it.endsWith(".glsl") && read(it)!!.contains("#type") }.sorted()
        assertTrue("found ${files.size} shaders", files.size >= 15)
        val failures = ArrayList<String>()
        fun compile(name: String, defines: Set<String>) {
            runCatching {
                val stages = stages(read(name)!!)
                val resolve = { include: String, _: String -> read(include)?.let { ResolvedSource(include, it) } }
                fun stage(type: String) = stages.getValue(type).let { (text, line) -> ShaderPreprocessor.process(text, defines, name, line, resolve).text }
                device.createShader(ShaderDesc(name, stage("vertex"), stage("fragment"))).close()
            }.onFailure { failures += "$name $defines: ${it.message}" }
        }
        for (file in files) compile(file, emptySet())
        for ((file, defines) in VARIANTS) compile(file, defines)
        Log.i(PlayerActivity.TAG, "Compiled ${files.size} shaders and ${VARIANTS.size} variants as ${if (device.features.es32) "320 es" else "300 es"}")
        assertTrue(failures.joinToString("\n\n"), failures.isEmpty())
    }

    @Test
    fun scene_rendersItsTexels_andTheSameFrameAfterAContextLoss() {
        val device = GlesDevice.create(AndroidGlesApi)
        val scene = Scene(device)
        val frame = scene.render()
        val expected = scene.expected()
        for (i in frame.indices) {
            val diff = Math.abs((frame[i].toInt() and 0xFF) - (expected[i].toInt() and 0xFF))
            assertTrue("byte $i (pixel ${i / 4}, channel ${i % 4}): ${frame[i].toInt() and 0xFF}, expected ${expected[i].toInt() and 0xFF} (${device.features})", diff <= 1)
        }
        // The EGL context goes away with every GL object in it; nothing is re-uploaded by the caller
        device.onContextLost()
        egl.destroy()
        egl.create()
        device.restore()
        assertArrayEquals("the frame after the context loss differs", frame, scene.render())
        scene.close()
    }

    @Test
    fun rgba16fTarget_withOnlyHalfFloat_readsBackItsFloats_withoutAGlError() {
        // A 3.2 context makes float color buffers core: the 3.0 path is the one that reads by extension
        val api = ReadRecorder()
        val device = GlesDevice.create(api, setOf(GlesFeatures.COLOR_BUFFER_FLOAT, GlesFeatures.PACKED_FLOAT_TARGET), forceEs30 = true)
        assumeTrue("the driver lists no ${GlesFeatures.COLOR_BUFFER_HALF_FLOAT}", device.features.colorBufferHalfFloat)
        readClearedFloats(device, api, alpha = true)
    }

    @Test
    fun rgba16fTarget_withOnlyPackedFloat_readsBackItsFloats_withoutAGlError() {
        val api = ReadRecorder()
        val device = GlesDevice.create(api, setOf(GlesFeatures.COLOR_BUFFER_FLOAT, GlesFeatures.COLOR_BUFFER_HALF_FLOAT), forceEs30 = true)
        assumeTrue("the driver lists no ${GlesFeatures.PACKED_FLOAT_TARGET}", device.features.packedFloatTarget)
        // Stored as R11F_G11F_B10F, which has no alpha
        readClearedFloats(device, api, alpha = false)
    }

    /** Clears an RGBA16F target to [CLEAR] and reads it back as floats with the pair the driver names. */
    private fun readClearedFloats(device: GlesDevice, api: ReadRecorder, alpha: Boolean) {
        assertTrue(device.features.toString(), !device.features.colorBufferFloat)
        val target = device.createRenderTarget(RenderTargetDesc(2, 2, colors = listOf(PixelFormat.RGBA16F), depth = null))
        drainErrors()
        device.beginFrame()
        val cmd = device.commandList()
        cmd.beginPass(target, clear = ClearValues(CLEAR, 1f))
        cmd.endPass()
        device.endFrame()
        assertEquals("GL error after the clear", Gl.NO_ERROR, AndroidGlesApi.getError())
        val out = ByteBuffer.allocateDirect(4 * 16).order(ByteOrder.nativeOrder())
        device.readPixels(target, 0, IntRect(0, 0, 2, 2), PixelFormat.RGBA16F, out)
        val error = AndroidGlesApi.getError()
        Log.i(PlayerActivity.TAG, "Float readback (${device.features}): driver pair ${hex(api.implementation)}, query error 0x${api.queryError.toString(16)}, read ${hex(api.lastRead)}")
        assertEquals("GL error 0x${error.toString(16)} after the float readback", Gl.NO_ERROR, error)
        if (api.queryError != Gl.NO_ERROR) {
            assertEquals("a refused query reads half floats", Gl.RGBA to Gl.HALF_FLOAT, api.lastRead)
        }
        for (i in 0 until 16) {
            val expected = if (i % 4 == 3 && !alpha) 1f else CLEAR[i % 4]
            assertEquals("pixel ${i / 4}, channel ${i % 4}", expected, out.getFloat(i * 4), 1e-3f)
        }
        target.close()
    }

    private fun hex(pair: Pair<Int, Int>?) = pair?.let { "0x${it.first.toString(16)}/0x${it.second.toString(16)}" } ?: "none"

    /** The device's GL with the implementation read pair it answered and the last readPixels format and type. */
    private class ReadRecorder : GlesApi by AndroidGlesApi {
        var implementation = 0 to 0
        var lastRead: Pair<Int, Int>? = null

        /** The GL error each implementation query raised; the emulator refuses them on a float target. */
        var queryError = Gl.NO_ERROR

        private var afterQuery = false

        override fun getInteger(pname: Int): Int = AndroidGlesApi.getInteger(pname).also {
            when (pname) {
                Gles.IMPLEMENTATION_COLOR_READ_FORMAT -> implementation = it to implementation.second
                Gles.IMPLEMENTATION_COLOR_READ_TYPE -> implementation = implementation.first to it
                else -> return it
            }
            afterQuery = true
        }

        override fun getError(): Int = AndroidGlesApi.getError().also {
            if (afterQuery && it != Gl.NO_ERROR) queryError = it
            afterQuery = false
        }

        override fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer) {
            lastRead = format to type
            AndroidGlesApi.readPixels(x, y, width, height, format, type, data)
        }
    }

    private fun drainErrors() {
        repeat(16) { if (AndroidGlesApi.getError() == Gl.NO_ERROR) return }
    }

    /** Draws two instances into a float target the size of two textures, then copies it to an RGBA8 target. */
    private class Scene(private val device: GlesDevice) {
        private val texture = device.createTexture(
            TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, S, S, sampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST)),
        ).also { it.upload(0, 0, bytes(S * S * 4) { i -> texel(i).toByte() }) }
        private val array = device.createTexture(
            TextureDesc(TextureType.TEXTURE_2D_ARRAY, PixelFormat.RGBA8, S, S, layers = 2, sampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST)),
        ).also {
            it.upload(0, 0, bytes(S * S * 4) { 0 })
            it.upload(0, 1, bytes(S * S * 4) { i -> (255 - texel(i)).toByte() })
        }
        private val tint = device.createBuffer(BufferDesc(BufferUsage.UNIFORM, 16, BufferUpdate.DYNAMIC)).also { it.update(0, TINT) }
        private val quad = device.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(-1f, -1f, 0f, -1f, 0f, 1f, -1f, 1f))
        private val offsets = device.createBuffer(BufferUsage.INSTANCE, BufferUpdate.STATIC, floatArrayOf(0f, 0f, 1f, 0f))
        private val indices = device.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, intArrayOf(0, 1, 2, 2, 3, 0))
        private val layout = device.createVertexLayout(VertexLayoutDesc(listOf(
            VertexBinding(8, listOf(VertexAttribute(0, AttributeType.VEC2, 0))),
            VertexBinding(8, listOf(VertexAttribute(1, AttributeType.VEC2, 0)), perInstance = true),
        )))
        private val input = device.createVertexInput(layout, listOf(quad, offsets), indices)
        private val shader = device.createShader(ShaderDesc("scene", SCENE_VERTEX, SCENE_FRAGMENT)).also { s ->
            check(s.bindUniformBlock("Tint", 2))
            s.parameters().apply { set("uTexture", 0); set("uLayers", 1) }
        }
        private val copyShader = device.createShader(ShaderDesc("copy", COPY_VERTEX, COPY_FRAGMENT)).also { it.parameters().set("uSource", 0) }
        private val opaque = PipelineState(depth = DepthState.DISABLED, cull = CullMode.NONE)
        private val pipeline = device.createPipeline(opaque.desc(shader, layout))
        private val copyPipeline = device.createPipeline(opaque.desc(copyShader, layout))
        private val offscreen = device.createRenderTarget(RenderTargetDesc(2 * S, S, colors = listOf(PixelFormat.RGBA16F), depth = null))
        private val target = device.createRenderTarget(RenderTargetDesc(2 * S, S, depth = null))

        fun render(): ByteArray {
            device.beginFrame()
            val cmd = device.commandList()
            cmd.beginPass(offscreen, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), 1f))
            cmd.setPipeline(pipeline)
            cmd.setVertexInput(input)
            cmd.setTexture(0, texture)
            cmd.setTexture(1, array)
            cmd.setUniformBuffer(2, tint)
            cmd.drawIndexed(6, instances = 2)
            cmd.endPass()
            cmd.beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), 1f))
            cmd.setPipeline(copyPipeline)
            cmd.setVertexInput(input)
            cmd.setTexture(0, offscreen.colorTexture())
            cmd.drawIndexed(6, instances = 2)
            cmd.endPass()
            device.endFrame()
            val pixels = ByteBuffer.allocateDirect(2 * S * S * 4)
            device.readPixels(target, 0, IntRect(0, 0, 2 * S, S), PixelFormat.RGBA8, pixels)
            return ByteArray(2 * S * S * 4).also { pixels.get(it) }
        }

        /** The left half shows the texture, the right half layer 1 of the array, both tinted; no alpha in R11F_G11F_B10F. */
        fun expected(): ByteArray {
            val f = device.features
            val alpha = f.colorBufferHalfFloat || !f.packedFloatTarget
            return ByteArray(2 * S * S * 4) { i ->
                val p = i / 4
                val c = i % 4
                val x = p % (2 * S)
                val y = p / (2 * S)
                val t = (y * S + x % S) * 4 + c
                val value = if (x < S) texel(t) else 255 - texel(t)
                if (c == 3 && !alpha) -1 else Math.round(value * TINT[c]).coerceIn(0, 255).toByte()
            }
        }

        fun close() {
            listOf(pipeline, copyPipeline, input, quad, offsets, indices, tint, shader, copyShader, texture, array, offscreen, target)
                .forEach { it.close() }
        }
    }

    /** One ES 3 context on a 1x1 pbuffer, current on this thread. */
    private class PbufferContext {
        private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var context: EGLContext = EGL14.EGL_NO_CONTEXT
        private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

        fun create() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed" }
            val attributes = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) { "no ES 3 pbuffer config" }
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT) { "no ES 3 context" }
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent failed" }
        }

        fun destroy() {
            if (context == EGL14.EGL_NO_CONTEXT) return
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
            context = EGL14.EGL_NO_CONTEXT
            surface = EGL14.EGL_NO_SURFACE
        }
    }

    private companion object {
        const val S = 4
        val TINT = floatArrayOf(1f, 0.5f, 0.75f, 1f)
        /** Above 1, so a target that clamps shows; exact in halves and in 11- and 10-bit floats. */
        val CLEAR = floatArrayOf(0.25f, 1.5f, 3f, 0.5f)

        fun texel(i: Int): Int = ((i / 4 % S) * 60 + (i / 4 / S) * 13 + (i % 4) * 40) % 256

        fun bytes(size: Int, value: (Int) -> Byte): ByteBuffer =
            ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()).also { b -> for (i in 0 until size) b.put(value(i)); b.flip() }

        /** The variants the desktop test compiles (GlesBackendGpuTest.VARIANTS): defines are feature names. */
        val VARIANTS: List<Pair<String, Set<String>>> = listOf(
            "shadow.glsl" to setOf("ALPHA_TEST"),
            "shader_3d_default.glsl" to setOf("WIND"),
            "shader_3d_default.glsl" to setOf("WIND", "SKINNED"),
            "shader_3d_default.glsl" to setOf("SKINNED"),
            "shadow.glsl" to setOf("WIND"),
            "shadow.glsl" to setOf("WIND", "ALPHA_TEST"),
            "shader_3d_picking.glsl" to setOf("WIND"),
            "water.glsl" to setOf("PICKING"),
            "shader_3d_default.glsl" to setOf("INSTANCED"),
            "shader_3d_default.glsl" to setOf("INSTANCED", "WIND"),
            "shader_3d_default.glsl" to setOf("IMPOSTOR", "INSTANCED"),
            "shadow.glsl" to setOf("INSTANCED"),
            "shader_3d_picking.glsl" to setOf("INSTANCED"),
            "terrain.glsl" to setOf("PICKING"),
            "terrain.glsl" to setOf("DEPTH_ONLY"),
        )

        private val TYPE_MARKER = Regex("""#type +([a-zA-Z]+)""")

        /** Like ShaderLoader: each `#type` section with the line it starts on. */
        fun stages(source: String): Map<String, Pair<String, Int>> {
            val markers = TYPE_MARKER.findAll(source).toList()
            return markers.mapIndexed { i, m ->
                val end = if (i + 1 < markers.size) markers[i + 1].range.first else source.length
                m.groupValues[1] to (source.substring(m.range.last + 1, end) to source.substring(0, m.range.first).count { it == '\n' } + 1)
            }.toMap()
        }

        val SCENE_VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec2 aPos;
            |layout(location = 1) in vec2 aOffset;
            |flat out int vInstance;
            |void main() {
            |    vInstance = gl_InstanceID;
            |    gl_Position = vec4(aPos + aOffset, 0.0, 1.0);
            |}
            |""".trimMargin()

        val SCENE_FRAGMENT = """
            |#version 330 core
            |flat in int vInstance;
            |uniform sampler2D uTexture;
            |uniform sampler2DArray uLayers;
            |layout(std140) uniform Tint { vec4 tint; };
            |out vec4 color;
            |void main() {
            |    ivec2 p = ivec2(gl_FragCoord.xy);
            |    vec4 texel = vInstance == 0 ? texelFetch(uTexture, p, 0) : texelFetch(uLayers, ivec3(p.x - $S, p.y, 1), 0);
            |    color = texel * tint;
            |}
            |""".trimMargin()

        val COPY_VERTEX = """
            |#version 330 core
            |layout(location = 0) in vec2 aPos;
            |layout(location = 1) in vec2 aOffset;
            |void main() {
            |    gl_Position = vec4(aPos + aOffset, 0.0, 1.0);
            |}
            |""".trimMargin()

        val COPY_FRAGMENT = """
            |#version 330 core
            |uniform sampler2D uSource;
            |out vec4 color;
            |void main() {
            |    color = texelFetch(uSource, ivec2(gl_FragCoord.xy), 0);
            |}
            |""".trimMargin()
    }
}
