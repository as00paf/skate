package com.pafoid.skate.templates

import com.pafoid.skate.templates.ObjMesh.Companion.SIDES
import com.pafoid.skate.templates.ObjMesh.Companion.axisVector
import org.joml.Vector3f
import org.joml.Vector3fc

private val WINDING = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)

internal fun ObjMesh.box(low: Vector3f, high: Vector3f, color: Vector3fc) {
    val center = Vector3f(low).add(high).mul(0.5f)
    val half = Vector3f(high).sub(low).mul(0.5f)
    for (axis in 0..2) for (side in SIDES) {
        face(color, axisVector(axis, side), boxSide(half, axis, side, 0f).map { it.add(center) })
    }
}

internal fun ObjMesh.chamferedBox(half: Vector3f, chamfer: Float, color: Vector3fc) {
    for (axis in 0..2) {
        for (side in SIDES) face(color, axisVector(axis, side), boxSide(half, axis, side, chamfer))
        for (b in SIDES) for (c in SIDES) {
            val outward = Vector3f(axisVector((axis + 1) % 3, b)).add(axisVector((axis + 2) % 3, c))
            face(color, outward, chamferedEdge(half, chamfer, axis, outward))
        }
    }
    for (x in SIDES) for (y in SIDES) for (z in SIDES) {
        val outward = Vector3f(x, y, z)
        val inner = Vector3f(half).sub(Vector3f(chamfer)).mul(outward)
        face(color, outward, (0..2).map { Vector3f(inner).setComponent(it, half[it] * outward[it]) })
    }
}

private fun chamferedEdge(half: Vector3f, chamfer: Float, along: Int, outward: Vector3f): List<Vector3f> {
    val b = (along + 1) % 3
    val c = (along + 2) % 3
    fun corner(end: Float, onB: Boolean) = Vector3f().apply {
        setComponent(along, end * (half[along] - chamfer))
        setComponent(b, outward[b] * (half[b] - if (onB) 0f else chamfer))
        setComponent(c, outward[c] * (half[c] - if (onB) chamfer else 0f))
    }
    return listOf(corner(-1f, true), corner(1f, true), corner(1f, false), corner(-1f, false))
}

private fun boxSide(half: Vector3f, axis: Int, side: Float, inset: Float): List<Vector3f> {
    val b = (axis + 1) % 3
    val c = (axis + 2) % 3
    return WINDING.map { (sideB, sideC) ->
        Vector3f().apply {
            setComponent(axis, side * half[axis])
            setComponent(b, sideB * (half[b] - inset))
            setComponent(c, sideC * (half[c] - inset))
        }
    }
}
