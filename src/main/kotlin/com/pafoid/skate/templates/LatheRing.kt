package com.pafoid.skate.templates

import com.pafoid.skate.templates.ObjMesh.Companion.TEXTURE_METRES
import com.pafoid.skate.templates.ObjMesh.Companion.TURN
import com.pafoid.skate.templates.ObjMesh.Companion.UP
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal class LatheRing(val radius: Float, val y: Float, val color: Vector3fc)

internal fun ObjMesh.lathe(rings: List<LatheRing>, segments: Int, center: Vector3f = Vector3f(), topTilt: Float = 0f) {
    val top = rings.last()
    val bands = rings.zipWithNext().filterNot { (low, high) -> low.radius == high.radius && low.y == high.y }
    fun point(ring: LatheRing, angle: Float): Vector3f {
        val tilt = if (ring === top) topTilt * cos(angle) else 0f
        return Vector3f(ring.radius * cos(angle), ring.y + tilt, ring.radius * sin(angle)).add(center)
    }
    for (i in 0 until segments) {
        val from = TURN * i / segments
        val to = TURN * (i + 1) / segments
        for ((low, high) in bands) {
            val step = low.radius - high.radius
            val repeats = maxOf(1, (TURN * maxOf(low.radius, high.radius) / TEXTURE_METRES).roundToInt())
            fun corner(ring: LatheRing, angle: Float): ObjCorner {
                val v = if (ring === low) ring.y + abs(step) else ring.y
                return ObjCorner(point(ring, angle), ring.color, Vector2f(repeats * TEXTURE_METRES * angle / TURN, v))
            }
            val middle = (from + to) / 2f
            val outward = Vector3f(cos(middle), 0f, sin(middle)).mul(high.y - low.y).add(0f, step, 0f)
            face(outward, buildList {
                add(corner(low, from))
                if (low.radius > 0f) add(corner(low, to))
                if (high.radius > 0f) add(corner(high, to))
                add(corner(high, from))
            })
        }
        if (top.radius > 0f) {
            face(top.color, UP, listOf(Vector3f(0f, top.y, 0f).add(center), point(top, from), point(top, to)))
        }
    }
}
