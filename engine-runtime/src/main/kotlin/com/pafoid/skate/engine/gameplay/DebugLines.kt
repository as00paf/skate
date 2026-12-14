package com.pafoid.skate.engine.gameplay

import org.joml.Vector3f

fun interface DebugLines {
    fun line(from: Vector3f, to: Vector3f, color: Vector3f)
}
