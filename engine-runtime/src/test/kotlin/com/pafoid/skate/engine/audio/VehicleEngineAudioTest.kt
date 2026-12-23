package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.physics3d.VehiclePreset
import com.pafoid.skate.engine.physics3d.VehiclePresets
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class VehicleEngineAudioTest {

    private val config = VehicleEngineAudioConfig()
    private val vehicle = VehicleComponent()
    private val engine = VehicleEngineAudio()

    private fun drive(rpm: Float, throttle: Float, gear: Int = 1, frames: Int = 60) {
        vehicle.engineRpm = rpm
        vehicle.throttle = throttle
        vehicle.currentGear = gear
        repeat(frames) { engine.update(vehicle, config, DT) }
    }

    private fun voice(clip: String) = engine.voices.first { it.clip == clip }
    private fun gain(loop: EngineLoop) = voice(loop.clip).gain
    private fun audible() = engine.voices.filter { it.gain > 0f }.map { it.clip }.toSet()

    @Test
    fun EngineAudio_AParkedCarIdlesOnTheCoastLoop() {
        drive(rpm = 1000f, throttle = 0f, gear = 0)
        assertEquals(setOf(config.coast.clip), audible())
        assertEquals(1000f / 1800f, voice(config.coast.clip).pitch, 1e-3f)
    }

    @Test
    fun EngineAudio_EveryLoopPlaysAtTheEnginesRpm() {
        for (rpm in listOf(1000f, 2000f, 3000f, 4500f, 5800f)) {
            drive(rpm, throttle = 0.5f)
            for (loop in listOf(config.loadLow, config.loadHigh, config.coast)) {
                assertEquals(rpm, voice(loop.clip).pitch * loop.rpm, 5f, "${loop.clip} at $rpm")
            }
        }
    }

    @Test
    fun EngineAudio_CrossFadesFromTheLowToTheHighLoop_AndGetsLouder() {
        drive(1500f, throttle = 1f)
        assertEquals(setOf(config.loadLow.clip), audible())
        val low = gain(config.loadLow)
        drive(2900f, throttle = 1f)
        assertEquals(setOf(config.loadLow.clip, config.loadHigh.clip), audible())
        drive(5000f, throttle = 1f)
        assertEquals(setOf(config.loadHigh.clip), audible())
        assertTrue(gain(config.loadHigh) > low)
    }

    @Test
    fun EngineAudio_LiftingTheThrottleCrossFadesToTheCoastLoop() {
        drive(5000f, throttle = 1f)
        drive(5000f, throttle = 0f, frames = 1)
        assertEquals(setOf(config.loadHigh.clip, config.coast.clip), audible())
        drive(5000f, throttle = 0f)
        assertEquals(setOf(config.coast.clip), audible())
    }

    @Test
    fun EngineAudio_AGearChangePlaysTheShiftCueAndCutsTheThrottle() {
        drive(4000f, throttle = 1f, gear = 1)
        drive(4000f, throttle = 1f, gear = 2, frames = 20)
        assertTrue(voice(config.shiftClip).gain > 0f)
        assertEquals(0f, gain(config.loadHigh), "the automatic gearbox opens the clutch")
        engine.endShift()
        drive(3000f, throttle = 1f, gear = 2)
        assertEquals(setOf(config.loadLow.clip, config.loadHigh.clip), audible())
    }

    @Test
    fun EngineAudio_PullingAwayAndReversingAreNotGearChanges() {
        drive(1000f, throttle = 0f, gear = 0)
        drive(1200f, throttle = 1f, gear = 1)
        drive(1200f, throttle = -1f, gear = -1)
        assertTrue(config.shiftClip !in audible())
    }

    @Test
    fun EngineAudio_TheLimiterCutsInAtTheRedLine_WithTheThrottleOpen() {
        drive(5800f, throttle = 1f)
        assertTrue(config.limiter.clip !in audible())
        drive(6000f, throttle = 1f)
        assertTrue(config.limiter.clip in audible())
        drive(6000f, throttle = 0f)
        assertTrue(config.limiter.clip !in audible())
    }

    @Test
    fun EngineAudio_NeverMoreThanThreeVoices() {
        val random = Random(41)
        var most = 0
        repeat(4000) {
            val rpm = random.nextFloat() * 5000f + 1000f
            drive(rpm, random.nextFloat() * 2f - 1f, gear = random.nextInt(-1, 6), frames = random.nextInt(1, 6))
            if (random.nextInt(4) == 0) engine.endShift()
            most = maxOf(most, audible().size)
        }
        assertEquals(VehicleEngineAudio.MAX_VOICES, most)
    }

    @Test
    fun EngineAudio_ASledAndACarPhysicsHasNotSteppedAreSilent() {
        val sled = VehiclePresets.create(VehiclePreset.SLED).also { it.engineRpm = 1000f }
        repeat(30) { engine.update(sled, config, DT) }
        assertTrue(engine.isSilent)
        drive(rpm = 0f, throttle = 1f)
        assertTrue(engine.isSilent)
    }

    private companion object {
        const val DT = 1f / 60f
    }
}
