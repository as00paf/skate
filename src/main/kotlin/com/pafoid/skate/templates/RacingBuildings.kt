package com.pafoid.skate.templates

import org.joml.Vector3f
import org.joml.Vector3fc

internal object RacingBuildings {
    val MODELS: Map<String, () -> ObjMesh> = mapOf(
        "Building_Low" to { building(Vector3f(9f, 9f, 14f), linear(0.78f, 0.45f, 0.33f)) },
        "Building_Mid" to { building(Vector3f(9f, 18f, 12f), linear(0.83f, 0.76f, 0.62f)) },
        "Building_Tall" to { building(Vector3f(9.5f, 27f, 11f), linear(0.55f, 0.63f, 0.7f)) },
    )

    private val WINDOW: Vector3fc = linear(0.13f, 0.18f, 0.25f)
    private val ROOF: Vector3fc = linear(0.42f, 0.42f, 0.44f)
    private const val FLOOR = 3f
    private const val WINDOW_EVERY = 2.6f
    private const val PROUD = 0.02f

    private fun building(size: Vector3f, wall: Vector3fc) = ObjMesh().apply {
        val x = size.x / 2f
        val z = size.z / 2f
        val top = size.y
        box(Vector3f(-x, -0.5f, -z), Vector3f(x, top, z), wall)
        box(Vector3f(-x - 0.3f, top, -z - 0.3f), Vector3f(x + 0.3f, top + 0.6f, z + 0.3f), ROOF)
        box(Vector3f(-1.5f, top + 0.6f, -1.5f), Vector3f(1.5f, top + 2.2f, 1.5f), wall)
        for (floor in 0 until (top / FLOOR).toInt()) for (side in ObjMesh.SIDES) {
            windows(z, floor) { along, y -> Vector3f(side * (x + PROUD), y, along) }
            windows(x, floor) { along, y -> Vector3f(along, y, side * (z + PROUD)) }
        }
    }

    private fun ObjMesh.windows(half: Float, floor: Int, at: (Float, Float) -> Vector3f) {
        val count = (2f * half / WINDOW_EVERY).toInt()
        val low = floor * FLOOR + 0.9f
        val high = low + 1.5f
        for (i in 0 until count) {
            val left = -half + 2f * half * (i + 0.5f) / count - 0.7f
            val right = left + 1.4f
            face(WINDOW, at(0f, 0f), listOf(at(left, low), at(right, low), at(right, high), at(left, high)))
        }
    }
}
