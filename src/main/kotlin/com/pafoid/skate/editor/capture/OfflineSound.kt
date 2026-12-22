package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.PlayWorld
import com.pafoid.skate.engine.audio.AudioDevice
import com.pafoid.skate.engine.audio.AudioDevices
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.replay.LoopbackAudioDevice
import com.pafoid.skate.engine.audio.replay.OfflineAudioMixer
import com.pafoid.skate.engine.core.Engine

internal class OfflineSound(private val audio: AudioEngine) {
    private val clock = SampleClock(OfflineAudioMixer.DEFAULT_SAMPLE_RATE)
    private var samples = FloatArray(0)

    fun advance(dt: Float) {
        val frames = clock.advance(dt)
        if (!audio.isInitialized || audio.audioDevice !is LoopbackAudioDevice) return
        if (samples.size < frames * 2) samples = FloatArray(frames * 2)
        audio.audioDevice.renderSamples(audio.getDevice(), samples, frames)
    }

    companion object {
        fun device(base: AudioDevice = AudioDevices.default): AudioDevice =
            if (base.isLoopbackSupported()) {
                LoopbackAudioDevice(base, OfflineAudioMixer.DEFAULT_SAMPLE_RATE)
            } else {
                base
            }
    }
}

internal class SampleClock(private val sampleRate: Int) {
    private var seconds = 0.0
    private var rendered = 0L

    fun advance(dt: Float): Int {
        seconds += dt.toDouble()
        val frames = (seconds * sampleRate).toLong() - rendered
        rendered += frames
        return frames.toInt()
    }
}

internal class SoundingWorld(private val world: PlayWorld, engine: Engine) : PlayWorld by world {
    private val sound = OfflineSound(engine.audioEngine)

    override fun step(dt: Float) {
        world.step(dt)
        sound.advance(dt)
    }
}
