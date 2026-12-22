package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.data.SoundSource
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel

interface AlcApi {
    fun openDevice(): Long
    fun createContext(device: Long): Long
    fun makeCurrent(context: Long)
    fun currentContext(): Long
    fun createCapabilities(device: Long)
    fun destroyContext(context: Long)
    fun closeDevice(device: Long)
}

/**
 * Close it (or use `use {}`) to free the device and context. Tests pass a fake [audioDevice] (`FakeAudioBackend`) to
 * run the real engine and `AudioSystem`.
 */
class AudioEngine(
    private val logger: LoggerService,
    val audioDevice: AudioDevice = AudioDevices.default
) : AutoCloseable {

    private val api: AlcApi get() = audioDevice
    val effects: EffectsManager = EffectsManager(audioDevice)

    /** Every source this engine creates goes through it, so a replay can read what each voice was given. */
    val sources = SourceMirror(audioDevice)

    private var muteHolds = 0

    /** True while a [muteOutput] hold is open: the listener gain is 0, nothing this engine plays is heard. */
    val isOutputMuted: Boolean get() = muteHolds > 0

    private var device: Long = 0L
    private var context: Long = 0L
    var isInitialized = false
        private set

    val mixer = Mixer()
    val voices = VoiceManager<Int>()

    /** Applies volume/mute settings live; takes effect on the next AudioSystem update. */
    fun applyConfig(config: AudioConfig) = mixer.applyConfig(config)

    fun init(): Boolean {
        if (isInitialized) return true

        try {
            device = api.openDevice()
            if (device == 0L) {
                logger.log("AudioEngine: Failed to open OpenAL device", LogLevel.ERROR)
                return false
            }

            context = api.createContext(device)
            if (context == 0L) {
                logger.log("AudioEngine: Failed to create OpenAL context", LogLevel.ERROR)
                releaseHandles()
                return false
            }

            api.makeCurrent(context)
            api.createCapabilities(device)
            if (isOutputMuted) audioDevice.setGain(0f)

            isInitialized = true
            logger.log("AudioEngine: Initialized successfully")
            if (!effects.init()) logger.log("AudioEngine: EFX not supported, effects disabled", LogLevel.WARN)
            return true

        } catch (e: Exception) {
            logger.log("AudioEngine: Init failed - ${e.message}", LogLevel.ERROR)
            releaseHandles()
            return false
        }
    }

    /** Idempotent. Releases the context and device, including after a partially failed [init]. */
    override fun close() {
        if (!isInitialized && device == 0L && context == 0L) return
        voices.clear()
        runCatching { effects.close() }
        releaseHandles()
        logger.log("AudioEngine: Destroyed")
    }

    private fun releaseHandles() {
        try {
            if (context != 0L) {
                if (api.currentContext() == context) api.makeCurrent(0L)
                api.destroyContext(context)
            }
            if (device != 0L) api.closeDevice(device)
        } catch (e: Exception) {
            logger.log("AudioEngine: Cleanup failed - ${e.message}", LogLevel.ERROR)
        } finally {
            context = 0L
            device = 0L
            isInitialized = false
        }
    }

    fun getDevice(): Long = device

    /** Re-binds this engine's context if another one (or none) is current on this thread. */
    fun ensureContextCurrent() {
        if (context != 0L && api.currentContext() != context) api.makeCurrent(context)
    }

    fun createSource(looping: Boolean, relative: Boolean): SoundSource = SoundSource(looping, relative, sources)

    /**
     * Silences this engine's output (the listener gain) until the returned hold is closed, e.g. the live device while
     * a replay export renders. Holds nest; closing one twice does nothing.
     */
    fun muteOutput(): AutoCloseable {
        muteHolds++
        applyOutputGain()
        var open = true
        return AutoCloseable {
            if (!open) return@AutoCloseable
            open = false
            muteHolds--
            applyOutputGain()
        }
    }

    private fun applyOutputGain() {
        if (!isInitialized) return
        ensureContextCurrent()
        audioDevice.setGain(if (isOutputMuted) 0f else 1f)
    }

    fun setListenerPosition(x: Float, y: Float, z: Float) {
        if (!isInitialized) return
        audioDevice.setPosition(x, y, z)
    }

    fun setListenerOrientation(forward: FloatArray, up: FloatArray) {
        if (!isInitialized) return
        audioDevice.setOrientation(forward, up)
    }

    fun setListenerVelocity(x: Float, y: Float, z: Float) {
        if (!isInitialized) return
        audioDevice.setVelocity(x, y, z)
    }

    /**
     * Distance attenuation and Doppler are computed per source in [SpatialAudio] (gain and pitch), so OpenAL's own
     * distance model and Doppler are disabled; otherwise the velocities sent to OpenAL would shift the pitch twice.
     */
    fun configureSpatial(speedOfSound: Float = SpatialAudio.DEFAULT_SPEED_OF_SOUND) {
        if (!isInitialized) return
        audioDevice.disableDistanceModel()
        audioDevice.setDopplerFactor(0f)
        audioDevice.setSpeedOfSound(speedOfSound)
    }

    /** Master gain is applied per source through the mixer; the AL listener gain stays at 1. */
    fun setMasterVolume(gain: Float) {
        mixer.bus(BusId.MASTER).volume = gain
    }
}
