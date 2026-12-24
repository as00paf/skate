package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.ecs.components.TransmissionMode
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** A loop recorded (or drawn) at a steady [rpm]; it plays at `engine rpm / rpm` of its speed. */
data class EngineLoop(val clip: String, val rpm: Float)

/** Placeholders from `tools/scripts/vehicle_engine_sounds.py`, which fixes the rpm of each loop. */
object VehicleEngineSounds {
    val LOAD_LOW = EngineLoop("engine:Sounds/Vehicles/engine_load_low.wav", 1500f)
    val LOAD_HIGH = EngineLoop("engine:Sounds/Vehicles/engine_load_high.wav", 4500f)
    val COAST = EngineLoop("engine:Sounds/Vehicles/engine_coast.wav", 1800f)
    val LIMITER = EngineLoop("engine:Sounds/Vehicles/engine_limiter.wav", 6000f)
    const val SHIFT = "engine:Sounds/Vehicles/engine_shift.wav"

    /** Every bundled engine clip, for packing exports. */
    val ALL: List<String> = listOf(LOAD_LOW.clip, LOAD_HIGH.clip, COAST.clip, LIMITER.clip, SHIFT)
}

/**
 * The engine sound of every enabled `VehicleComponent` with a driven wheel, on the SFX bus, in 3D. A parked car idles;
 * disable its component to stop the engine.
 */
data class VehicleEngineAudioConfig(
    val enabled: Boolean = true,
    val volume: Float = 0.6f,
    val minDistance: Float = 6f,
    /** Further than this from the listener an engine holds no voice. */
    val maxDistance: Float = 80f,
    val loopPriority: Int = 92,
    val cuePriority: Int = 88,
    /** Throttle open, at low and high rpm: cross-faded between [crossfadeFromRpm] and [crossfadeToRpm]. */
    val loadLow: EngineLoop = VehicleEngineSounds.LOAD_LOW,
    val loadHigh: EngineLoop = VehicleEngineSounds.LOAD_HIGH,
    val crossfadeFromRpm: Float = 2200f,
    val crossfadeToRpm: Float = 3600f,
    /** Throttle closed, at any rpm; also the idle. */
    val coast: EngineLoop = VehicleEngineSounds.COAST,
    val coastVolume: Float = 0.6f,
    /** Loudness at idle speed; 1 at the red line. */
    val idleGain: Float = 0.4f,
    /** Played once per gear change; blank turns it off. */
    val shiftClip: String = VehicleEngineSounds.SHIFT,
    val shiftVolume: Float = 0.6f,
    /** Heard with the throttle open at the red line; a blank clip turns it off. */
    val limiter: EngineLoop = VehicleEngineSounds.LIMITER,
    val limiterVolume: Float = 0.7f,
    /** Seconds the heard rpm takes to close most of the gap to the engine's. */
    val rpmSmoothing: Float = 0.04f,
    /** How fast a loop's gain moves towards its target, in gain per second. */
    val fadePerSecond: Float = 8f,
)

/**
 * One vehicle's engine as heard: the gains and pitches of its three loops and one cue (gear change or limiter), at most
 * [MAX_VOICES] of them audible at once. Pure: `AudioSystem` calls [update] every frame and plays [voices].
 */
class VehicleEngineAudio {
    class Voice internal constructor(val looping: Boolean) {
        var clip = ""
            internal set
        var gain = 0f
            internal set
        var pitch = 1f
            internal set
        internal var target = 0f

        /** Voice key of the playing sound; 0 when it has none. */
        internal var key = 0
    }

    private val loadLow = Voice(looping = true)
    private val loadHigh = Voice(looping = true)
    private val coast = Voice(looping = true)
    private val limiter = Voice(looping = true)
    private val shift = Voice(looping = false)
    private val loops = listOf(loadLow, loadHigh, coast)

    val voices: List<Voice> = loops + limiter + shift

    /** The rpm heard: the engine's, smoothed; 0 while the engine is off. */
    var rpm = 0f
        private set

    val isSilent: Boolean get() = voices.all { it.gain <= 0f }

    internal val position = Vector3f()
    internal var seen = false
    private var gear = 0
    private var throttleCut = 0f
    private var limiting = false

    fun update(vehicle: VehicleComponent, config: VehicleEngineAudioConfig, dt: Float) {
        if (!hasRunningEngine(vehicle)) {
            fadeOut(config, dt)
            return
        }
        val engine = vehicle.engine
        val follow = if (rpm <= 0f || config.rpmSmoothing <= 0f) 1f else 1f - exp(-dt / config.rpmSmoothing)
        rpm += (vehicle.engineRpm - rpm) * follow
        trackGear(vehicle, config, dt)

        val load = if (throttleCut > 0f) 0f else abs(vehicle.throttle).coerceIn(0f, 1f)
        limiting = isLimiting(engine, load)
        val level = config.volume * loudness(rpm, engine, config.idleGain)
        val high = crossfade(rpm, config)
        val limited = if (limiting) LIMITED_LOAD else 1f
        play(loadLow, config.loadLow, level * limited * sqrt(load * (1f - high)))
        play(loadHigh, config.loadHigh, level * limited * sqrt(load * high))
        play(coast, config.coast, level * config.coastVolume * sqrt(1f - load))
        val limiterHeard = limiting && shift.gain <= 0f && config.limiter.clip.isNotBlank()
        play(limiter, config.limiter, if (limiterHeard) config.volume * config.limiterVolume else 0f)
        step(config, dt)
    }

    /** The engine is off, out of reach or gone: its loops fade away. */
    fun fadeOut(config: VehicleEngineAudioConfig, dt: Float) {
        rpm = 0f
        gear = 0
        throttleCut = 0f
        limiting = false
        for (v in voices) v.target = 0f
        step(config, dt)
    }

    /** The gear change was heard to its end, or could not play. */
    fun endShift() {
        shift.gain = 0f
    }

    private fun trackGear(vehicle: VehicleComponent, config: VehicleEngineAudioConfig, dt: Float) {
        throttleCut -= dt
        val previous = gear
        gear = vehicle.currentGear
        if (gear * previous <= 0 || gear == previous) return
        if (vehicle.transmission.mode == TransmissionMode.AUTO) throttleCut = vehicle.transmission.switchTime
        if (config.shiftClip.isBlank()) return
        shift.clip = config.shiftClip
        shift.gain = config.volume * config.shiftVolume
        limiter.gain = 0f
    }

    private fun isLimiting(engine: VehicleEngine, load: Float): Boolean {
        val from = if (limiting) LIMITER_OFF else LIMITER_ON
        return load >= LIMITER_THROTTLE && rpm >= engine.maxRpm * from
    }

    private fun play(voice: Voice, loop: EngineLoop, target: Float) {
        voice.clip = loop.clip
        voice.pitch = rpm / loop.rpm
        voice.target = target
    }

    private fun step(config: VehicleEngineAudioConfig, dt: Float) {
        val most = config.fadePerSecond * dt
        for (v in voices) if (v.looping) v.gain += (v.target - v.gain).coerceIn(-most, most)
        while (voices.count { it.gain > 0f } > MAX_VOICES) {
            loops.filter { it.gain > 0f }.minByOrNull { it.gain }?.gain = 0f
        }
    }

    companion object {
        const val MAX_VOICES = 3

        /** Fractions of the red line at which the limiter starts and stops cutting. */
        private const val LIMITER_ON = 0.985f
        private const val LIMITER_OFF = 0.965f
        private const val LIMITER_THROTTLE = 0.5f

        /** Gain of the throttle-open loops while the limiter cuts. */
        private const val LIMITED_LOAD = 0.5f

        /** Runners, engines with no torque and vehicles physics has not stepped yet make no engine sound. */
        fun hasRunningEngine(vehicle: VehicleComponent): Boolean =
            vehicle.engineRpm > 0f && vehicle.engine.maxTorque > 0f && vehicle.effectiveDifferentials().any { d ->
                listOf(d.leftWheel, d.rightWheel).any { vehicle.wheels.getOrNull(it)?.runner == false }
            }

        /** [idle] at the engine's idle speed, 1 at its red line. */
        fun loudness(rpm: Float, engine: VehicleEngine, idle: Float): Float {
            val span = engine.maxRpm - engine.minRpm
            val t = if (span <= 0f) 1f else ((rpm - engine.minRpm) / span).coerceIn(0f, 1f)
            return idle + (1f - idle) * t
        }

        /** Share of the high loop: 0 up to `crossfadeFromRpm`, 1 from `crossfadeToRpm`. */
        fun crossfade(rpm: Float, config: VehicleEngineAudioConfig): Float {
            val span = config.crossfadeToRpm - config.crossfadeFromRpm
            if (span <= 0f) return if (rpm >= config.crossfadeToRpm) 1f else 0f
            return ((rpm - config.crossfadeFromRpm) / span).coerceIn(0f, 1f)
        }
    }
}
