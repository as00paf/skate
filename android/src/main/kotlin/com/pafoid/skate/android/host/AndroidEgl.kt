package com.pafoid.skate.android.host

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.util.Log

/**
 * [EglBackend] over EGL14. The context asks for GL ES 3, which drivers give at their highest version (3.2 on phones,
 * 3.0 on the emulator); the GL ES backend picks its path from the version it reads.
 */
class AndroidEgl : EglBackend {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var config: EGLConfig? = null
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var pbuffer: EGLSurface = EGL14.EGL_NO_SURFACE
    private var windowSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    override val hasContext: Boolean get() = context != EGL14.EGL_NO_CONTEXT

    override fun createContext() {
        if (display == EGL14.EGL_NO_DISPLAY) {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(display != EGL14.EGL_NO_DISPLAY) { "No EGL display" }
            val version = IntArray(2)
            check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed: ${error()}" }
            config = chooseConfig(display)
        }
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, CONTEXT_ATTRIBUTES, 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "No GL ES 3 context: ${error()}" }
        pbuffer = EGL14.eglCreatePbufferSurface(display, config, PBUFFER_ATTRIBUTES, 0)
        check(pbuffer != EGL14.EGL_NO_SURFACE) { "No pbuffer surface: ${error()}" }
    }

    override fun createWindowSurface(window: Any): Boolean {
        windowSurface = EGL14.eglCreateWindowSurface(display, config, window, intArrayOf(EGL14.EGL_NONE), 0)
        if (windowSurface == EGL14.EGL_NO_SURFACE) Log.w(TAG, "No window surface: ${error()}")
        return windowSurface != EGL14.EGL_NO_SURFACE
    }

    override fun destroyWindowSurface() {
        if (windowSurface == EGL14.EGL_NO_SURFACE) return
        EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context)
        EGL14.eglDestroySurface(display, windowSurface)
        windowSurface = EGL14.EGL_NO_SURFACE
    }

    override fun makeCurrent(): EglResult {
        val surface = if (windowSurface != EGL14.EGL_NO_SURFACE) windowSurface else pbuffer
        return if (EGL14.eglMakeCurrent(display, surface, surface, context)) EglResult.OK else failure()
    }

    override fun swap(): EglResult =
        if (EGL14.eglSwapBuffers(display, windowSurface)) EglResult.OK else failure()

    override fun destroyContext() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (windowSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, windowSurface)
        if (pbuffer != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, pbuffer)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        windowSurface = EGL14.EGL_NO_SURFACE
        pbuffer = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
    }

    private fun failure(): EglResult {
        val code = EGL14.eglGetError()
        return when (code) {
            EGL14.EGL_CONTEXT_LOST -> EglResult.CONTEXT_LOST
            EGL14.EGL_BAD_SURFACE, EGL14.EGL_BAD_NATIVE_WINDOW -> EglResult.SURFACE_LOST
            else -> {
                Log.w(TAG, "EGL error 0x${Integer.toHexString(code)}: treated as a lost surface")
                EglResult.SURFACE_LOST
            }
        }
    }

    private fun error(): String = "0x" + Integer.toHexString(EGL14.eglGetError())

    private fun chooseConfig(display: EGLDisplay): EGLConfig {
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, CONFIG_ATTRIBUTES, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "No GL ES 3 window config with depth and stencil: ${error()}"
        }
        return configs[0]!!
    }

    private companion object {
        const val TAG = "SkateEgl"

        val CONFIG_ATTRIBUTES = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 24, EGL14.EGL_STENCIL_SIZE, 8,
            EGL14.EGL_NONE,
        )
        val CONTEXT_ATTRIBUTES = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        val PBUFFER_ATTRIBUTES = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
    }
}
