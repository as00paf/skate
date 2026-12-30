package com.pafoid.skate.templates

import com.pafoid.skate.templates.ObjMesh.Companion.UP
import com.pafoid.skate.templates.RacingTrack.HALF_WIDTH
import com.pafoid.skate.templates.RacingTrack.KERB
import org.joml.Vector3f
import org.joml.Vector3fc

private val ASPHALT: Vector3fc = Vector3f(0.05f, 0.045f, 0.045f)
private val PAVEMENT: Vector3fc = Vector3f(0.372f, 0.38f, 0.406f)
private val WHITE: Vector3fc = Vector3f(0.75f)
private val BLACK: Vector3fc = Vector3f(0.01f)
private val RED: Vector3fc = linear(0.8f, 0.15f, 0.12f)

private const val PAINT_HEIGHT = 0.012f
private const val DASH = 3f
private const val DASH_EVERY = 9f
private const val START_SQUARES = 12

private const val KERB_HEIGHT = 0.05f
private const val KERB_BLOCK = 2f
private const val KERB_BEYOND = 6f

private const val BARRIER_HEIGHT = 1.1f
private const val BARRIER_BAND = 0.66f
private const val BARRIER_FOOT = -0.3f
private const val BARRIER_THICKNESS = 0.5f
private const val BARRIER_BLOCK = 4f

private fun RoadSide.point(s: Float, offset: Float, lift: Float = 0f): Vector3f =
    RacingTrack.at(s).beside(sign * offset).add(0f, lift, 0f)

private fun RoadSide.foot(s: Float, beyond: Float = 0f, y: Float = 0f): Vector3f =
    RacingTrack.at(s).beside(sign * (RacingRoad.barrier(s, this) + beyond), y)

private fun ObjMesh.strip(
    stations: List<Float>, color: Vector3fc, inner: (Float) -> Vector3f, outer: (Float) -> Vector3f,
) = stations.zipWithNext { a, b -> face(color, UP, listOf(inner(a), outer(a), outer(b), inner(b))) }

internal fun asphalt(from: Float, to: Float) = ObjMesh().apply {
    val stations = RacingTrack.stations(from, to)
    strip(stations, ASPHALT, { RoadSide.LEFT.point(it, HALF_WIDTH) }, { RoadSide.RIGHT.point(it, HALF_WIDTH) })
}

internal fun verge(side: RoadSide, from: Float, to: Float, color: Vector3fc) = ObjMesh().apply {
    strip(RacingTrack.stations(from, to), color, { side.point(it, HALF_WIDTH) }, { side.foot(it) })
}

private fun ObjMesh.line(from: Float, to: Float, offsets: Pair<Float, Float>, color: Vector3fc = WHITE) {
    fun edge(offset: Float) = { s: Float -> RoadSide.LEFT.point(s, offset, PAINT_HEIGHT) }
    strip(RacingTrack.stations(from, to), color, edge(offsets.first), edge(offsets.second))
}

internal fun roadPaint(from: Float, to: Float) = ObjMesh().apply {
    for (side in ObjMesh.SIDES) line(from, to, side * (HALF_WIDTH - 0.15f) to side * (HALF_WIDTH - 0.4f))
    generateSequence(from) { it + DASH_EVERY }.takeWhile { it + DASH < to }
        .forEach { line(it, it + DASH, 0.12f to -0.12f) }
    if (RacingTemplate.START_LINE in from..to) startLine()
}

private fun ObjMesh.startLine() {
    val square = 2f * HALF_WIDTH / START_SQUARES
    for (i in 0 until 2 * START_SQUARES) {
        val row = i / START_SQUARES
        val from = RacingTemplate.START_LINE + row * square
        val x = i % START_SQUARES * square - HALF_WIDTH
        line(from, from + square, x to x + square, if ((row + i) % 2 == 0) WHITE else BLACK)
    }
}

internal fun kerbs(span: ClosedFloatingPointRange<Float>) = ObjMesh().apply {
    val blocks = RacingTrack.chunks(span.start - KERB_BEYOND, span.endInclusive + KERB_BEYOND, KERB_BLOCK)
    blocks.forEachIndexed { i, (from, to) ->
        val color = if (i % 2 == 0) RED else WHITE
        for (side in RoadSide.entries) {
            val top = { s: Float -> side.point(s, HALF_WIDTH + KERB / 2f, KERB_HEIGHT) }
            strip(listOf(from, to), color, { side.point(it, HALF_WIDTH) }, top)
            strip(listOf(from, to), color, top) { side.point(it, HALF_WIDTH + KERB) }
        }
    }
}

internal fun barrierWall(side: RoadSide, from: Float, to: Float) = ObjMesh().apply {
    RacingTrack.stations(from, to).zipWithNext { a, b ->
        val inward = RacingTrack.at(a).left.mul(-side.sign)
        val corner = RacingTrack.at((a + b) / 2f).radius.isFinite()
        val block = if ((a / BARRIER_BLOCK).toInt() % 2 == 0) RED else WHITE
        val band = if (corner) block else PAVEMENT
        fun wall(color: Vector3fc, heights: Pair<Float, Float>, beyond: Float, facing: Vector3fc) {
            val (low, high) = heights
            val foot = listOf(side.foot(a, beyond, low), side.foot(b, beyond, low))
            face(color, facing, foot + listOf(side.foot(b, beyond, high), side.foot(a, beyond, high)))
        }
        wall(PAVEMENT, BARRIER_FOOT to BARRIER_BAND, 0f, inward)
        wall(band, BARRIER_BAND to BARRIER_HEIGHT, 0f, inward)
        wall(PAVEMENT, BARRIER_FOOT to BARRIER_HEIGHT, BARRIER_THICKNESS, Vector3f(inward).negate())
        strip(listOf(a, b), band, { side.foot(it, 0f, BARRIER_HEIGHT) }) {
            side.foot(it, BARRIER_THICKNESS, BARRIER_HEIGHT)
        }
    }
}
