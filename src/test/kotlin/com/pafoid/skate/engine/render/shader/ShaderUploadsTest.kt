package com.pafoid.skate.engine.render.shader

import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ShaderUploadsTest {
    @Test
    fun record_KeepsTheValueAtCallTime_WhenTheCallerReusesItsVector() {
        val (shader, uploads) = ShaderUploads.recordingShader()
        val v2 = Vector2f(1f, 2f)
        val v3 = Vector3f(1f, 2f, 3f)
        val v4 = Vector4f(1f, 2f, 3f, 4f)
        val m = Matrix4f().translation(1f, 2f, 3f)
        shader.uploadVec2f("a", v2); v2.set(9f)
        shader.uploadVec3f("b", v3); v3.set(9f)
        shader.uploadVec4f("c", v4); v4.set(9f)
        shader.uploadMat4f("d", m); m.identity()
        shader.uploadVec3f("b", v3)

        assertEquals(listOf(Vector2f(1f, 2f)), uploads.vec2("a"))
        assertEquals(listOf(Vector3f(1f, 2f, 3f), Vector3f(9f)), uploads.vec3("b"))
        assertEquals(listOf("c" to Vector4f(1f, 2f, 3f, 4f)), uploads.vec4)
        assertEquals(listOf(Matrix4f().translation(1f, 2f, 3f)), uploads.mat4("d"))
        assertEquals(emptyList<Vector3f>(), uploads.vec3("a"))
    }
}
