package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.templates.ObjMesh
import org.joml.Vector3f
import org.joml.Vector3fc

private val QUAD = listOf(0 to 0, 1 to 0, 1 to 1, 0 to 1)

internal class SolidMesh {
    val mesh = ObjMesh()
    val hulls = mutableListOf<List<Vector3f>>()

    fun box(
        low: Vector3f, high: Vector3f, color: Vector3fc, solid: Boolean = false,
        place: (Vector3f) -> Vector3f = { it },
    ) {
        val ends = listOf(low, high)
        fun corner(x: Int, y: Int, z: Int) = place(Vector3f(ends[x].x, ends[y].y, ends[z].z))
        val center = place(Vector3f(low).add(high).mul(0.5f))
        for (axis in 0..2) for (side in 0..1) {
            val corners = QUAD.map { (b, c) ->
                val i = IntArray(3).also { it[axis] = side; it[(axis + 1) % 3] = b; it[(axis + 2) % 3] = c }
                corner(i[0], i[1], i[2])
            }
            val middle = corners.fold(Vector3f()) { sum, corner -> sum.add(corner) }.div(corners.size.toFloat())
            mesh.face(color, middle.sub(center), corners)
        }
        if (solid) hulls += hull(low, high, place)
    }

    fun block(low: Vector3f, high: Vector3f, place: (Vector3f) -> Vector3f = { it }) {
        hulls += hull(low, high, place)
    }

    fun beam(from: Vector3f, to: Vector3f, half: Float, color: Vector3fc) {
        val along = Vector3f(to).sub(from)
        val length = along.length()
        along.normalize()
        val side = Vector3f(along).cross(if (along.y * along.y > 0.9f) Vector3f(1f, 0f, 0f) else Vector3f(ObjMesh.UP))
            .normalize()
        val up = Vector3f(side).cross(along)
        box(Vector3f(-half, -half, 0f), Vector3f(half, half, length), color) { p ->
            Vector3f(from).fma(p.x, side).fma(p.y, up).fma(p.z, along)
        }
    }

    private fun hull(low: Vector3f, high: Vector3f, place: (Vector3f) -> Vector3f) =
        listOf(low.x, high.x).flatMap { x ->
            listOf(low.y, high.y).flatMap { y -> listOf(low.z, high.z).map { z -> place(Vector3f(x, y, z)) } }
        }
}
