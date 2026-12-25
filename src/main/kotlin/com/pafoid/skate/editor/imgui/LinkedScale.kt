package com.pafoid.skate.editor.imgui

import org.joml.Vector3f

internal fun linkedScale(start: Vector3f, axis: Int, value: Float): Vector3f {
    val from = start[axis]
    if (from == 0f) {
        val allZero = start.x == 0f && start.y == 0f && start.z == 0f
        return if (allZero) Vector3f(value) else Vector3f(start).setComponent(axis, value)
    }
    return Vector3f(start).mul(value / from).setComponent(axis, value)
}
