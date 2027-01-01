package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.audio.AttenuationModel
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.PausePlayback
import com.pafoid.skate.engine.audio.StreamMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.math.abs

@Serializable
data class AudioComponent(
    var soundFilePath: String = "",
    var is3D: Boolean = true,
    var loops: Boolean = false,
    var volume: Float = 1.0f,
    var bus: BusId = BusId.SFX,
    var attenuationModel: AttenuationModel = AttenuationModel.INVERSE_CLAMPED,
    var minDistance: Float = 1f,
    var maxDistance: Float = 50f,
    var rolloff: Float = 1f,
    /** 0 is off. Only physics bodies move sources and listeners for Doppler; the MUSIC bus is never shifted. */
    var dopplerFactor: Float = 1f,
    /** Higher wins when voices run out. */
    var priority: Int = 128,
    /** When not empty, a random clip (never the same twice in a row) is played instead of [soundFilePath]. */
    var clips: List<String> = emptyList(),
    var streamMode: StreamMode = StreamMode.AUTO,
    /**
     * Start playing when the scene starts running (Play), like Unity's AudioSource. On by default so an emitter or
     * ambience placed in the editor is heard in game; set it to false for sounds that a script triggers with [play].
     */
    var playOnAwake: Boolean = true,
    var whenPaused: PausePlayback = PausePlayback.AUTO,
    /** Share of its volume a sound that goes on keeps while the game is paused. The UI bus is never lowered. */
    var pausedVolume: Float = 0.5f,
    /**
     * When another scene loads (Restart too), the sound goes on, and a source of the new scene that also has this set
     * takes it over, where it is, when it plays the same clip. Nobody took it over: it fades out.
     */
    var keepAcrossScenes: Boolean = false,
    /** Speed and pitch, times the Doppler shift; see [applyPitch]. */
    var pitch: Float = 1f,
) : Component() {

    @Transient
    var isPlaying: Boolean = false
    
    @Transient
    var isPaused: Boolean = false

    @Transient
    var awoken: Boolean = false

    @Transient
    var playRequested: Boolean = false
    
    @Transient
    var stopRequested: Boolean = false
    
    @Transient
    var pauseRequested: Boolean = false

    /** Seconds into the clip last heard, written by the audio system. */
    @Transient
    internal var heardPosition: Float = 0f

    @Transient
    internal var seekRequested: Float? = null

    @Transient
    private var fadeTarget = 0f

    /** Volume per second; 0 when no fade runs. */
    @Transient
    private var fadeSpeed = 0f

    val playsWhilePaused: Boolean
        get() = when (whenPaused) {
            PausePlayback.PLAY -> true
            PausePlayback.HOLD -> false
            PausePlayback.AUTO -> bus == BusId.MUSIC || bus == BusId.UI
        }

    /**
     * Seconds into the clip. Set while the sound plays or is paused, it jumps there; set before [play], it starts
     * there.
     * Before [play], a source that would take over a sound kept from the last scene reads where that sound is.
     */
    var playbackPosition: Float
        get() = seekRequested ?: heardPosition
        set(value) {
            if (value.isFinite()) seekRequested = value.coerceAtLeast(0f)
        }

    /** Moves [volume] evenly to [target] in [seconds], also while the game is paused if the sound goes on then. */
    fun fadeTo(target: Float, seconds: Float) {
        if (!target.isFinite()) return
        fadeTarget = target.coerceIn(0f, 1f)
        if (seconds > 0f) fadeSpeed = abs(fadeTarget - volume) / seconds else applyVolume(fadeTarget)
    }

    /** Moves a running fade on by [dt] seconds; the audio system calls it once a frame. */
    fun stepFade(dt: Float) {
        if (fadeSpeed <= 0f) return
        val step = fadeSpeed * dt
        if (abs(fadeTarget - volume) <= step) {
            applyVolume(fadeTarget)
        } else {
            volume += if (fadeTarget > volume) step else -step
        }
    }

    fun play() {
        playRequested = true
        stopRequested = false
        pauseRequested = false
    }

    fun stopPlayback() {
        stopRequested = true
        seekRequested = null
        playRequested = false
        pauseRequested = false
    }

    fun pause() {
        pauseRequested = true
        playRequested = false
        stopRequested = false
    }

    /** Ends a running fade. */
    fun applyVolume(vol: Float) {
        fadeSpeed = 0f
        volume = vol.coerceIn(0f, 1f)
    }

    /** Clamps to [MIN_PITCH]..[MAX_PITCH] and ignores NaN and infinity. */
    fun applyPitch(value: Float) {
        if (value.isFinite()) pitch = value.coerceIn(MIN_PITCH, MAX_PITCH)
    }

    fun applyLooping(loop: Boolean) {
        this.loops = loop
    }

    override fun destroy() = Unit

    companion object {
        const val MIN_PITCH = 0.1f
        const val MAX_PITCH = 4f
    }
}
