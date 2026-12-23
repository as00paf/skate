package com.pafoid.skate.templates

import com.pafoid.skate.templates.MarbleRunPalette.CREAM
import com.pafoid.skate.templates.MarbleRunPalette.GOLD
import com.pafoid.skate.templates.MarbleRunPalette.NAVY
import com.pafoid.skate.templates.MarbleRunPalette.RED
import com.pafoid.skate.templates.MarbleRunPalette.STEEL
import com.pafoid.skate.templates.MarbleRunPalette.STONE
import com.pafoid.skate.templates.MarbleRunPalette.WALL
import com.pafoid.skate.templates.MarbleRunPalette.WET
import com.pafoid.skate.templates.MarbleRunPier.Companion.BED
import com.pafoid.skate.templates.MarbleRunPier.Companion.SEA
import com.pafoid.skate.templates.ObjMesh.Companion.SIDES
import com.pafoid.skate.templates.ObjMesh.Companion.TURN
import com.pafoid.skate.templates.ObjMesh.Companion.UP
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal object MarbleRunProps {
    private const val ARCH_RADIUS = 3.45f
    private const val ARCH_CENTER_Y = 0.9f

    fun spikes(half: Vector3f) = ObjMesh(half).apply {
        chamferedBox(half, 0.02f, RED)
        val cone = listOf(LatheRing(0.1f, 0f, RED), LatheRing(0.045f, 0.1f, RED), LatheRing(0f, 0.19f, CREAM))
        for (i in 0 until 4) for (j in 0 until 4) {
            lathe(cone, 10, Vector3f(half.x * (2 * i - 3) / 4f, half.y, half.z * (2 * j - 3) / 4f))
        }
    }

    fun hazardBlock(half: Vector3f) = ObjMesh(half).apply {
        chamferedBox(half, 0.06f, RED)
        val count = (2f * half.x / 0.55f).toInt()
        val step = 2f * half.x / count
        val low = 0.1f - half.y
        for (side in SIDES) for (i in 0 until count) {
            val x = -half.x + step * i + 0.08f
            val z = side * (half.z + 0.006f)
            face(CREAM, Vector3f(0f, 0f, side), listOf(
                Vector3f(x, low, z), Vector3f(x + step * 0.42f, low, z), Vector3f(
                    x + step * 0.77f, -low, z,
                ), Vector3f(x + step * 0.35f, -low, z),
            ))
        }
    }

    fun crusherFrame() = ObjMesh().apply {
        for (side in SIDES) {
            box(Vector3f(side * 1.625f - 0.375f, -0.42f, -0.3f), Vector3f(side * 1.625f + 0.375f, -0.08f, 0.3f), STEEL)
            box(Vector3f(side * 1.76f - 0.14f, -0.42f, -0.2f), Vector3f(side * 1.76f + 0.14f, 3.75f, 0.2f), NAVY)
        }
        box(Vector3f(-2f, 3.75f, -0.26f), Vector3f(2f, 4f, 0.26f), NAVY)
        box(Vector3f(-2.05f, 4f, -0.3f), Vector3f(2.05f, 4.06f, 0.3f), GOLD)
    }

    fun goalPad(half: Vector3f) = ObjMesh(half).apply {
        box(Vector3f(half).negate(), half, GOLD)
        val y = half.y + 0.004f
        for ((inner, outer) in listOf(0.86f to 1.12f, 0.42f to 0.62f, 0f to 0.2f)) ring(inner, outer, y)
    }

    private fun ObjMesh.ring(inner: Float, outer: Float, y: Float, steps: Int = 40) {
        fun point(radius: Float, step: Int) =
            (TURN * step / steps).let { Vector3f(radius * cos(it), y, radius * sin(it)) }
        for (i in 0 until steps) {
            face(
                NAVY, UP,
                listOfNotNull(
                    point(outer, i), point(outer, i + 1), point(inner, i + 1), point(inner, i).takeIf { inner > 0f },
                ),
            )
        }
    }

    fun goalArch() = ObjMesh().apply {
        for (side in SIDES) {
            fun block(halfX: Float, low: Float, high: Float, halfZ: Float, color: Vector3fc) =
                box(
                    Vector3f(side * ARCH_RADIUS - halfX, low, -halfZ),
                    Vector3f(side * ARCH_RADIUS + halfX, high, halfZ), color,
                )
            block(0.42f, -0.72f, -0.5f, 0.4f, STONE)
            block(0.3f, -0.5f, -0.3f, 0.32f, CREAM)
            block(0.22f, -0.3f, ARCH_CENTER_Y - 0.16f, 0.24f, CREAM)
            block(0.28f, ARCH_CENTER_Y - 0.16f, ARCH_CENTER_Y, 0.3f, GOLD)
        }
        val stones = 22
        val span = PI.toFloat() / stones
        repeat(stones) { voussoir(span * it, span * (it + 1), if (it % 2 == 0) GOLD else CREAM) }
    }

    private fun ObjMesh.voussoir(from: Float, to: Float, color: Vector3fc) {
        val depth = 0.24f
        fun point(radius: Float, angle: Float, z: Float) =
            Vector3f(radius * cos(angle), ARCH_CENTER_Y + radius * sin(angle), z)
        val inner = ARCH_RADIUS - depth
        val outer = ARCH_RADIUS + depth
        for (side in SIDES) {
            val z = side * depth
            face(
                color, Vector3f(0f, 0f, side),
                listOf(point(inner, from, z), point(outer, from, z), point(outer, to, z), point(inner, to, z)),
            )
            val radius = ARCH_RADIUS + side * depth
            val outward = Vector3f(cos((from + to) / 2f), sin((from + to) / 2f), 0f).mul(side)
            face(
                color, outward,
                listOf(
                    point(radius, from, -depth), point(radius, from, depth), point(radius, to, depth),
                    point(radius, to, -depth),
                ),
            )
        }
    }

    fun gem() = ObjMesh().apply {
        val sides = 8
        fun point(radius: Float, y: Float, step: Int) =
            (TURN * step / sides).let { Vector3f(radius * cos(it), y, radius * sin(it)) }
        fun facet(brightness: Float) = Vector3f(0.04f, 0.75f, 1f).mul(brightness)
        for (i in 0 until sides) {
            val brightness = 0.55f + 0.45f * ((i * 5) % sides) / (sides - 1)
            val outward = point(1f, 0f, i).add(point(1f, 0f, i + 1))
            face(
                Vector3f(0.45f, 0.95f, 1f), UP,
                listOf(point(0.55f, 0.75f, i), point(0.55f, 0.75f, i + 1), Vector3f(0f, 0.75f, 0f)),
            )
            face(facet(brightness), Vector3f(outward).add(0f, 1f, 0f), listOf(
                point(0.55f, 0.75f, i), point(0.55f, 0.75f, i + 1), point(1f, 0.3f, i + 1), point(1f, 0.3f, i),
            ))
            face(
                facet(1.3f - brightness), Vector3f(outward).add(0f, -1f, 0f),
                listOf(point(1f, 0.3f, i), point(1f, 0.3f, i + 1), Vector3f(0f, -1.25f, 0f)),
            )
        }
    }

    fun column(top: Float, broken: Boolean) = ObjMesh().apply {
        val shaft = listOf(
            LatheRing(1.5f, BED, WET), LatheRing(1.5f, SEA + 0.5f, WET), LatheRing(1.25f, SEA + 0.5f, WET),
            LatheRing(1.25f, SEA + 0.9f, WALL), LatheRing(1f, SEA + 1f, WALL), LatheRing(0.88f, top, STONE),
        )
        val capital = listOf(
            LatheRing(1.2f, top + 0.35f, STONE), LatheRing(1.35f, top + 0.4f, STONE),
            LatheRing(1.35f, top + 0.8f, CREAM),
        )
        lathe(if (broken) shaft else shaft + capital, 18, topTilt = if (broken) 0.35f else 0f)
    }

    fun lighthouse() = ObjMesh().apply {
        lathe(listOf(
            LatheRing(13f, BED, WET), LatheRing(11f, SEA + 0.5f, WET),
            LatheRing(8f, SEA + 1.8f, WALL), LatheRing(6.5f, SEA + 2.1f, WALL),
            LatheRing(2.3f, SEA + 2.1f, CREAM), LatheRing(2.1f, -3f, CREAM),
            LatheRing(2.1f, -3f, RED), LatheRing(1.95f, -1.2f, RED),
            LatheRing(1.95f, -1.2f, CREAM), LatheRing(1.8f, 0.6f, CREAM),
            LatheRing(2.3f, 0.8f, STONE), LatheRing(2.3f, 1.05f, NAVY),
            LatheRing(1.2f, 1.05f, GOLD), LatheRing(1.2f, 2.6f, GOLD),
            LatheRing(1.7f, 2.6f, NAVY), LatheRing(0f, 4f, NAVY),
        ), 24)
    }
}
