package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.data.SourceApi
import com.pafoid.skate.engine.terrain.surface.SurfaceType

// Test-only helpers: nothing in the engine or editor calls them, so they live with the tests.

/**
 * An [AudioDevice] put together from its parts, each [AudioDevices.default]'s unless given: pass fakes to run the real
 * engine and `AudioSystem` without an audio device, e.g. in scene play tests.
 */
class AudioBackend(
    val alc: AlcApi = AudioDevices.default,
    val listener: ListenerApi = AudioDevices.default,
    val sources: SourceApi = AudioDevices.default,
    val efx: EffectsApi = AudioDevices.default,
    val buffers: BufferApi = AudioDevices.default,
) : AudioDevice, AlcApi by alc, ListenerApi by listener, SourceApi by sources, EffectsApi by efx, BufferApi by buffers

/** The mixer's live bus settings as an [AudioConfig], to check what [Mixer.applyConfig] stored. */
fun Mixer.snapshot(): AudioConfig = AudioConfig(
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

fun SurfaceLoopMix.gainOf(surface: SurfaceType): Float = layers.firstOrNull { it.surface === surface }?.gain ?: 0f
