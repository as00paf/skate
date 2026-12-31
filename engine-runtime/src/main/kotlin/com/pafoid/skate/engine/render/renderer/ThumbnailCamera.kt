package com.pafoid.skate.engine.render.renderer

import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

private const val FOV_DEGREES = 45.0
private const val FILL = 0.9f
private const val MIN_GAP_SHARE = 0.05f
private const val MIN_GAP = 1e-3f

/** A square perspective camera; [near] and [far] enclose the framed model. */
class ThumbnailCamera private constructor(val eye: Vector3f, val near: Float, val far: Float) {
    val view: Matrix4f = Matrix4f().setLookAt(eye, Vector3f(eye).sub(TOWARDS_EYE), UP)
    val projection: Matrix4f = Matrix4f().perspective(Math.toRadians(FOV_DEGREES).toFloat(), 1f, near, far)

    companion object {
        private val UP: Vector3fc = Vector3f(0f, 1f, 0f)
        private val TOWARDS_EYE: Vector3fc = Vector3f(1f, 1f, 1f).normalize()
        private val RIGHT: Vector3fc = Vector3f(UP).cross(TOWARDS_EYE).normalize()
        private val ABOVE: Vector3fc = Vector3f(TOWARDS_EYE).cross(RIGHT)
        private val UNIT_CUBE = listOf(floatArrayOf(-0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f))

        /**
         * The closest camera, from a fixed direction, that sees every vertex, whatever the model's size and distance
         * from its origin. [vertexArrays] hold xyz triples; without any, it frames a unit cube.
         */
        fun framing(vertexArrays: List<FloatArray>): ThumbnailCamera {
            val vertices = vertexArrays.filter { it.size >= 3 }.ifEmpty { UNIT_CUBE }
            val origin = vertices.first().let { Vector3f(it[0], it[1], it[2]) }
            val slope = FILL * tan(Math.toRadians(FOV_DEGREES / 2)).toFloat()
            val horizontal = Extent()
            val vertical = Extent()
            val depth = Extent()
            val point = Vector3f()
            for (array in vertices) for (i in 0..array.size - 3 step 3) {
                point.set(array[i], array[i + 1], array[i + 2]).sub(origin)
                val away = -point.dot(TOWARDS_EYE)
                horizontal.add(point.dot(RIGHT), slope * away)
                vertical.add(point.dot(ABOVE), slope * away)
                depth.add(away, 0f)
            }
            val gap = max(MIN_GAP, MIN_GAP_SHARE * max(depth.size, max(horizontal.size, vertical.size)))
            val eyeDepth = min(-max(horizontal.reach, vertical.reach) / slope, depth.lowest - gap)
            val eye = Vector3f(origin)
                .fma(horizontal.middle, RIGHT)
                .fma(vertical.middle, ABOVE)
                .fma(-eyeDepth, TOWARDS_EYE)
            return ThumbnailCamera(eye, (depth.lowest - eyeDepth) / 2f, (depth.highest - eyeDepth) * 2f)
        }
    }

    /** One view axis: its plain range, and the two sides of the view cone that touch the vertices. */
    private class Extent {
        var lowest = Float.POSITIVE_INFINITY
            private set
        var highest = Float.NEGATIVE_INFINITY
            private set
        private var highSide = Float.NEGATIVE_INFINITY
        private var lowSide = Float.NEGATIVE_INFINITY

        val size get() = highest - lowest
        val middle get() = (highSide - lowSide) / 2f
        val reach get() = (highSide + lowSide) / 2f

        fun add(value: Float, coneWidth: Float) {
            lowest = min(lowest, value)
            highest = max(highest, value)
            highSide = max(highSide, value - coneWidth)
            lowSide = max(lowSide, -value - coneWidth)
        }
    }
}
