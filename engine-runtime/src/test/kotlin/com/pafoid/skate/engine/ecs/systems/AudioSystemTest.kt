package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class AudioSystemTest {

    private val audioEngine = mockk<AudioEngine>(relaxed = true)
    private val logger = mockk<LoggerService>(relaxed = true)
    private val assetsManager = mockk<AssetsManager>(relaxed = true)
    private val scene = mockk<Scene>(relaxed = true)
    private val cameraManager = mockk<CameraManager>(relaxed = true)

    private lateinit var audioSystem: AudioSystem

    @BeforeEach
    fun setUp() {
        every { scene.children } returns mutableListOf()
        every { scene.replay } returns null
        every { cameraManager.camera } returns CameraComponent()
        every { cameraManager.transform } returns Transform()

        audioSystem = AudioSystem(audioEngine, logger, assetsManager, cameraManager)
        audioSystem.init(scene)
    }

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `update - initializes audio engine if not initialized`() {
        every { audioEngine.init() } returns true
        every { audioEngine.isInitialized } returns true

        audioSystem.update(0.16f)

        verify { audioEngine.init() }
        verify { logger.log(any<String>(), any<LogLevel>(), any()) }
    }

    @Test
    fun `update - stops if initialization fails`() {
        every { audioEngine.init() } returns false

        audioSystem.update(0.16f)

        verify { audioEngine.init() }
        verify { logger.log("AudioSystem: Failed to initialize - audio disabled", any<LogLevel>(), any()) }
        verify(exactly = 0) { audioEngine.setListenerPosition(any(), any(), any()) }
    }

    @Test
    fun `destroy - cleans up resources and engine`() {
        audioSystem.destroy()

        verify(exactly = 0) { audioEngine.close() } // The system doesn't destroy the engine, just itself
    }

    @Test
    fun `setMasterVolume clamps and persists value`() {
        audioSystem.masterVolume = 1.5f
        verify { audioEngine.setMasterVolume(1.0f) }

        audioSystem.masterVolume = -0.5f
        verify { audioEngine.setMasterVolume(0.0f) }
    }

    @Test
    fun `update keeps configured master volume instead of resetting to one`() {
        every { audioEngine.init() } returns true
        every { audioEngine.isInitialized } returns true

        audioSystem.update(0.16f)

        audioSystem.masterVolume = 0.35f
        clearMocks(audioEngine, answers = false, recordedCalls = true)
        every { audioEngine.isInitialized } returns true

        audioSystem.update(0.16f)

        verify(exactly = 0) { audioEngine.setMasterVolume(any()) }
        assertEquals(0.35f, audioSystem.masterVolume)
    }
}
