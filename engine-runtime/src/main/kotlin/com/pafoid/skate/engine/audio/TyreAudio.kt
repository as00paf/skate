package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max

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
 * wheel speed and the largest slips.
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

    /** The vehicle's speed over the ground, in m/s. */
    var groundSpeed = 0f

    /** Largest slip angle of a grounded wheel, in degrees. */
    var slipAngle = 0f

    /** Largest share of its rolling speed a grounded wheel lacks under braking: 0 rolling, 1 locked. */
    var lockSlip = 0f

    /** Largest surplus of a grounded wheel's surface speed over the ground (wheelspin), in m/s. */
    var spinSlip = 0f

    /** Scratch: surfaces heard this frame and the load on each. */
    internal val surfaces = ArrayList<SurfaceType>(4)
    internal val loads = ArrayList<Float>(4)
}

/** Pure: `AudioSystem` feeds it each vehicle's [WheelState]s every frame and plays the result. */
object TyreAudio {
    /** A grounded wheel carrying no load (resting, or a backend that reports none) still counts this much. */
    private const val MIN_LOAD = 1f

    private const val MIN_SKID_LEVEL = 0.2f

    /** Ground speeds (m/s) from which a slide is heard, and heard in full. */
    private const val SKID_FROM_SPEED = 1f
    private const val SKID_FULL_SPEED = 4f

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
        out.groundSpeed = chassisSpeed
        out.slipAngle = 0f
        out.lockSlip = 0f
        out.spinSlip = 0f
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
            val rolling = chassisSpeed * abs(cos(w.lateralSlip))
            out.slipAngle = max(out.slipAngle, Math.toDegrees(w.lateralSlip.toDouble()).toFloat())
            out.spinSlip = max(out.spinSlip, wheelSpeed - rolling)
            if (rolling > 0f) out.lockSlip = max(out.lockSlip, 1f - wheelSpeed / rolling)
        }
        out.grounded = count > 0
        if (count == 0) {
            out.first = SurfaceTypes.DEFAULT; out.firstWeight = 0f
            out.second = SurfaceTypes.DEFAULT; out.secondWeight = 0f
            out.speed = 0f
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
        return out
    }

    fun pitch(speed: Float, config: SurfaceAudioConfig): Float = config.minTyrePitch +
        (config.maxTyrePitch - config.minTyrePitch) * SurfaceSounds.speedLevel(speed, config.fullTyreSpeed)

    /**
     * Skid loudness (0..1): the loudest of a slide (slip angle), a locked wheel and wheelspin. Each is silent up to its
     * threshold in [config], so grip in a turn and the mild wheelspin of a launch stay silent. Slides and locked
     * wheels fade away as the vehicle comes to rest, where slip angles mean nothing.
     */
    fun skidLevel(contact: TyreContact, config: SurfaceAudioConfig): Float {
        val moving = ((contact.groundSpeed - SKID_FROM_SPEED) / (SKID_FULL_SPEED - SKID_FROM_SPEED)).coerceIn(0f, 1f)
        val slide = slipLevel(contact.slipAngle, config.minSkidAngle, config.fullSkidAngle)
        val lock = slipLevel(contact.lockSlip, config.minLockSlip, config.fullLockSlip)
        val spin = slipLevel(contact.spinSlip, config.minSpinSlip, config.fullSpinSlip)
        return max(moving * max(slide, lock), spin)
    }

    /** 0 up to [from], then audible at once: [MIN_SKID_LEVEL] rising to 1 at [full]. */
    private fun slipLevel(slip: Float, from: Float, full: Float): Float = when {
        slip <= from -> 0f
        slip >= full -> 1f
        else -> MIN_SKID_LEVEL + (1f - MIN_SKID_LEVEL) * (slip - from) / (full - from)
    }

    private fun strongest(loads: List<Float>, skip: Int): Int {
        var best = -1
        for (i in loads.indices) if (i != skip && (best < 0 || loads[i] > loads[best])) best = i
        return best
    }
}
