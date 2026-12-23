package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.ShaderStage
import com.pafoid.skate.engine.render.shader.ShaderPreprocessor
import com.pafoid.skate.testing.GpuTest
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.lwjgl.system.JNI
import org.lwjgl.system.Library
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.system.SharedLibrary
import java.io.File

/**
 * Links every engine shader variant, as the GL ES backend translates it for a GL ES 3.0 context, on the Android
 * emulator's own GPU: legacy SwiftShader 4.0.0.1 (`emulator/lib64/gles_swiftshader`), which counts uniform block
 * members against GL_MAX_VERTEX/FRAGMENT_UNIFORM_VECTORS and refused the default shader in the android-smoke workflow.
 * Offscreen (pbuffer), through raw EGL and GL ES entry points of that library. Skipped without an Android SDK.
 */
@GpuTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SwiftShaderLinkGpuTest {
    private var egl: SharedLibrary? = null
    private var gl: SharedLibrary? = null
    private var display = 0L
    private var surface = 0L
    private var context = 0L

    private fun e(name: String) = egl.orFail().getFunctionAddress(name).also { check(it != 0L) { name } }
    private fun g(name: String) = gl.orFail().getFunctionAddress(name).also { check(it != 0L) { name } }

    @BeforeAll
    fun createContext() {
        val dir = swiftShaderDir()
        assumeTrue(dir != null, "no Android SDK emulator with gles_swiftshader (ANDROID_HOME, ANDROID_SDK_ROOT, %LOCALAPPDATA%/Android/Sdk)")
        egl = Library.loadNative(SwiftShaderLinkGpuTest::class.java, "swiftshader", File(dir, LIB_EGL).absolutePath)
        gl = Library.loadNative(SwiftShaderLinkGpuTest::class.java, "swiftshader", File(dir, LIB_GLES).absolutePath)
        MemoryStack.stackPush().use { s ->
            display = JNI.invokePP(0L, e("eglGetDisplay"))
            val version = s.mallocInt(2)
            check(JNI.invokePPPI(display, MemoryUtil.memAddress(version), MemoryUtil.memAddress(version) + 4, e("eglInitialize")) == 1)
            JNI.invokeI(EGL_OPENGL_ES_API, e("eglBindAPI"))
            val config = s.mallocPointer(1)
            val count = s.mallocInt(1)
            val attributes = s.ints(EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT, EGL_NONE)
            JNI.invokePPPPI(display, MemoryUtil.memAddress(attributes), MemoryUtil.memAddress(config), 1, MemoryUtil.memAddress(count), e("eglChooseConfig"))
            check(count.get(0) > 0) { "no GL ES 3 pbuffer config" }
            surface = JNI.invokePPPP(display, config.get(0), MemoryUtil.memAddress(s.ints(EGL_WIDTH, 16, EGL_HEIGHT, 16, EGL_NONE)), e("eglCreatePbufferSurface"))
            context = JNI.invokePPPPP(display, config.get(0), 0L, MemoryUtil.memAddress(s.ints(EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE)), e("eglCreateContext"))
            check(surface != 0L && context != 0L && JNI.invokePPPPI(display, surface, surface, context, e("eglMakeCurrent")) == 1)
        }
    }

    @AfterAll
    fun destroyContext() {
        if (display != 0L) {
            JNI.invokePPPPI(display, 0L, 0L, 0L, e("eglMakeCurrent"))
            if (context != 0L) JNI.invokePPI(display, context, e("eglDestroyContext"))
            if (surface != 0L) JNI.invokePPI(display, surface, e("eglDestroySurface"))
            JNI.invokePI(display, e("eglTerminate"))
        }
        gl?.free()
        egl?.free()
    }

    @Test
    fun theContext_IsTheEmulatorsGlEs30SwiftShader() {
        assertEquals("OpenGL ES 3.0 SwiftShader 4.0.0.1", MemoryUtil.memUTF8Safe(JNI.invokeP(GL_VERSION, g("glGetString"))))
        assertEquals(256, integer(GL_MAX_VERTEX_UNIFORM_VECTORS))
        assertEquals(261, integer(GL_MAX_FRAGMENT_UNIFORM_VECTORS))
    }

    @Test
    fun everyEngineShaderVariant_LinksOnGlEs30() {
        val failures = ArrayList<String>()
        var linked = 0
        for (name in shaders()) for (defines in variants(name)) {
            val log = link(stage(name, "vertex", defines), stage(name, "fragment", defines))
            if (log == null) linked++ else failures += "$name $defines: $log"
        }
        assertTrue(failures.isEmpty(), "linked $linked; failed:\n" + failures.joinToString("\n"))
        assertTrue(linked > 40, "linked $linked variants")
    }

    @Test
    fun theDesktopArraySizes_StillFailThere() {
        val desktop = GlslToGles.ES30_LIMITS.mapValues { (name, _) -> DESKTOP_SIZES.getValue(name) }
        fun undo(glsl: String) = GlslToGles.ES30_LIMITS.entries.fold(glsl) { text, (name, limit) ->
            text.replace(Regex("""(#define\s+$name\s+)$limit\b"""), "$1${desktop.getValue(name)}")
        }
        val log = link(undo(stage("shader_3d_default.glsl", "vertex", emptySet())), undo(stage("shader_3d_default.glsl", "fragment", emptySet())))
        assertFalse(log == null, "the desktop sizes linked: this driver no longer guards the GL ES 3.0 limits")
        assertTrue(log.orFail().contains("active uniforms exceed"), log)
    }

    private fun integer(name: Int): Int = MemoryStack.stackPush().use { s ->
        val v = s.mallocInt(1)
        JNI.invokePV(name, MemoryUtil.memAddress(v), g("glGetIntegerv"))
        v.get(0)
    }

    private fun src(name: String) =
        javaClass.getResourceAsStream("/shaders/$name").orFail().readBytes().toString(Charsets.UTF_8).replace("\r", "")

    private fun shaders(): List<String> = File("assets/Shaders").listFiles { f -> f.name.endsWith(".glsl") }.orFail()
        .filter { it.readText().contains("#type vertex") }.map { it.name }.sorted()

    /** Every combination of the shader's own `#ifdef` names but IMPOSTOR without INSTANCED (nested, never built). */
    private fun variants(name: String): List<Set<String>> {
        val names = Regex("""#ifdef\s+(\w+)|defined\s*\(\s*(\w+)\s*\)""").findAll(src(name))
            .map { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }.toSortedSet().toList()
        return (0 until (1 shl names.size)).map { bits -> names.filterIndexed { i, _ -> bits and (1 shl i) != 0 }.toSet() }
            .filterNot { "IMPOSTOR" in it && "INSTANCED" !in it }
    }

    private fun stage(name: String, type: String, defines: Set<String>): String {
        val raw = src(name)
        val starts = Regex("""#type\s+(\w+)""").findAll(raw).map { it.groupValues[1] to it.range }.toList()
        val i = starts.indexOfFirst { it.first == type }
        val body = raw.substring(starts[i].second.last + 1, starts.getOrNull(i + 1)?.second?.first ?: raw.length)
        val glsl = ShaderPreprocessor.process(body, defines, name) { src(it) }
        val depthClamp = if (type == "vertex") ShaderStage.VERTEX else ShaderStage.FRAGMENT
        return GlslToGles.translate(glsl, depthClamp, GlslToGles.VERSION_300)
    }

    /** Null when it links; else the compile and link logs. */
    private fun link(vertex: String, fragment: String): String? = MemoryStack.stackPush().use { s ->
        val v = compile(GL_VERTEX_SHADER, vertex)
        val f = compile(GL_FRAGMENT_SHADER, fragment)
        val program = JNI.invokeI(g("glCreateProgram"))
        JNI.invokeV(program, v.first, g("glAttachShader"))
        JNI.invokeV(program, f.first, g("glAttachShader"))
        JNI.invokeV(program, g("glLinkProgram"))
        val status = s.mallocInt(1)
        JNI.invokePV(program, GL_LINK_STATUS, MemoryUtil.memAddress(status), g("glGetProgramiv"))
        val log = infoLog(program, "glGetProgramInfoLog")
        JNI.invokeV(program, g("glDeleteProgram"))
        JNI.invokeV(v.first, g("glDeleteShader"))
        JNI.invokeV(f.first, g("glDeleteShader"))
        if (status.get(0) == 1) null else listOf(v.second, f.second, log).filter { it.isNotEmpty() }.joinToString(" | ")
    }

    private fun compile(type: Int, source: String): Pair<Int, String> = MemoryStack.stackPush().use { s ->
        val shader = JNI.invokeI(type, g("glCreateShader"))
        val text = MemoryUtil.memUTF8(source)
        try {
            val strings = s.mallocPointer(1).put(0, text)
            JNI.invokePPV(shader, 1, MemoryUtil.memAddress(strings), 0L, g("glShaderSource"))
            JNI.invokeV(shader, g("glCompileShader"))
        } finally {
            MemoryUtil.memFree(text)
        }
        shader to infoLog(shader, "glGetShaderInfoLog")
    }

    private fun infoLog(id: Int, function: String): String = MemoryStack.stackPush().use { s ->
        val buffer = s.calloc(LOG_BYTES)
        val length = s.mallocInt(1)
        JNI.invokePPV(id, LOG_BYTES, MemoryUtil.memAddress(length), MemoryUtil.memAddress(buffer), g(function))
        MemoryUtil.memUTF8(buffer, length.get(0)).trim()
    }

    private companion object {
        const val LIB_EGL = "libEGL.dll"
        const val LIB_GLES = "libGLESv2.dll"
        const val LOG_BYTES = 8192
        val DESKTOP_SIZES = mapOf("MAX_LIGHTS" to 64, "MAX_LOCAL_SHADOW_LAYERS" to 18, "MAX_BONES" to 100)

        const val EGL_NONE = 0x3038
        const val EGL_SURFACE_TYPE = 0x3033
        const val EGL_PBUFFER_BIT = 0x0001
        const val EGL_RENDERABLE_TYPE = 0x3040
        const val EGL_OPENGL_ES3_BIT = 0x0040
        const val EGL_WIDTH = 0x3057
        const val EGL_HEIGHT = 0x3056
        const val EGL_CONTEXT_CLIENT_VERSION = 0x3098
        const val EGL_OPENGL_ES_API = 0x30A0

        const val GL_VERSION = 0x1F02
        const val GL_MAX_VERTEX_UNIFORM_VECTORS = 0x8DFB
        const val GL_MAX_FRAGMENT_UNIFORM_VECTORS = 0x8DFD
        const val GL_VERTEX_SHADER = 0x8B31
        const val GL_FRAGMENT_SHADER = 0x8B30
        const val GL_LINK_STATUS = 0x8B82

        fun swiftShaderDir(): File? = listOfNotNull(
            System.getenv("ANDROID_HOME"), System.getenv("ANDROID_SDK_ROOT"), System.getenv("LOCALAPPDATA")?.let { "$it/Android/Sdk" },
        ).map { File(it, "emulator/lib64/gles_swiftshader") }.firstOrNull { File(it, LIB_GLES).isFile && File(it, LIB_EGL).isFile }
    }
}
