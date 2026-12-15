package com.pafoid.skate.engine.gameplay

import org.joml.Vector3f

fun interface DebugLines {
    fun line(from: Vector3f, to: Vector3f, color: Vector3f)
}

/**
 * Whether the engine draws gameplay debug lines (navigation, AI, IK) at all. Read once when the engine starts: with it
 * off, those systems get no sink and skip building their lines. On by default; the Android player turns it off.
 */
object DebugDrawSettings {
    @Volatile
    var enabled: Boolean = true

    /** [lines] while debug drawing is on, else null. */
    fun <T : Any> sink(lines: T): T? = lines.takeIf { enabled }
}
