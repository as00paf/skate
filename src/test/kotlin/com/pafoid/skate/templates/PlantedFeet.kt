package com.pafoid.skate.templates

import org.joml.Vector3f
import kotlin.math.hypot

object PlantedFeet {
    private const val ON_GROUND = 0.015f
    private const val FPS = 60f

    class Seen(val body: Vector3f, val soles: List<Vector3f>)

    fun slides(frames: List<Seen>, ground: Float): List<Float> = frames.zipWithNext().mapNotNull { (a, b) ->
        val speed = hypot(b.body.x - a.body.x, b.body.z - a.body.z) * FPS
        val down = a.soles.indices.minBy { maxOf(a.soles[it].y, b.soles[it].y) }
        val from = a.soles[down]
        val to = b.soles[down]
        (hypot(to.x - from.x, to.z - from.z) * FPS / speed).takeIf { maxOf(from.y, to.y) - ground < ON_GROUND }
    }
}
