package com.pafoid.skate.engine.gameplay

import org.joml.Vector3f

/** Receives world-space debug lines from gameplay systems; the engine sends them to the debug renderer. */
fun interface DebugLines {
    fun line(from: Vector3f, to: Vector3f, color: Vector3f)
}
