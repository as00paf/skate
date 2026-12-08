package com.pafoid.skate.editor.settings

import com.pafoid.skate.engine.audio.AudioConfig
import com.pafoid.skate.engine.audio.UnderwaterFilter
import kotlinx.serialization.Serializable

@Serializable
data class AudioSettings(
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
    val outputDevice: String = "",
    /** Muffle every bus but UI while the listener is under water (EDT-164, AUD-22). */
    val underwaterEnabled: Boolean = true,
    /** Low-pass every bus but UI reaches under water: 1 = off, lower = duller. */
    val underwaterLowPass: Float = UnderwaterFilter.DEFAULT_LOW_PASS,
    /** Seconds the filter takes to fade in on diving and out on surfacing. */
    val underwaterFade: Float = UnderwaterFilter.DEFAULT_FADE,
    /** Extra reverb send of every bus but UI under water. */
    val underwaterReverbSend: Float = UnderwaterFilter.DEFAULT_REVERB_SEND,
) {
    fun validate(): AudioSettings {
        return copy(
            masterVolume = masterVolume.coerceIn(0f, 1f),
            musicVolume = musicVolume.coerceIn(0f, 1f),
            sfxVolume = sfxVolume.coerceIn(0f, 1f),
            uiVolume = uiVolume.coerceIn(0f, 1f),
            masterLowPass = masterLowPass.coerceIn(0f, 1f),
            musicLowPass = musicLowPass.coerceIn(0f, 1f),
            sfxLowPass = sfxLowPass.coerceIn(0f, 1f),
            uiLowPass = uiLowPass.coerceIn(0f, 1f),
            musicReverbSend = musicReverbSend.coerceIn(0f, 1f),
            sfxReverbSend = sfxReverbSend.coerceIn(0f, 1f),
            uiReverbSend = uiReverbSend.coerceIn(0f, 1f),
            underwaterLowPass = if (underwaterLowPass.isNaN()) 1f else underwaterLowPass.coerceIn(0f, 1f),
            underwaterFade = if (underwaterFade.isNaN()) 0f else underwaterFade.coerceIn(0f, MAX_UNDERWATER_FADE),
            underwaterReverbSend = if (underwaterReverbSend.isNaN()) 0f else underwaterReverbSend.coerceIn(0f, 1f),
        )
    }

    fun toConfig(): AudioConfig = validate().let {
        AudioConfig(
            masterVolume = it.masterVolume,
            musicVolume = it.musicVolume,
            sfxVolume = it.sfxVolume,
            uiVolume = it.uiVolume,
            masterMuted = it.masterMuted,
            musicMuted = it.musicMuted,
            sfxMuted = it.sfxMuted,
            uiMuted = it.uiMuted,
            masterLowPass = it.masterLowPass,
            musicLowPass = it.musicLowPass,
            sfxLowPass = it.sfxLowPass,
            uiLowPass = it.uiLowPass,
            musicReverbSend = it.musicReverbSend,
            sfxReverbSend = it.sfxReverbSend,
            uiReverbSend = it.uiReverbSend,
            underwaterEnabled = it.underwaterEnabled,
            underwaterLowPass = it.underwaterLowPass,
            underwaterFade = it.underwaterFade,
            underwaterReverbSend = it.underwaterReverbSend,
        )
    }

    companion object {
        /** Longest underwater fade the mixer panel offers, in seconds. */
        const val MAX_UNDERWATER_FADE = 5f
    }
}
