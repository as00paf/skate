package com.pafoid.skate.android

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES20

/** What the device's GL ES driver reports: the `GL_VERSION`, `GL_RENDERER` and `GL_VENDOR` strings. */
data class GlesInfo(val version: String, val renderer: String, val vendor: String) {
    val parsed: GlesVersion? get() = GlesVersion.parse(version)

    override fun toString(): String = "$version | $renderer | $vendor"
}

/**
 * Creates a throwaway ES 3 context on a 1x1 pbuffer, reads the driver strings and tears it down. The driver returns
 * the highest version it supports for an ES 3 context, so this is the device's GL ES version.
 */
object EglProbe {
    fun probe(): GlesInfo {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "no EGL display" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed: ${eglError()}" }
        try {
            val config = chooseConfig(display)
            val context = EGL14.eglCreateContext(
                display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
            )
            check(context != EGL14.EGL_NO_CONTEXT) { "no ES 3 context: ${eglError()}" }
            val surface = EGL14.eglCreatePbufferSurface(
                display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
            )
            try {
                check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent failed: ${eglError()}" }
                return GlesInfo(
                    GLES20.glGetString(GLES20.GL_VERSION).orEmpty(),
                    GLES20.glGetString(GLES20.GL_RENDERER).orEmpty(),
                    GLES20.glGetString(GLES20.GL_VENDOR).orEmpty(),
                )
            } finally {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, surface)
                EGL14.eglDestroyContext(display, context)
            }
        } finally {
            EGL14.eglTerminate(display)
        }
    }

    private fun chooseConfig(display: android.opengl.EGLDisplay): EGLConfig {
        val attributes = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "no ES 3 pbuffer config: ${eglError()}"
        }
        return configs[0]!!
    }

    private fun eglError(): String = "0x" + Integer.toHexString(EGL14.eglGetError())
}
