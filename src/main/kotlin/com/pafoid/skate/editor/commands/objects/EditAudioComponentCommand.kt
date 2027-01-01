package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.audio.AttenuationModel
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.PausePlayback
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.ecs.components.AudioComponent

data class AudioComponentSettings(
    val soundFilePath: String,
    val clips: List<String>,
    val bus: BusId,
    val volume: Float,
    val loops: Boolean,
    val playOnAwake: Boolean,
    val streamMode: StreamMode,
    val priority: Int,
    val is3D: Boolean,
    val attenuationModel: AttenuationModel,
    val minDistance: Float,
    val maxDistance: Float,
    val rolloff: Float,
    val dopplerFactor: Float,
    val whenPaused: PausePlayback,
    val pausedVolume: Float,
    val keepAcrossScenes: Boolean,
    val pitch: Float,
) {
    fun validated(): AudioComponentSettings {
        val min = finite(minDistance, 1f).coerceAtLeast(0f)
        return copy(
            clips = clips.filter { it.isNotBlank() },
            volume = finite(volume, 1f).coerceIn(0f, 1f),
            priority = priority.coerceIn(0, MAX_PRIORITY),
            minDistance = min,
            maxDistance = finite(maxDistance, 50f).coerceAtLeast(min),
            rolloff = finite(rolloff, 1f).coerceAtLeast(0f),
            dopplerFactor = finite(dopplerFactor, 1f).coerceAtLeast(0f),
            pausedVolume = finite(pausedVolume, 0.5f).coerceIn(0f, 1f),
            pitch = finite(pitch, 1f).coerceIn(AudioComponent.MIN_PITCH, AudioComponent.MAX_PITCH),
        )
    }

    fun applyTo(c: AudioComponent) {
        c.soundFilePath = soundFilePath; c.clips = clips; c.bus = bus; c.volume = volume; c.loops = loops
        c.playOnAwake = playOnAwake; c.streamMode = streamMode; c.priority = priority; c.is3D = is3D
        c.attenuationModel = attenuationModel; c.minDistance = minDistance; c.maxDistance = maxDistance
        c.rolloff = rolloff; c.dopplerFactor = dopplerFactor
        c.whenPaused = whenPaused; c.pausedVolume = pausedVolume; c.keepAcrossScenes = keepAcrossScenes
        c.pitch = pitch
    }

    companion object {
        const val MAX_PRIORITY = 255

        fun of(c: AudioComponent) = AudioComponentSettings(
            c.soundFilePath, c.clips.toList(), c.bus, c.volume, c.loops, c.playOnAwake, c.streamMode, c.priority,
            c.is3D, c.attenuationModel, c.minDistance, c.maxDistance, c.rolloff, c.dopplerFactor,
            c.whenPaused, c.pausedVolume, c.keepAcrossScenes, c.pitch,
        )

        private fun finite(v: Float, fallback: Float) = if (v.isFinite()) v else fallback
    }
}

class EditAudioComponentCommand(component: AudioComponent, settings: AudioComponentSettings) : SetValueCommand<AudioComponentSettings>(
    AudioComponentSettings.of(component), settings.validated(), { component.gameObject?.name }, { it.applyTo(component) },
)
