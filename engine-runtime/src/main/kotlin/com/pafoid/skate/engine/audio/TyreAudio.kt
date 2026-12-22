package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** The surfaces with tyre and skid placeholder files; every other surface is silent for those kinds (a content gap). */
object TyreSounds {
    val PLACEHOLDERS: Set<String> = setOf(
        SurfaceTypes.ASPHALT.id, SurfaceTypes.CONCRETE.id, SurfaceTypes.DIRT.id, SurfaceTypes.GRAVEL.id,
        SurfaceTypes.GRASS.id, SurfaceTypes.SAND.id, SurfaceTypes.SNOW.id, SurfaceTypes.WATER.id,
    )

    fun isTyreKind(kind: SurfaceSoundKind): Boolean = kind == SurfaceSoundKind.TYRE || kind == SurfaceSoundKind.SKID
}

/**
 * One vehicle's tyres, summed for its two loops (one tyre loop and one skid loop per vehicle, not per wheel, to spare
 * the voice pool): the two surfaces carrying the most load of the grounded wheels with their share of it, the mean
 * wheel speed and the largest slip speed.
 */
class TyreContact {
    /** At least one wheel touches the ground. */
    var grounded = false

    /** Load-weighted centre of the grounded wheels' contact points. */
    val position = Vector3f()
    var first: SurfaceType = SurfaceTypes.DEFAULT
    var firstWeight = 0f
    var second: SurfaceType = SurfaceTypes.DEFAULT
    var secondWeight = 0f

    /** Mean surface speed of the grounded wheels (|spin| × radius), in m/s. */
    var speed = 0f

    /** Largest speed of a grounded tyre over the ground (spin, lock or sideways slide), in m/s. */
    var slip = 0f

    /** Scratch: surfaces heard this frame and the load on each. */
    internal val surfaces = ArrayList<SurfaceType>(4)
    internal val loads = ArrayList<Float>(4)
}

/** Pure: `AudioSystem` feeds it each vehicle's [WheelState]s every frame and plays the result. */
object TyreAudio {
    /** A grounded wheel carrying no load (resting, or a backend that reports none) still counts this much. */
    private const val MIN_LOAD = 1f

    /**
     * Sums [wheels] (radius of wheel `i` from [radius]) into [out]. [chassisSpeed] is the vehicle's speed in m/s;
     * [resolve] gives the surface of a wheel's [WheelState.contactSurface] at its contact point (null: the terrain
     * there).
     */
    fun aggregate(
        wheels: List<WheelState>,
        radius: (Int) -> Float,
        chassisSpeed: Float,
        resolve: (String?, Vector3fc) -> SurfaceType,
        out: TyreContact,
    ): TyreContact {
        out.position.zero()
        var count = 0
        var totalLoad = 0f
        var speedSum = 0f
        var slip = 0f
        val surfaces = out.surfaces.apply { clear() }
        val loads = out.loads.apply { clear() }
        for ((i, w) in wheels.withIndex()) {
            if (!w.grounded) continue
            val load = max(MIN_LOAD, w.load)
            count++
            totalLoad += load
            out.position.fma(load, w.contactPoint)
            val surface = resolve(w.contactSurface, w.contactPoint)
            val at = surfaces.indexOfFirst { it === surface }
            if (at < 0) {
                surfaces += surface
                loads += load
            } else {
                loads[at] += load
            }
            val wheelSpeed = abs(w.angularVelocity) * radius(i)
            speedSum += wheelSpeed
            slip = max(slip, slipSpeed(wheelSpeed, chassisSpeed, w.lateralSlip))
        }
        out.grounded = count > 0
        if (count == 0) {
            out.first = SurfaceTypes.DEFAULT; out.firstWeight = 0f
            out.second = SurfaceTypes.DEFAULT; out.secondWeight = 0f
            out.speed = 0f
            out.slip = 0f
            return out
        }
        out.position.div(totalLoad)
        val a = strongest(loads, -1)
        val b = strongest(loads, a)
        out.first = surfaces[a]
        out.firstWeight = loads[a] / totalLoad
        if (b < 0) {
            out.second = surfaces[a]; out.secondWeight = 0f
        } else {
            out.second = surfaces[b]; out.secondWeight = loads[b] / totalLoad
        }
        out.speed = speedSum / count
        out.slip = slip
        return out
    }

    /**
     * A tyre's speed over the ground: the sideways part of the ground speed ([lateralSlip] is the angle between the
     * wheel's heading and its ground velocity) and the difference between the tyre's surface speed and the forward
     * part (wheelspin, locked brakes). The slip values of `WheelState` alone blow up at a standstill; this does not.
     */
    fun slipSpeed(wheelSpeed: Float, groundSpeed: Float, lateralSlip: Float): Float {
        val sideways = groundSpeed * sin(lateralSlip)
        val along = wheelSpeed - groundSpeed * abs(cos(lateralSlip))
        return sqrt(sideways * sideways + along * along)
    }

    fun pitch(speed: Float, config: SurfaceAudioConfig): Float = config.minTyrePitch +
        (config.maxTyrePitch - config.minTyrePitch) * SurfaceSounds.speedLevel(speed, config.fullTyreSpeed)

    /** Skid loudness (0..1): 0 up to [SurfaceAudioConfig.minSkidSlip], 1 from [SurfaceAudioConfig.fullSkidSlip]. */
    fun skidLevel(slip: Float, config: SurfaceAudioConfig): Float {
        val span = config.fullSkidSlip - config.minSkidSlip
        if (span <= 0f) return if (slip >= config.fullSkidSlip) 1f else 0f
        return ((slip - config.minSkidSlip) / span).coerceIn(0f, 1f)
    }

    private fun strongest(loads: List<Float>, skip: Int): Int {
        var best = -1
        for (i in loads.indices) if (i != skip && (best < 0 || loads[i] > loads[best])) best = i
        return best
    }
}
