package com.pafoid.skate.engine.environment

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** What [WaterQueries.sample] found at a point: all values in world space. */
class WaterSample {
    /** World Y of the moving surface. */
    var surfaceY = 0f
    val normal = Vector3f(WORLD_UP)
    /** Flow in world XZ (y = 0), m/s. */
    val flow = Vector3f()
    var density = 1000f
    var linearDrag = 0f
    var angularDrag = 0f
    /** World Y of the water's bottom here: rest surface minus `depth`, or the sea floor under the ocean. */
    var floorY = 0f
    /** The entity holding the [WaterComponent] or the [OceanComponent]. */
    var source: GameObject? = null
}

/** Depths below the surface (positive = under water) of a capsule's feet, centre and head, and its submerged fraction. */
class Submersion {
    var feetDepth = 0f
    var centerDepth = 0f
    var headDepth = 0f
    /** 0 dry .. 1 fully under, along the capsule's height. */
    var fraction = 0f
    var source: GameObject? = null
}

/**
 * Water lookups for physics, gameplay and audio (PHY-16, `docs/design/REN-29.md` §8.3–8.4):
 *
 * - bounded [WaterComponent] volumes ([Bounded]): the surface rectangle (position and yaw of the Transform) from
 *   `depth` below the rest surface up to the highest crest;
 * - the scene's [OceanComponent] ([Ocean], PHY-58, REN-29 task 20), through its shared [OceanRuntime]: sea wherever
 *   its mask floods (everywhere without a terrain), down to the sea floor, but not on land nor inside the rectangle
 *   of a bounded water with `cutsOcean` (§8.4), where that water alone counts.
 *
 * Heights use [WaterWaves] in world XZ with the same wind settings as the renderer, so what floats is what you see.
 * Bounded waters come first in [volumes] and win where they overlap the ocean.
 *
 * Call [refresh] once per fixed step, then query.
 */
class WaterQueries {
    /** One water as of the last [refresh]: a [Bounded] volume or the [Ocean]. */
    sealed class Volume(val source: GameObject) {
        abstract val waves: WaterWaves
        /** Flow in world XZ. */
        val flow = Vector3f()
        abstract val density: Float
        abstract val linearDrag: Float
        abstract val angularDrag: Float
        /** World Y of the highest crest. */
        abstract val topY: Float
        /** World Y of the lowest floor anywhere in this water (a cheap bound for culling). */
        abstract val bottomY: Float

        /** World Y of the floor under world ([x], [z]). */
        abstract fun floorAt(x: Float, z: Float): Float

        /**
         * True when world ([x], [z]) is on this water, grown by [margin] metres. The ocean's coast and cut-outs are not
         * grown: with a margin it answers true anywhere (callers use margins only to cull before exact tests).
         */
        abstract fun containsXZ(x: Float, z: Float, margin: Float = 0f): Boolean

        /** World Y of the moving surface at ([x], [z]) and time [t]. */
        abstract fun surfaceY(x: Float, z: Float, t: Float): Float
    }

    /** A bounded [WaterComponent] volume. */
    class Bounded internal constructor(source: GameObject, val water: WaterComponent) : Volume(source) {
        override val waves = WaterWaves()
        val center = Vector3f()
        var yaw = 0f
            internal set
        internal var cos = 1f
        internal var sin = 0f

        override val density: Float get() = water.density
        override val linearDrag: Float get() = water.linearDrag
        override val angularDrag: Float get() = water.angularDrag
        val restY: Float get() = center.y
        val floorY: Float get() = center.y - water.depth
        override val topY: Float get() = center.y + waves.totalAmplitude
        override val bottomY: Float get() = floorY

        override fun floorAt(x: Float, z: Float): Float = floorY

        override fun containsXZ(x: Float, z: Float, margin: Float): Boolean {
            val dx = x - center.x
            val dz = z - center.z
            // Into the water's frame: inverse yaw
            val lx = dx * cos - dz * sin
            val lz = dx * sin + dz * cos
            return abs(lx) <= water.sizeX / 2f + margin && abs(lz) <= water.sizeZ / 2f + margin
        }

        override fun surfaceY(x: Float, z: Float, t: Float): Float = center.y + waves.heightAt(x, z, t)
    }

    /** The scene's [OceanComponent], read through its [OceanRuntime] (waves and sea mask shared with the renderer). */
    class Ocean internal constructor(source: GameObject, val ocean: OceanComponent) : Volume(source) {
        internal val cuts = ArrayList<Bounded>()
        private val runtime: OceanRuntime get() = ocean.runtime

        override val waves: WaterWaves get() = runtime.waves
        override val density: Float get() = ocean.density
        override val linearDrag: Float get() = ocean.linearDrag
        override val angularDrag: Float get() = ocean.angularDrag
        val seaLevel: Float get() = runtime.seaLevel
        override val topY: Float get() = runtime.seaLevel + runtime.waves.totalAmplitude
        override val bottomY: Float get() = runtime.seaLevel - OPEN_SEA_DEPTH

        /** Sea level minus the mask's depth; [OPEN_SEA_DEPTH] below it off the mask or without one. */
        override fun floorAt(x: Float, z: Float): Float {
            val depth = runtime.mask?.depthAt(x, z) ?: Float.POSITIVE_INFINITY
            return runtime.seaLevel - depth.coerceAtMost(OPEN_SEA_DEPTH)
        }

        override fun containsXZ(x: Float, z: Float, margin: Float): Boolean {
            if (margin > 0f) return true
            if (runtime.mask?.isSea(x, z) == false) return false
            return cuts.none { it.containsXZ(x, z) }
        }

        /** NaN on land (where [containsXZ] is false). */
        override fun surfaceY(x: Float, z: Float, t: Float): Float = runtime.surfaceY(x, z, t)
    }

    private val cache = IdentityHashMap<WaterComponent, Bounded>()
    private var oceanVolume: Ocean? = null
    private val list = ArrayList<Volume>()

    /** Volumes found by the last [refresh]: bounded waters in scene order, then the ocean. */
    val volumes: List<Volume> get() = list

    /** The ocean found by the last [refresh], or null. */
    val ocean: Ocean? get() = oceanVolume

    /**
     * Rebuilds the volumes from the enabled [waters] (entities with a [WaterComponent] and a [Transform]) and, when
     * [scene] has an enabled [OceanComponent], the ocean: its [OceanRuntime] is refreshed against the terrain its
     * shore follows ([OceanRuntime.findTerrain], as the renderer does), and with [awaitMask] this waits for a mask
     * being built (a dedicated server's or a fresh Play's first step, so nothing floats on land meanwhile).
     */
    fun refresh(waters: Iterable<GameObject>, environment: EnvironmentComponent?, scene: GameObject? = null, awaitMask: Boolean = false) {
        list.clear()
        val seen = java.util.Collections.newSetFromMap(IdentityHashMap<WaterComponent, Boolean>())
        for (go in waters) {
            val water = go.getComponent<WaterComponent>()?.takeIf { it.enabled } ?: continue
            val transform = go.getComponent<Transform>()?.takeIf { it.enabled } ?: continue
            val volume = cache.getOrPut(water) { Bounded(go, water) }
            seen += water
            volume.waves.configure(water.waves, water.windDrivenWaves, environment?.windSpeed ?: 0f, environment?.windDirection ?: 0f)
            val m = transform.worldMatrix
            volume.center.set(m.m30(), m.m31(), m.m32())
            // Same frame as the renderer (WaterRenderer.modelMatrix): translation plus yaw only
            volume.yaw = atan2(m.m20(), m.m22())
            volume.cos = cos(volume.yaw)
            volume.sin = sin(volume.yaw)
            val fx = water.flowVelocity.x
            val fz = water.flowVelocity.y
            volume.flow.set(fx * volume.cos + fz * volume.sin, 0f, -fx * volume.sin + fz * volume.cos)
            list += volume
        }
        cache.keys.retainAll(seen)
        refreshOcean(scene, environment, awaitMask)
    }

    private fun refreshOcean(scene: GameObject?, environment: EnvironmentComponent?, awaitMask: Boolean) {
        val component = scene?.let(OceanRuntime::find)
        val go = component?.gameObject
        if (component == null || go == null) { oceanVolume = null; return }
        val volume = oceanVolume?.takeIf { it.ocean === component } ?: Ocean(go, component).also { oceanVolume = it }
        component.runtime.refresh(component, OceanRuntime.findTerrain(scene), environment)
        if (awaitMask) component.runtime.awaitMask()
        volume.flow.set(component.current.x, 0f, component.current.y)
        volume.cuts.clear()
        for (v in list) if (v is Bounded && v.water.cutsOcean) volume.cuts += v
        list += volume
    }

    /** The first volume over world ([x], [z]) whose vertical range (floor to highest crest) holds [y], or null. */
    fun volumeAt(x: Float, y: Float, z: Float, margin: Float = 0f): Volume? =
        list.firstOrNull { it.containsXZ(x, z) && y <= it.topY + margin && y >= it.floorAt(x, z) - margin }

    /** Fills [out] for the water over world ([x], [z]) at time [t]; false when there is none. */
    fun sample(x: Float, z: Float, t: Float, out: WaterSample): Boolean {
        val volume = list.firstOrNull { it.containsXZ(x, z) } ?: return false
        out.surfaceY = volume.surfaceY(x, z, t)
        volume.waves.normalAt(x, z, t, out.normal)
        out.flow.set(volume.flow)
        out.density = volume.density
        out.linearDrag = volume.linearDrag
        out.angularDrag = volume.angularDrag
        out.floorY = volume.floorAt(x, z)
        out.source = volume.source
        return true
    }

    /**
     * Depths of an upright capsule centred at [center] ([radius], cylinder [height] between the caps, as
     * `ColliderShape.Capsule` on axis Y) in the water at time [t]; false when no water is under it.
     */
    fun submersion(center: Vector3f, radius: Float, height: Float, t: Float, out: Submersion): Boolean {
        val volume = list.firstOrNull { it.containsXZ(center.x, center.z) } ?: return false
        val surface = volume.surfaceY(center.x, center.z, t)
        val half = height / 2f + radius
        out.feetDepth = surface - (center.y - half)
        out.centerDepth = surface - center.y
        out.headDepth = surface - (center.y + half)
        out.fraction = if (half <= 0f) (if (out.centerDepth >= 0f) 1f else 0f) else (out.feetDepth / (2f * half)).coerceIn(0f, 1f)
        out.source = volume.source
        return true
    }

    companion object {
        /** Depth of the open sea (off the mask, or an ocean without a terrain), in metres. */
        const val OPEN_SEA_DEPTH = 10_000f
    }
}
