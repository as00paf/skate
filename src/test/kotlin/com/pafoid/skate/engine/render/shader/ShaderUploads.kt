package com.pafoid.skate.engine.render.shader

import com.pafoid.skate.engine.assets.data.Shader
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f

/**
 * Records a mocked [Shader]'s vector and matrix uploads as copies taken at call time. Render code reuses scratch
 * vectors, so `verify { uploadVec3f(name, v) }` matches against the vector's value at the end of the test, not at
 * the upload.
 */
class ShaderUploads private constructor() {
    val vec2 = ArrayList<Pair<String, Vector2f>>()
    val vec3 = ArrayList<Pair<String, Vector3f>>()
    val vec4 = ArrayList<Pair<String, Vector4f>>()
    val mat4 = ArrayList<Pair<String, Matrix4f>>()

    fun vec2(name: String): List<Vector2f> = vec2.filter { it.first == name }.map { it.second }
    fun vec3(name: String): List<Vector3f> = vec3.filter { it.first == name }.map { it.second }
    fun vec4(name: String): List<Vector4f> = vec4.filter { it.first == name }.map { it.second }
    fun mat4(name: String): List<Matrix4f> = mat4.filter { it.first == name }.map { it.second }

    companion object {
        /** Stubs [shader]'s vec2/3/4 and mat4 uploads; [shader] must be a mockk mock. Later stubs win. */
        fun record(shader: Shader): ShaderUploads {
            val r = ShaderUploads()
            every { shader.uploadVec2f(any(), any()) } answers { r.vec2 += firstArg<String>() to Vector2f(secondArg<Vector2f>()) }
            every { shader.uploadVec3f(any(), any()) } answers { r.vec3 += firstArg<String>() to Vector3f(secondArg<Vector3f>()) }
            every { shader.uploadVec4f(any(), any()) } answers { r.vec4 += firstArg<String>() to Vector4f(secondArg<Vector4f>()) }
            every { shader.uploadMat4f(any(), any()) } answers { r.mat4 += firstArg<String>() to Matrix4f(secondArg<Matrix4f>()) }
            return r
        }

        /** A relaxed mock [Shader] already recording. */
        fun recordingShader(): Pair<Shader, ShaderUploads> {
            val shader = mockk<Shader>(relaxed = true)
            return shader to record(shader)
        }
    }
}
