package com.pafoid.skate.android.video

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.view.Surface
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer

internal class EncoderWindow(
    private val input: Surface,
    frame: PixelSize,
    video: PixelSize,
    startEncoder: () -> Unit,
) : Closeable {
    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private val quad: FrameQuad

    init {
        var ready = false
        try {
            val version = IntArray(2)
            verify(EGL14.eglInitialize(display, version, 0, version, 1), "eglInitialize")
            val config = chooseConfig()
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, CONTEXT_ATTRIBUTES, 0)
            verify(context != EGL14.EGL_NO_CONTEXT, "eglCreateContext")
            surface = EGL14.eglCreateWindowSurface(display, config, input, intArrayOf(EGL14.EGL_NONE), 0)
            verify(surface != EGL14.EGL_NO_SURFACE, "eglCreateWindowSurface")
            verify(EGL14.eglMakeCurrent(display, surface, surface, context), "eglMakeCurrent")
            quad = FrameQuad(frame, video)
            startEncoder()
            ready = true
        } finally {
            if (!ready) close()
        }
    }

    fun draw(rgba: ByteBuffer, timeNanos: Long) {
        quad.draw(rgba)
        verify(EGLExt.eglPresentationTimeANDROID(display, surface, timeNanos), "eglPresentationTimeANDROID")
        verify(EGL14.eglSwapBuffers(display, surface), "eglSwapBuffers")
    }

    override fun close() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
        input.release()
    }

    private fun chooseConfig(): EGLConfig? {
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val found = EGL14.eglChooseConfig(display, CONFIG_ATTRIBUTES, 0, configs, 0, 1, count, 0) && count[0] > 0
        verify(found, "eglChooseConfig")
        return configs[0]
    }

    private fun verify(ok: Boolean, call: String) {
        if (ok) return
        val code = Integer.toHexString(EGL14.eglGetError())
        throw IOException("The video encoder's surface failed: $call, 0x$code")
    }

    private companion object {
        val CONFIG_ATTRIBUTES = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGLExt.EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val CONTEXT_ATTRIBUTES = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
    }
}
