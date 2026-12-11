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

/** All values in world space. */
class WaterSample {
    /** Of the moving surface. */
    var surfaceY = 0f
    val normal = Vector3f(WORLD_UP)
    /** m/s, y = 0. */
    val flow = Vector3f()
    var density = 1000f
    var linearDrag = 0f
    var angularDrag = 0f
    /** Rest surface minus `depth`, or the sea floor under the ocean. */
    var floorY = 0f
    var source: GameObject? = null
}

/** Depths are positive under water. */
class Submersion {
    var feetDepth = 0f
    var centerDepth = 0f
    var headDepth = 0f
    /** 0 dry .. 1 fully under. */
    var fraction = 0f
    var source: GameObject? = null
}

/**
 * For physics, gameplay and audio. Bounded [WaterComponent] volumes span `depth` below the rest surface up to the
 * highest crest. The scene's [OceanComponent] is sea wherever its mask floods, but not on land nor inside a bounded
 * water with `cutsOcean`, where that water alone counts.
 *
 * Heights use [WaterWaves] with the renderer's wind settings, so what floats is what you see. Bounded waters win where
 * they overlap the ocean. Call [refresh] once per fixed step, then query.
 */
class WaterQueries {
    sealed class Volume(val source: GameObject) {
        abstract val waves: WaterWaves
        val flow = Vector3f()
        abstract val density: Float
        abstract val linearDrag: Float
        abstract val angularDrag: Float
        /** Of the highest crest. */
        abstract val topY: Float
        /** A cheap bound for culling. */
        abstract val bottomY: Float

        abstract fun floorAt(x: Float, z: Float): Float

        /**
         * The ocean's coast and cut-outs are not grown by [margin]: with a margin it answers true anywhere (margins
         * only cull before exact tests).
         */
        abstract fun containsXZ(x: Float, z: Float, margin: Float = 0f): Boolean

        abstract fun surfaceY(x: Float, z: Float, t: Float): Float
    }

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
            // Inverse yaw
            val lx = dx * cos - dz * sin
            val lz = dx * sin + dz * cos
            return abs(lx) <= water.sizeX / 2f + margin && abs(lz) <= water.sizeZ / 2f + margin
        }

        override fun surfaceY(x: Float, z: Float, t: Float): Float = center.y + waves.heightAt(x, z, t)
    }

    /** Waves and sea mask shared with the renderer. */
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

        /** [OPEN_SEA_DEPTH] below sea level off the mask or without one. */
        override fun floorAt(x: Float, z: Float): Float {
            val depth = runtime.mask?.depthAt(x, z) ?: Float.POSITIVE_INFINITY
            return runtime.seaLevel - depth.coerceAtMost(OPEN_SEA_DEPTH)
        }

        override fun containsXZ(x: Float, z: Float, margin: Float): Boolean {
            if (margin > 0f) return true
            if (runtime.mask?.isSea(x, z) == false) return false
            return cuts.none { it.containsXZ(x, z) }
        }

        /** NaN on land. */
        override fun surfaceY(x: Float, z: Float, t: Float): Float = runtime.surfaceY(x, z, t)
    }

    private val cache = IdentityHashMap<WaterComponent, Bounded>()
    private var oceanVolume: Ocean? = null
    private val list = ArrayList<Volume>()

    /** Bounded waters in scene order, then the ocean. */
    val volumes: List<Volume> get() = list

    val ocean: Ocean? get() = oceanVolume

    /**
     * The ocean's runtime is refreshed against the terrain its shore follows, as the renderer does. [awaitMask] waits
     * for a mask being built (a server's or a fresh Play's first step), so nothing floats on land meanwhile.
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
            // Same frame as WaterRenderer.modelMatrix: translation plus yaw only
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

    /** Its vertical range (floor to highest crest) must hold [y]. */
    fun volumeAt(x: Float, y: Float, z: Float, margin: Float = 0f): Volume? =
        list.firstOrNull { it.containsXZ(x, z) && y <= it.topY + margin && y >= it.floorAt(x, z) - margin }

    /** False when there is no water. */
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

    /** [height] is the cylinder between the caps, as `ColliderShape.Capsule` on Y; false when no water is under it. */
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
        /** Off the mask, or an ocean without a terrain. */
        const val OPEN_SEA_DEPTH = 10_000f
    }
}
