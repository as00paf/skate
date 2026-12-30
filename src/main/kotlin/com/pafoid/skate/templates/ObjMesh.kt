package com.pafoid.skate.templates

import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector3fc
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow

private const val GAMMA = 2.2f

internal fun linear(red: Float, green: Float, blue: Float) =
    Vector3f(red.pow(GAMMA), green.pow(GAMMA), blue.pow(GAMMA))

internal class ObjCorner(val position: Vector3fc, val color: Vector3fc, val uv: Vector2f? = null)

internal class ObjMesh(private val scale: Vector3f = Vector3f(1f), private val textureOrigin: Vector3f = Vector3f()) {
    private val vertices = StringBuilder()
    private val uvs = StringBuilder()
    private val normals = StringBuilder()
    private val triangles = StringBuilder()
    var vertexCount = 0
        private set
    val min = Vector3f(Float.MAX_VALUE)
    val max = Vector3f(-Float.MAX_VALUE)

    fun face(color: Vector3fc, facing: Vector3fc, corners: List<Vector3f>) =
        face(facing, corners.map { ObjCorner(it, color) })

    fun face(facing: Vector3fc, corners: List<ObjCorner>) {
        val origin = corners[0].position
        val normal =
            Vector3f(corners[1].position).sub(origin).cross(Vector3f(corners[2].position).sub(origin)).normalize()
        val flipped = normal.dot(facing) < 0f
        if (flipped) normal.negate()
        val ordered = if (flipped) corners.asReversed() else corners
        ordered.forEach { add(it, normal) }
        val first = vertexCount - ordered.size + 1
        for (i in 1 until ordered.size - 1) {
            val triangle = listOf(first, first + i, first + i + 1)
            triangles.append(triangle.joinToString(" ", "f ", "\n") { "$it/$it/$it" })
        }
    }

    private fun add(corner: ObjCorner, normal: Vector3f) {
        val p = Vector3f(corner.position).div(scale)
        val n = Vector3f(normal).div(scale).normalize()
        val uv = corner.uv ?: planarUv(Vector3f(corner.position).add(textureOrigin), normal)
        vertices.append(line("v", p.x, p.y, p.z, corner.color.x(), corner.color.y(), corner.color.z()))
        uvs.append(line("vt", uv.x / TEXTURE_METRES, uv.y / TEXTURE_METRES))
        normals.append(line("vn", n.x, n.y, n.z))
        min.min(corner.position)
        max.max(corner.position)
        vertexCount++
    }

    private fun planarUv(p: Vector3f, normal: Vector3f): Vector2f = when {
        abs(normal.x) > abs(normal.y) && abs(normal.x) > abs(normal.z) -> Vector2f(p.z, p.y)
        abs(normal.y) > abs(normal.z) -> Vector2f(p.x, p.z)
        else -> Vector2f(p.x, p.y)
    }

    private fun line(tag: String, vararg values: Float): String =
        values.joinToString(" ", "$tag ", "\n") { String.format(Locale.ROOT, "%.4f", it) }

    fun write(file: File) {
        file.parentFile.mkdirs()
        file.writeText("o ${file.nameWithoutExtension}\n$vertices$uvs$normals$triangles")
    }

    companion object {
        const val TEXTURE_METRES = 2f
        const val TURN = (2 * PI).toFloat()
        val UP: Vector3fc = Vector3f(0f, 1f, 0f)
        val SIDES = listOf(-1f, 1f)

        fun axisVector(axis: Int, side: Float): Vector3f = Vector3f().setComponent(axis, side)
    }
}
