package com.pafoid.skate.templates

import com.pafoid.skate.templates.ObjMesh.Companion.SIDES
import com.pafoid.skate.templates.ObjMesh.Companion.UP
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector3fc

internal class MarbleRunSlab(
    private val half: Vector3f,
    private val gapBefore: Boolean,
    private val gapAfter: Boolean,
    centerZ: Float = 0f,
) {
    private val mesh = ObjMesh(half, Vector3f(0f, 0f, centerZ))
    private val top = half.y
    private val length = half.z
    private val inner = half.x - CHAMFER
    private val near = if (gapBefore) length - CHAMFER - LIP else length
    private val far = if (gapAfter) CHAMFER + LIP - length else -length

    fun build(railAcross: Boolean = false): ObjMesh {
        plate(listOf(-half.x, half.x), listOf(-length, length), MarbleRunPalette.WALL, -half.y, DOWN)
        plate(listOf(BORDER - inner, inner - BORDER), listOf(far, near), MarbleRunPalette.STONE)
        SIDES.forEach(::side)
        end(1f, gapBefore)
        end(-1f, gapAfter)
        arrows()
        if (railAcross) rail()
        return mesh
    }

    private fun plate(xs: List<Float>, zs: List<Float>, color: Vector3fc, y: Float = top, facing: Vector3fc = UP) =
        mesh.face(color, facing, listOf(
            Vector3f(xs[0], y, zs[0]), Vector3f(xs[1], y, zs[0]), Vector3f(xs[1], y, zs[1]), Vector3f(xs[0], y, zs[1]),
        ))

    private fun lengthwise(color: Vector3fc, facing: Vector3f, low: Vector2f, high: Vector2f) =
        mesh.face(color, facing, listOf(
            Vector3f(low, -length), Vector3f(low, length), Vector3f(high, length), Vector3f(high, -length),
        ))

    private fun crosswise(color: Vector3fc, facing: Vector3f, low: Vector3f, high: Vector3f) =
        mesh.face(color, facing, listOf(low, Vector3f(-low.x, low.y, low.z), Vector3f(-high.x, high.y, high.z), high))

    private fun side(side: Float) {
        val rim = Vector2f(side * half.x, top - CHAMFER)
        lengthwise(MarbleRunPalette.STONE, Vector3f(side, 0f, 0f), Vector2f(rim.x, -half.y), rim)
        lengthwise(MarbleRunPalette.CREAM, Vector3f(side, 1f, 0f), rim, Vector2f(side * inner, top))
        plate(listOf(side * (inner - BORDER), side * inner), listOf(far, near), MarbleRunPalette.NAVY)
    }

    private fun end(end: Float, gap: Boolean) {
        val z = end * length
        val rim = Vector3f(half.x, top - CHAMFER, z)
        crosswise(MarbleRunPalette.STONE, Vector3f(0f, 0f, end), Vector3f(half.x, -half.y, z), rim)
        if (gap) {
            val edge = z - end * CHAMFER
            crosswise(MarbleRunPalette.GOLD, Vector3f(0f, 1f, end), rim, Vector3f(inner, top, edge))
            plate(listOf(-inner, inner), listOf(edge, edge - end * LIP), MarbleRunPalette.GOLD)
        } else {
            crosswise(MarbleRunPalette.STONE, Vector3f(0f, 0f, end), rim, Vector3f(inner, top, z))
        }
    }

    private fun arrows() {
        val count = (2f * length / ARROW_SPACING).toInt()
        val wing = minOf(ARROW_HALF_WIDTH, half.x * 0.4f)
        val y = top + INLAY
        for (i in 0 until count) {
            val z = length - 2f * length * (i + 0.5f) / count
            for (side in SIDES) {
                mesh.face(MarbleRunPalette.TEAL, UP, listOf(
                    Vector3f(0f, y, z - 0.3f), Vector3f(0f, y, z),
                    Vector3f(side * wing, y, z + 0.6f), Vector3f(side * wing, y, z + 0.3f),
                ))
            }
        }
    }

    private fun rail() {
        val end = half.x - 0.1f
        val across = listOf(-end, end)
        plate(across, listOf(-RAIL, RAIL), MarbleRunPalette.DARK, top + INLAY)
        SIDES.forEach { plate(across, listOf(it * RAIL, it * (RAIL + 0.07f)), MarbleRunPalette.RED, top + INLAY) }
    }

    private companion object {
        const val CHAMFER = 0.05f
        const val BORDER = 0.26f
        const val LIP = 0.34f
        const val INLAY = 0.008f
        const val RAIL = 0.11f
        const val ARROW_SPACING = 5f
        const val ARROW_HALF_WIDTH = 0.62f
        val DOWN: Vector3fc = Vector3f(0f, -1f, 0f)
    }
}
