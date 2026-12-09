package com.pafoid.skate.android

import android.app.Activity
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.util.Log
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * AND-1 placeholder player: an ES 3 surface that logs the driver's GL ES version and clears to a colour. AND-2
 * replaces it with the engine's player (EGL thread, lifecycle, context loss).
 */
class PlayerActivity : Activity() {
    private lateinit var view: GLSurfaceView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        view = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            setRenderer(ClearRenderer())
        }
        setContentView(view)
    }

    override fun onPause() {
        super.onPause()
        view.onPause()
    }

    override fun onResume() {
        super.onResume()
        view.onResume()
    }

    private class ClearRenderer : GLSurfaceView.Renderer {
        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            val version = GLES20.glGetString(GLES20.GL_VERSION)
            Log.i(TAG, "GL_VERSION $version (GL ES ${GlesVersion.parse(version) ?: "unknown"}), " +
                "GL_RENDERER ${GLES20.glGetString(GLES20.GL_RENDERER)}")
            GLES20.glClearColor(0.10f, 0.12f, 0.16f, 1f)
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) = GLES20.glViewport(0, 0, width, height)

        override fun onDrawFrame(gl: GL10?) = GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
    }

    companion object {
        const val TAG = "SkateGles"
    }
}
