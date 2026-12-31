package com.pafoid.skate.templates

import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.joml.Vector3fc

internal enum class RoadSide(val sign: Float, val title: String) { LEFT(1f, "Left"), RIGHT(-1f, "Right") }

internal object RacingRoad {
    class Part(val name: String, val mesh: ObjMesh, val surface: SurfaceType?)

    private class Verge(
        val name: String,
        val side: RoadSide,
        val span: ClosedFloatingPointRange<Float>,
        val surface: SurfaceType,
        val color: Vector3fc,
    )

    private class RunOff(val side: RoadSide, val span: ClosedFloatingPointRange<Float>, val width: Float)

    private const val PIECE = 90f
    private const val BARRIER_OFFSET = 12f
    private const val BLEND = 25f
    private const val PATCH = 20f
    private const val PATCHES = RacingTemplate.START_LINE + 40f

    private val GRASS: Vector3fc = linear(0.36f, 0.56f, 0.27f)
    private val GRAVEL: Vector3fc = linear(0.74f, 0.65f, 0.48f)
    private val DIRT: Vector3fc = linear(0.55f, 0.39f, 0.24f)

    private val hairpin = around("hairpin", before = 20f)
    private val essesIn = around("esses in", before = 10f)
    private val essesOut = around("esses out", before = 10f)

    private val runOffs = listOf(
        RunOff(RoadSide.LEFT, hairpin, 22f),
        RunOff(RoadSide.RIGHT, essesIn, 14.5f),
        RunOff(RoadSide.LEFT, essesOut, 18f),
        RunOff(RoadSide.LEFT, around("bend", before = 0f), 16f),
    )

    private val verges = listOf(
        patch(0, "Surface_Concrete", SurfaceTypes.CONCRETE, linear(0.62f, 0.62f, 0.62f)),
        patch(1, "Surface_Sand", SurfaceTypes.SAND, linear(0.94f, 0.82f, 0.51f)),
        patch(2, "Surface_Snow", SurfaceTypes.SNOW, linear(0.95f, 0.97f, 1f)),
        patch(3, "Surface_Water", SurfaceTypes.WATER, linear(0.12f, 0.39f, 0.9f)),
        Verge(
            "Verge_Dirt", RoadSide.RIGHT, RacingTemplate.START_LINE..RacingTemplate.START_LINE + 80f,
            SurfaceTypes.DIRT, DIRT,
        ),
        gravel("GravelTrap_Hairpin", RoadSide.LEFT, hairpin.start - BLEND..hairpin.endInclusive),
        gravel("GravelTrap_EssesIn", RoadSide.RIGHT, essesIn),
        gravel("GravelTrap_EssesOut", RoadSide.LEFT, essesOut),
    )

    private fun around(corner: String, before: Float) =
        RacingTrack.start(corner) - before..RacingTrack.end(corner)

    private fun patch(index: Int, name: String, surface: SurfaceType, color: Vector3f): Verge {
        val from = PATCHES + index * PATCH
        return Verge(name, RoadSide.LEFT, from..from + PATCH, surface, color)
    }

    private fun gravel(name: String, side: RoadSide, span: ClosedFloatingPointRange<Float>) =
        Verge(name, side, span, SurfaceTypes.GRAVEL, GRAVEL)

    fun barrier(s: Float, side: RoadSide): Float =
        runOffs.filter { it.side == side }.maxOfOrNull { zone ->
            val before = RacingTrack.gap(s, zone.span.start)
            val after = RacingTrack.gap(zone.span.endInclusive, s)
            val inside = s.mod(RacingTrack.length) in zone.span
            val t = if (inside) 1f else (1f - minOf(before, after) / BLEND).coerceIn(0f, 1f)
            BARRIER_OFFSET + (zone.width - BARRIER_OFFSET) * t * t * (3f - 2f * t)
        } ?: BARRIER_OFFSET

    private fun verges(side: RoadSide): List<Part> {
        val own = verges.filter { it.side == side }.sortedBy { it.span.start }
        val ends = own.map { it.span.start } + RacingTrack.length
        val starts = listOf(0f) + own.map { it.span.endInclusive }
        val grass = starts.zip(ends).flatMap { (from, to) -> RacingTrack.chunks(from, to, PIECE) }
        return own.map {
            Part(it.name, verge(side, it.span.start, it.span.endInclusive, it.color), it.surface)
        } + grass.mapIndexed { i, (from, to) ->
            Part("Verge_${side.title}_$i", verge(side, from, to, GRASS), SurfaceTypes.GRASS)
        }
    }

    fun parts(): List<Part> {
        val pieces = RacingTrack.chunks(0f, RacingTrack.length, PIECE)
        fun split(name: String, surface: SurfaceType?, mesh: (Float, Float) -> ObjMesh) =
            pieces.mapIndexed { i, (from, to) -> Part("${name}_$i", mesh(from, to), surface) }
        return split("Road", SurfaceTypes.ASPHALT, ::asphalt) +
            split("Paint", null, ::roadPaint) +
            RacingTrack.corners.mapIndexed { i, span -> Part("Kerb_$i", kerbs(span), SurfaceTypes.CONCRETE) } +
            RoadSide.entries.flatMap { side ->
                verges(side) + split("Barrier_${side.title}", SurfaceTypes.CONCRETE) { a, b -> barrierWall(side, a, b) }
            }
    }
}
