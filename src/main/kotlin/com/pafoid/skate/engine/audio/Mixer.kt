package com.pafoid.skate.engine.audio

import kotlinx.serialization.Serializable

@Serializable
enum class BusId { MASTER, MUSIC, SFX, UI }

/** Engine-side audio settings, decoupled from the editor's `AudioSettings`. */
data class AudioConfig(
    val masterVolume: Float = 1.0f,
    val musicVolume: Float = 0.8f,
    val sfxVolume: Float = 1.0f,
    val uiVolume: Float = 1.0f,
    val masterMuted: Boolean = false,
    val musicMuted: Boolean = false,
    val sfxMuted: Boolean = false,
    val uiMuted: Boolean = false,
    val masterLowPass: Float = 1f,
    val musicLowPass: Float = 1f,
    val sfxLowPass: Float = 1f,
    val uiLowPass: Float = 1f,
    val musicReverbSend: Float = 0f,
    val sfxReverbSend: Float = 1f,
    val uiReverbSend: Float = 0f,
    /** Muffle every bus but UI while the listener is under water (AUD-22, GPL-29 §7.1). */
    val underwaterEnabled: Boolean = true,
    /** Low-pass every bus but UI reaches under water (1 = off, lower = duller). */
    val underwaterLowPass: Float = UnderwaterFilter.DEFAULT_LOW_PASS,
    /** Seconds to fade the filter in on diving and out on surfacing. */
    val underwaterFade: Float = UnderwaterFilter.DEFAULT_FADE,
    /** Extra reverb send of every bus but UI under water. */
    val underwaterReverbSend: Float = UnderwaterFilter.DEFAULT_REVERB_SEND,
)

/** The underwater listener filter's settings and the reverb it uses where no reverb zone is active. */
object UnderwaterFilter {
    const val DEFAULT_LOW_PASS = 0.12f
    const val DEFAULT_FADE = 0.2f
    const val DEFAULT_REVERB_SEND = 0.3f

    /** OpenAL's EFX underwater preset (`EFX_REVERB_PRESET_UNDERWATER`), within [ReverbParams]. */
    val REVERB = ReverbParams(
        density = 0.36f, diffusion = 1f, gain = 0.32f, gainHF = 0.01f, decayTime = 1.49f,
        reflectionsGain = 0.6f, lateReverbGain = 7.08f,
    )
}

class AudioBus(val id: BusId, val parent: AudioBus? = null) {
    var volume: Float = 1.0f
        set(value) {
            field = sanitize(value)
        }
    var muted: Boolean = false

    /** Low-pass strength for this bus (1 = off, lower = duller). Applies to this bus and its children. */
    var lowPassGainHF: Float = 1f
        set(value) {
            field = if (value.isNaN()) 1f else value.coerceIn(0f, 1f)
        }

    /** How much of this bus feeds the active reverb zone. */
    var reverbSend: Float = 0f
        set(value) {
            field = if (value.isNaN()) 0f else value.coerceIn(0f, 1f)
        }

    /** The underwater filter on this bus alone, set by the [Mixer]; not passed to children (UI stays clear). */
    var underwaterGainHF: Float = 1f
        internal set

    private val chainLowPassGainHF: Float
        get() = lowPassGainHF * (parent?.chainLowPassGainHF ?: 1f)

    /** This bus's and its parents' low-pass, and the underwater filter. */
    val effectiveLowPassGainHF: Float
        get() = chainLowPassGainHF * underwaterGainHF

    /** volume x mute, multiplied through the parent chain. */
    val effectiveGain: Float
        get() = (if (muted) 0f else volume) * (parent?.effectiveGain ?: 1f)

    private fun sanitize(value: Float) = if (value.isNaN()) 0f else value.coerceIn(0f, 1f)
}

class Mixer {
    private val master = AudioBus(BusId.MASTER)
    private val buses: Map<BusId, AudioBus> = mapOf(
        BusId.MASTER to master,
        BusId.MUSIC to AudioBus(BusId.MUSIC, master),
        BusId.SFX to AudioBus(BusId.SFX, master),
        BusId.UI to AudioBus(BusId.UI, master)
    )

    init {
        bus(BusId.SFX).reverbSend = 1f
    }

    fun bus(id: BusId): AudioBus = buses.getValue(id)

    var underwaterEnabled = true
    var underwaterLowPass = UnderwaterFilter.DEFAULT_LOW_PASS
        set(value) {
            field = if (value.isNaN()) 1f else value.coerceIn(0f, 1f)
        }
    var underwaterFade = UnderwaterFilter.DEFAULT_FADE
        set(value) {
            field = if (value.isNaN()) 0f else value.coerceAtLeast(0f)
        }
    var underwaterReverbSend = UnderwaterFilter.DEFAULT_REVERB_SEND
        set(value) {
            field = if (value.isNaN()) 0f else value.coerceIn(0f, 1f)
        }

    /** How far the underwater filter has faded in: 0 above water, 1 fully under. */
    var underwater = 0f
        private set

    /**
     * Fades the underwater filter towards [submerged] (the listener is under a water surface) by [dt] seconds: every bus
     * but UI goes linearly from its own low-pass to [underwaterLowPass] over [underwaterFade], and back on surfacing.
     */
    fun updateUnderwater(submerged: Boolean, dt: Float) {
        val target = if (submerged && underwaterEnabled) 1f else 0f
        val step = if (underwaterFade <= 0f) 1f else dt.coerceAtLeast(0f) / underwaterFade
        underwater = if (underwater < target) minOf(target, underwater + step) else maxOf(target, underwater - step)
        val gainHF = 1f + (underwaterLowPass - 1f) * underwater
        for ((id, bus) in buses) bus.underwaterGainHF = if (id == BusId.UI) 1f else gainHF
    }

    /** The reverb send of a source on [id] with the active zone's [zoneSend], plus the underwater send. */
    fun reverbSend(id: BusId, zoneSend: Float): Float {
        val extra = if (id == BusId.UI) 0f else underwater * underwaterReverbSend
        return (bus(id).reverbSend * zoneSend + extra).coerceIn(0f, 1f)
    }

    fun applyConfig(config: AudioConfig) {
        configure(BusId.MASTER, config.masterVolume, config.masterMuted)
        configure(BusId.MUSIC, config.musicVolume, config.musicMuted)
        configure(BusId.SFX, config.sfxVolume, config.sfxMuted)
        configure(BusId.UI, config.uiVolume, config.uiMuted)
        bus(BusId.MASTER).lowPassGainHF = config.masterLowPass
        bus(BusId.MUSIC).apply { lowPassGainHF = config.musicLowPass; reverbSend = config.musicReverbSend }
        bus(BusId.SFX).apply { lowPassGainHF = config.sfxLowPass; reverbSend = config.sfxReverbSend }
        bus(BusId.UI).apply { lowPassGainHF = config.uiLowPass; reverbSend = config.uiReverbSend }
        underwaterEnabled = config.underwaterEnabled
        underwaterLowPass = config.underwaterLowPass
        underwaterFade = config.underwaterFade
        underwaterReverbSend = config.underwaterReverbSend
    }

    /** Current bus state as a config, so editors can capture it for undo or persistence. */
    fun snapshot(): AudioConfig = AudioConfig(
        masterVolume = bus(BusId.MASTER).volume,
        musicVolume = bus(BusId.MUSIC).volume,
        sfxVolume = bus(BusId.SFX).volume,
        uiVolume = bus(BusId.UI).volume,
        masterMuted = bus(BusId.MASTER).muted,
        musicMuted = bus(BusId.MUSIC).muted,
        sfxMuted = bus(BusId.SFX).muted,
        uiMuted = bus(BusId.UI).muted,
        masterLowPass = bus(BusId.MASTER).lowPassGainHF,
        musicLowPass = bus(BusId.MUSIC).lowPassGainHF,
        sfxLowPass = bus(BusId.SFX).lowPassGainHF,
        uiLowPass = bus(BusId.UI).lowPassGainHF,
        musicReverbSend = bus(BusId.MUSIC).reverbSend,
        sfxReverbSend = bus(BusId.SFX).reverbSend,
        uiReverbSend = bus(BusId.UI).reverbSend,
        underwaterEnabled = underwaterEnabled,
        underwaterLowPass = underwaterLowPass,
        underwaterFade = underwaterFade,
        underwaterReverbSend = underwaterReverbSend,
    )

    private fun configure(id: BusId, volume: Float, muted: Boolean) {
        bus(id).apply {
            this.volume = volume
            this.muted = muted
        }
    }

    /** Final source gain for a sound with the given own volume played on [id]. */
    fun sourceGain(id: BusId, sourceVolume: Float): Float {
        val own = if (sourceVolume.isNaN()) 0f else sourceVolume.coerceIn(0f, 1f)
        return own * bus(id).effectiveGain
    }
}
