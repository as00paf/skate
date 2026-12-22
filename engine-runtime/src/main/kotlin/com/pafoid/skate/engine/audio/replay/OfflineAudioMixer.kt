package com.pafoid.skate.engine.audio.replay

import com.pafoid.skate.engine.audio.AudioDevice
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.core.LoggerService

/** [base] with its loopback device in place of the sound card: an [AudioEngine] on it mixes into memory. */
class LoopbackAudioDevice(private val base: AudioDevice, val sampleRate: Int) : AudioDevice by base {
    override fun openDevice(): Long = if (base.isLoopbackSupported()) base.openLoopbackDevice() else 0L

    override fun createContext(device: Long): Long = base.createLoopbackContext(device, sampleRate)
}

/**
 * An [AudioEngine] on a loopback device (`ALC_SOFT_loopback`): the game's mixer, spatialisation and EFX, rendered into
 * memory at [sampleRate] Hz stereo float instead of played. The replay export renders its audio with it, as fast as
 * the machine goes. Every call makes the loopback context current and puts back the one that was current before, so
 * the live engine (and anything loading sounds on it) never runs on the loopback context.
 */
class OfflineAudioMixer(
    base: AudioDevice,
    internal val logger: LoggerService,
    val sampleRate: Int = DEFAULT_SAMPLE_RATE,
) : AutoCloseable {
    private val device = LoopbackAudioDevice(base, sampleRate)
    private val alc: AudioDevice = base

    val engine = AudioEngine(logger, device)

    /** False when the device has no loopback ([init] failed); [render] then writes silence. */
    var isOpen = false
        private set

    fun init(): Boolean {
        if (isOpen) return true
        val previous = alc.currentContext()
        try {
            isOpen = engine.init()
            if (isOpen) engine.configureSpatial()
        } finally {
            restore(previous)
        }
        return isOpen
    }

    /** Runs [block] with the loopback context current. */
    fun <T> onContext(block: () -> T): T {
        val previous = alc.currentContext()
        try {
            if (isOpen) engine.ensureContextCurrent()
            return block()
        } finally {
            restore(previous)
        }
    }

    /** Mixes the next [frames] stereo frames into [out] (`2 * frames` interleaved floats); silence when not open. */
    fun render(out: FloatArray, frames: Int) {
        require(out.size >= frames * 2) { "out holds ${out.size / 2} frames, $frames asked" }
        if (!isOpen) {
            out.fill(0f, 0, frames * 2)
            return
        }
        onContext { alc.renderSamples(engine.getDevice(), out, frames) }
    }

    override fun close() {
        val previous = alc.currentContext()
        try {
            engine.close()
        } finally {
            isOpen = false
            restore(previous)
        }
    }

    private fun restore(previous: Long) {
        if (alc.currentContext() != previous) alc.makeCurrent(previous)
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE = 48_000
    }
}
