package com.pafoid.skate.engine.ecs.components

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class AudioComponentTest {

    private lateinit var audioComponent: AudioComponent

    @BeforeEach
    fun setUp() {
        audioComponent = AudioComponent()
    }

    @Test
    fun `default values - empty path, 3D enabled, no loop, full volume`() {
        assertEquals("", audioComponent.soundFilePath)
        assertTrue(audioComponent.is3D)
        assertFalse(audioComponent.loops)
        assertEquals(1.0f, audioComponent.volume, 0.001f)
    }

    @Test
    fun `constructor - accepts custom values`() {
        audioComponent = AudioComponent(
            soundFilePath = "test.ogg",
            is3D = false,
            loops = true,
            volume = 0.5f
        )
        
        assertEquals("test.ogg", audioComponent.soundFilePath)
        assertFalse(audioComponent.is3D)
        assertTrue(audioComponent.loops)
        assertEquals(0.5f, audioComponent.volume, 0.001f)
    }

    @Test
    fun `applyVolume - clamps values above 1`() {
        audioComponent.applyVolume(1.5f)
        
        assertEquals(1.0f, audioComponent.volume, 0.001f)
    }

    @Test
    fun `applyVolume - clamps values below 0`() {
        audioComponent.applyVolume(-0.5f)
        
        assertEquals(0.0f, audioComponent.volume, 0.001f)
    }

    @Test
    fun `applyVolume - accepts valid range`() {
        audioComponent.applyVolume(0.75f)
        
        assertEquals(0.75f, audioComponent.volume, 0.001f)
    }

    @Test
    fun `apply3D - toggles 3D mode`() {
        assertTrue(audioComponent.is3D)
        
        audioComponent.apply3D(false)
        
        assertFalse(audioComponent.is3D)
    }

    @Test
    fun `applyLooping - toggles looping state`() {
        assertFalse(audioComponent.loops)
        
        audioComponent.applyLooping(true)
        
        assertTrue(audioComponent.loops)
    }

    @Test
    fun `isPlaying - returns false by default`() {
        assertFalse(audioComponent.isPlaying)
    }

    @Test
    fun `playback controls - set respective flags`() {
        audioComponent.play()
        assertTrue(audioComponent.playRequested)
        assertFalse(audioComponent.stopRequested)
        assertFalse(audioComponent.pauseRequested)

        audioComponent.pause()
        assertTrue(audioComponent.pauseRequested)
        assertFalse(audioComponent.playRequested)
        assertFalse(audioComponent.stopRequested)

        audioComponent.stopPlayback()
        assertTrue(audioComponent.stopRequested)
        assertFalse(audioComponent.playRequested)
        assertFalse(audioComponent.pauseRequested)
    }

    @Test
    fun `destroy - does nothing`() {
        assertDoesNotThrow {
            audioComponent.destroy()
        }
    }
}
