package com.pafoid.skate.templates

import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin

internal object RacingTrack {
    class Point(val s: Float, val position: Vector3f, val yaw: Float, val radius: Float) {
        val left: Vector3f get() = Vector3f(cos(yaw), 0f, -sin(yaw))

        fun beside(offset: Float, y: Float = position.y): Vector3f =
            Vector3f(left).mul(offset).add(position).also { it.y = y }
    }

    private class Piece(
        val name: String,
        val length: Float,
        val radius: Float = Float.POSITIVE_INFINITY,
        val turn: Float = 0f,
    ) {
        var from = 0f
        val start = Vector3f()
        var yaw = 0f

        fun at(s: Float): Point {
            val along = s - from
            if (turn == 0f) {
                val position = Vector3f(sin(yaw), 0f, cos(yaw)).mul(along).add(start)
                return Point(s, position, yaw, radius)
            }
            val heading = yaw + turn * along / length
            val side = sign(turn) * radius
            val position = Vector3f(start).add(side * (cos(yaw) - cos(heading)), 0f, side * (sin(heading) - sin(yaw)))
            return Point(s, position, heading, radius)
        }
    }

    const val HALF_WIDTH = 6f
    const val KERB = 1.2f

    private const val HAIRPIN_RADIUS = 14f
    private const val ESSES_RADIUS = 20f
    private const val ESSES_GAP = 80f
    private const val CHICANE_RADIUS = 30f
    private const val CHICANE_TURN = 40f
    private const val STRAIGHT = 360f
    private const val SHORT_STRAIGHT = 30f
    private const val BEND_RADIUS = HAIRPIN_RADIUS + ESSES_RADIUS + ESSES_GAP / 2f

    private fun corner(name: String, radius: Float, right: Float): Piece {
        val turn = Math.toRadians(-right.toDouble()).toFloat()
        return Piece(name, abs(turn) * radius, radius, turn)
    }

    private val chicaneLength = 4f * CHICANE_RADIUS * sin(Math.toRadians(CHICANE_TURN.toDouble())).toFloat()

    private val pieces: List<Piece> = listOf(
        Piece("straight", STRAIGHT),
        corner("hairpin", HAIRPIN_RADIUS, 180f),
        Piece("return", SHORT_STRAIGHT),
        corner("esses in", ESSES_RADIUS, -90f),
        Piece("esses", ESSES_GAP),
        corner("esses out", ESSES_RADIUS, 90f),
        Piece("approach", SHORT_STRAIGHT),
        corner("chicane in", CHICANE_RADIUS, CHICANE_TURN),
        corner("chicane", CHICANE_RADIUS, -2f * CHICANE_TURN),
        corner("chicane out", CHICANE_RADIUS, CHICANE_TURN),
        Piece("back straight", STRAIGHT - 2f * SHORT_STRAIGHT - 2f * ESSES_RADIUS - chicaneLength),
        corner("bend", BEND_RADIUS, 180f),
    ).also { list ->
        list.zipWithNext { piece, next ->
            val end = piece.at(piece.from + piece.length)
            next.from = end.s
            next.start.set(end.position)
            next.yaw = end.yaw
        }
    }

    val length: Float = pieces.last().let { it.from + it.length }

    fun start(name: String): Float = pieces.first { it.name == name }.from

    fun end(name: String): Float = pieces.first { it.name == name }.let { it.from + it.length }

    fun middle(name: String): Float = (start(name) + end(name)) / 2f

    val corners: List<ClosedFloatingPointRange<Float>>
        get() = pieces.filter { it.turn != 0f }.map { it.from..it.from + it.length }

    private const val JUMP_AFTER = 45f
    private const val JUMP_RISE = 14f
    private const val JUMP_FALL = 28f
    const val JUMP_HEIGHT = 0.9f

    val jump: ClosedFloatingPointRange<Float> =
        (start("back straight") + JUMP_AFTER).let { it..it + JUMP_RISE + JUMP_FALL }

    private fun height(s: Float): Float {
        val into = s - jump.start
        val rise = into / JUMP_RISE
        val fall = (into - JUMP_RISE) / JUMP_FALL
        return when {
            s <= jump.start || s >= jump.endInclusive -> 0f
            rise < 1f -> JUMP_HEIGHT * rise * rise
            else -> JUMP_HEIGHT * (0.5f + 0.5f * cos(fall * PI.toFloat()))
        }
    }

    fun at(s: Float): Point {
        val along = s.mod(length)
        return pieces.last { it.from <= along }.at(along).also { it.position.y = height(along) }
    }

    fun gap(from: Float, to: Float): Float = (to - from).mod(length)

    fun distance(x: Float, z: Float): Float =
        line.minOf { Vector3f(x - it.position.x, 0f, z - it.position.z).length() }

    private val line: List<Point> by lazy { (0 until length.toInt() step 4).map { at(it.toFloat()) } }

    fun chunks(from: Float, to: Float, longest: Float): List<Pair<Float, Float>> {
        val count = ceil((to - from) / longest).toInt()
        return (0 until count).map { from + (to - from) * it / count to from + (to - from) * (it + 1) / count }
    }

    fun stations(from: Float, to: Float): List<Float> {
        val marks = pieces.map { it.from } + jump.start + (jump.start + JUMP_RISE) + jump.endInclusive
        val edges = (listOf(from, to) + marks.filter { it > from && it < to }).distinct().sorted()
        return edges.zipWithNext().flatMap { (a, b) ->
            val step = when {
                a >= jump.start && b <= jump.endInclusive -> 1f
                pieces.last { it.from <= a }.turn != 0f -> 2f
                else -> 10f
            }
            val count = maxOf(1, ((b - a) / step).toInt())
            (0 until count).map { a + (b - a) * it / count }
        } + to
    }
}
