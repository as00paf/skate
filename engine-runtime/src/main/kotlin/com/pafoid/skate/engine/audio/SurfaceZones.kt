package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Surfaces made for [SurfaceZone]s, with placeholder sets under `Sounds/Surfaces/<id>/`. They are not terrain or
 * material surfaces: physics and the surface lists never see them. A project `.sksurface` of the same id wins.
 */
object OverlaySurfaces {
    /** Splashes: footsteps and landings in a shallow puddle, and a wet swish for wheels. */
    val PUDDLE: SurfaceType = SurfaceTypes.WATER.copy(id = "puddle", audio = "surface.puddle", debugColor = 0x50A0FF)

    /** Crunches: footsteps on broken glass, and a crackle for wheels. */
    val GLASS_SHARDS: SurfaceType = SurfaceTypes.CONCRETE.copy(
        id = "glass_shards", audio = "surface.glass_shards", particles = "", sparkle = 0.6f, debugColor = 0xC8FFF0,
    )

    val ALL: List<SurfaceType> = listOf(PUDDLE, GLASS_SHARDS)

    fun find(id: String): SurfaceType? = ALL.firstOrNull { it.id == id }

    /** The project's or a built-in surface, then an overlay; anything else is [SurfaceTypes.DEFAULT]. */
    fun resolve(id: String): SurfaceType = SurfaceTypes.find(id) ?: find(id) ?: SurfaceTypes.DEFAULT
}

/** A [SurfaceZone] placed in the world for one frame. Mutable so the audio system reuses one per zone. */
class SurfaceZoneVolume {
    val center = Vector3f()

    /** World to zone axes. */
    val inverseRotation = Quaternionf()

    /** Absolute world scale: the box's half-size, or the sphere's radius on its largest axis. */
    val halfExtents = Vector3f(1f)
    var shape = SurfaceZoneShape.BOX
    var surface: SurfaceType = OverlaySurfaces.PUDDLE
    var mode = SurfaceZoneMode.LAYER
    var falloff = 0f
    var priority = 0

    private val local = Vector3f()

    /** 0 outside, 1 deeper than [falloff] metres inside; a box measures depth from its sides only. */
    fun weight(point: Vector3f): Float {
        inverseRotation.transform(point.sub(center, local))
        val h = halfExtents
        val depth = when (shape) {
            SurfaceZoneShape.BOX -> if (abs(local.y) > h.y) -1f else min(h.x - abs(local.x), h.z - abs(local.z))
            SurfaceZoneShape.SPHERE -> max(h.x, max(h.y, h.z)) - local.length()
        }
        return when {
            depth < 0f -> 0f
            falloff <= 0f -> 1f
            else -> (depth / falloff).coerceIn(0f, 1f)
        }
    }
}

/** A one-shot hears a replace zone from this weight up. */
const val ONE_SHOT_REPLACE_WEIGHT = 0.5f

/** The zones heard at one point: at most one [replace] and one [layer] surface, each with its weight. */
class SurfaceZoneResult {
    var replace: SurfaceType? = null
    var replaceWeight = 0f
    var layer: SurfaceType? = null
    var layerWeight = 0f

    val isEmpty: Boolean get() = replace == null && layer == null

    fun clear() {
        replace = null; replaceWeight = 0f
        layer = null; layerWeight = 0f
    }

    /** A one-shot is not cross-faded: the replace surface is heard from halfway into its falloff. */
    fun oneShotSurface(ground: SurfaceType): SurfaceType {
        val r = replace ?: return ground
        return if (replaceWeight >= ONE_SHOT_REPLACE_WEIGHT) r else ground
    }

    /** The layer to play over [heard], or null when there is none or it is the same surface. */
    fun layerOver(heard: SurfaceType): SurfaceType? = layer?.takeIf { it.id != heard.id && layerWeight > 0f }

    /**
     * After [SurfaceLoopMix.setTargets]: the replace surface takes its weight of every target, and the layer is added
     * at [level] times its weight.
     */
    fun applyTo(mix: SurfaceLoopMix, level: Float) {
        replace?.let { mix.replaceTargets(it, replaceWeight) }
        val l = layer ?: return
        if (l.id != replace?.id || replaceWeight <= 0f) mix.addTarget(l, level * layerWeight)
    }
}

object SurfaceZones {
    /**
     * Per mode, the zone with the highest priority whose weight at [point] is above 0; ties go to the larger weight,
     * then to the first in [zones].
     */
    fun resolve(point: Vector3f, zones: List<SurfaceZoneVolume>, out: SurfaceZoneResult): SurfaceZoneResult {
        out.clear()
        var replacePriority = Int.MIN_VALUE
        var layerPriority = Int.MIN_VALUE
        for (zone in zones) {
            val w = zone.weight(point)
            if (w <= 0f) continue
            when (zone.mode) {
                SurfaceZoneMode.REPLACE -> if (wins(zone.priority, w, replacePriority, out.replaceWeight)) {
                    out.replace = zone.surface; out.replaceWeight = w; replacePriority = zone.priority
                }
                SurfaceZoneMode.LAYER -> if (wins(zone.priority, w, layerPriority, out.layerWeight)) {
                    out.layer = zone.surface; out.layerWeight = w; layerPriority = zone.priority
                }
            }
        }
        return out
    }

    private fun wins(priority: Int, weight: Float, bestPriority: Int, bestWeight: Float): Boolean =
        priority > bestPriority || (priority == bestPriority && weight > bestWeight)
}
