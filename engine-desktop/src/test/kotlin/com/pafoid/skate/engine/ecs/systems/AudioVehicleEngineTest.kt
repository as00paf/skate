package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.EngineLoop
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.VehicleEngineAudio
import com.pafoid.skate.engine.audio.VehicleEngineAudioConfig
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.openal.AL10.AL_STOPPED
import java.io.File
import kotlin.io.path.createTempDirectory

/** A car's engine loops and cues on a fake OpenAL device: rpm, gear and throttle are set by hand. */
class AudioVehicleEngineTest {

    private val dir = createTempDirectory("aud41").toFile()
    private val buffers = linkedMapOf<String, Int>()
    private fun clip(name: String): String {
        val path = File(dir, "$name.wav").apply { writeBytes(ByteArray(1)) }.path
        buffers[path] = 100 + buffers.size
        return path
    }

    private val al = FakeAudioBackend()
    private val logger = mockk<LoggerService>(relaxed = true)
    private val camera = Transform()
    private val cameraManager = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns camera
    }
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = buffers[firstArg()] ?: 1 } }
    }
    private val config = VehicleEngineAudioConfig(
        loadLow = EngineLoop(clip("low"), 1500f),
        loadHigh = EngineLoop(clip("high"), 4500f),
        coast = EngineLoop(clip("coast"), 1800f),
        limiter = EngineLoop(clip("limiter"), 6000f),
        shiftClip = clip("shift"),
    )
    private val transforms = TransformSystem()
    private val scene = Scene("engines").apply { isRunning = true }
    private val system = AudioSystem(
        AudioEngine(logger, al.backend), logger, assets, cameraManager, eventSystem = EventSystem(logger),
    ).also {
        it.waterAudio = WaterAudioConfig(enabled = false)
        it.vehicleEngineAudio = config
        it.init(scene)
    }
    private val vehicle = VehicleComponent()
    private val car = GameObject("Car").addComponent(Transform()).addComponent(vehicle).also { scene.addChild(it) }

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun drive(rpm: Float, throttle: Float, gear: Int = 1, frames: Int = 30) {
        vehicle.engineRpm = rpm
        vehicle.throttle = throttle
        vehicle.currentGear = gear
        repeat(frames) {
            car.getComponent<Transform>()?.let { transforms.updateTransform(it) }
            transforms.updateTransform(camera)
            system.update(1f / 60f)
            assertTrue(al.playing.size <= VehicleEngineAudio.MAX_VOICES, "${al.playing.size} engine voices")
        }
    }

    private fun playing(clip: String) = al.sources.values.filter { it.buffer == buffers.getValue(clip) && it.isPlaying }

    @Test
    fun ACarPullingAway_RaisesThePitchOfItsLoops() {
        drive(1000f, throttle = 0f, gear = 0)
        assertEquals(1000f / 1800f, playing(config.coast.clip).single().pitch, 0.01f)
        drive(2000f, throttle = 1f)
        val low = playing(config.loadLow.clip).single()
        assertTrue(low.looping)
        assertEquals(2000f / 1500f, low.pitch, 0.01f)
        assertTrue(playing(config.coast.clip).isEmpty(), "the throttle is open")
        drive(5000f, throttle = 1f)
        assertEquals(5000f / 4500f, playing(config.loadHigh.clip).single().pitch, 0.01f)
        assertTrue(playing(config.loadLow.clip).isEmpty())
    }

    @Test
    fun AnUpshift_PlaysTheCueOnce_WithinTheVoiceLimit() {
        drive(3000f, throttle = 0.5f)
        assertEquals(3, al.playing.size)
        drive(3000f, throttle = 0.5f, gear = 2, frames = 1)
        val cue = playing(config.shiftClip).single()
        assertFalse(cue.looping)
        cue.state = AL_STOPPED
        drive(2000f, throttle = 1f, gear = 2, frames = 60)
        assertTrue(playing(config.shiftClip).isEmpty(), "played once")
        assertEquals(1, playing(config.loadLow.clip).size)
    }

    @Test
    fun ACarFarAway_Disabled_OrRemoved_IsSilentAndHoldsNoVoice() {
        drive(3000f, throttle = 1f)
        camera.translation.set(0f, 0f, config.maxDistance + 10f)
        drive(3000f, throttle = 1f)
        assertTrue(al.playing.isEmpty(), "out of reach")
        camera.translation.set(0f, 0f, 0f)
        drive(3000f, throttle = 1f)
        assertFalse(al.playing.isEmpty(), "back in reach")
        vehicle.enabled = false
        drive(3000f, throttle = 1f)
        assertTrue(al.playing.isEmpty(), "engine off")
        vehicle.enabled = true
        drive(3000f, throttle = 1f)
        scene.removeChild(car)
        drive(3000f, throttle = 1f)
        assertTrue(al.playing.isEmpty(), "gone")
    }

    @Test
    fun Stop_ReleasesTheEngine() {
        drive(3000f, throttle = 1f)
        scene.isRunning = false
        drive(3000f, throttle = 1f, frames = 1)
        assertTrue(al.playing.isEmpty())
    }
}
