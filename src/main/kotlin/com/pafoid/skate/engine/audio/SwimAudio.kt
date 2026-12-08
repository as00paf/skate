package com.pafoid.skate.engine.audio

/**
 * Swim sounds (AUD-23, GPL-29 §6A, §7) played by `AudioSystem` in Play: a stroke splash at the swimmer on every
 * `swim_stroke` animation marker, an underwater ambience while the listener is under water (faded with the underwater
 * filter, AUD-22), a gasp when a swimmer surfaces after its breath warning, and a heartbeat on a swimmer while its
 * breath is below the warning. All on the SFX bus; the strokes, gasps and heartbeats in 3D at the swimmer.
 */
data class SwimAudioConfig(
    val enabled: Boolean = true,
    /** One is picked at random per stroke, never the same twice in a row. */
    val strokeClips: List<String> = SwimSounds.DEFAULT_STROKES,
    val strokeVolume: Float = 0.7f,
    val strokeMinDistance: Float = 2f,
    val strokeMaxDistance: Float = 30f,
    val strokePriority: Int = 85,
    /** Heard wherever the listener is under water; blank turns it off. */
    val underwaterAmbienceClip: String = SwimSounds.UNDERWATER_AMBIENCE,
    val underwaterAmbienceVolume: Float = 0.6f,
    val underwaterAmbiencePriority: Int = 70,
    val gaspClips: List<String> = SwimSounds.DEFAULT_GASPS,
    val gaspVolume: Float = 0.9f,
    val gaspPriority: Int = 95,
    /** Looped on a swimmer while its breath is below the warning; blank turns it off. */
    val heartbeatClip: String = SwimSounds.HEARTBEAT,
    val heartbeatVolume: Float = 0.7f,
    val heartbeatPriority: Int = 90,
    /** Gasps and heartbeats: full volume within this distance of the swimmer. */
    val breathMinDistance: Float = 2f,
    /** Gasps and heartbeats: silent beyond this distance. */
    val breathMaxDistance: Float = 20f,
)

object SwimSounds {
    /** The animation marker of a swim stroke (ANI-53's swim clips), any suffix. */
    const val STROKE_MARKER = "swim_stroke"

    val DEFAULT_STROKES = listOf(
        "engine:Sounds/Water/stroke_01.wav",
        "engine:Sounds/Water/stroke_02.wav",
        "engine:Sounds/Water/stroke_03.wav",
    )
    const val UNDERWATER_AMBIENCE = "engine:Sounds/Swim/underwater_ambience_loop.wav"
    val DEFAULT_GASPS = listOf("engine:Sounds/Swim/gasp_01.wav", "engine:Sounds/Swim/gasp_02.wav")
    const val HEARTBEAT = "engine:Sounds/Swim/heartbeat_loop.wav"

    /** Every bundled swim clip, for packing exports. */
    val ALL: List<String> = DEFAULT_STROKES + UNDERWATER_AMBIENCE + DEFAULT_GASPS + HEARTBEAT

    fun isStroke(marker: String): Boolean = marker.startsWith(STROKE_MARKER, ignoreCase = true)
}

/**
 * One swimmer's breath as the audio hears it, from `BreathChanged` and `SwimSurfaced` in the order they came:
 * [warned] once its breath crossed the warning (kept until it surfaces, so the refill's events of the same frame do
 * not lose the gasp), [heartbeat] while its breath is below the warning and not empty.
 */
class SwimBreath {
    var warned = false
        private set
    var heartbeat = false
        private set

    fun breathChanged(fraction: Float, warning: Boolean) {
        if (warning) warned = true
        if (fraction >= 1f) warned = false
        heartbeat = warning && fraction > 0f
    }

    /** True when this surfacing gasps (its breath had crossed the warning). */
    fun surfaced(): Boolean {
        val gasp = warned
        warned = false
        heartbeat = false
        return gasp
    }
}
