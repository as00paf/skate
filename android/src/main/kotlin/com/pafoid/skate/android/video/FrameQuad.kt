package com.pafoid.skate.android.video

import android.opengl.GLES30
import java.io.IOException
import java.nio.ByteBuffer

internal class FrameQuad(private val frame: PixelSize, video: PixelSize) {
    init {
        val texture = IntArray(1)
        GLES30.glGenTextures(1, texture, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture[0])
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, frame.width, frame.height)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glUseProgram(link())
        GLES30.glViewport(0, 0, video.width, video.height)
    }

    fun draw(rgba: ByteBuffer) {
        GLES30.glTexSubImage2D(
            GLES30.GL_TEXTURE_2D, 0, 0, 0, frame.width, frame.height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, rgba,
        )
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        val error = GLES30.glGetError()
        if (error != GLES30.GL_NO_ERROR) {
            throw IOException("A video frame was not drawn: GL error 0x${Integer.toHexString(error)}")
        }
    }

    private fun link(): Int {
        val program = GLES30.glCreateProgram()
        for ((stage, source) in listOf(GLES30.GL_VERTEX_SHADER to VERTEX, GLES30.GL_FRAGMENT_SHADER to FRAGMENT)) {
            val shader = GLES30.glCreateShader(stage)
            GLES30.glShaderSource(shader, source)
            GLES30.glCompileShader(shader)
            GLES30.glAttachShader(program, shader)
            GLES30.glDeleteShader(shader)
        }
        GLES30.glLinkProgram(program)
        val linked = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linked, 0)
        if (linked[0] == 0) throw IOException("The video frame shader failed: ${GLES30.glGetProgramInfoLog(program)}")
        return program
    }

    private companion object {
        const val VERTEX = """#version 300 es
out vec2 uv;
void main() {
    vec2 corner = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    uv = vec2(corner.x, 1.0 - corner.y);
    gl_Position = vec4(corner * 2.0 - 1.0, 0.0, 1.0);
}
"""
        const val FRAGMENT = """#version 300 es
precision mediump float;
uniform sampler2D frame;
in vec2 uv;
out vec4 color;
void main() {
    color = vec4(texture(frame, uv).rgb, 1.0);
}
"""
    }
}
