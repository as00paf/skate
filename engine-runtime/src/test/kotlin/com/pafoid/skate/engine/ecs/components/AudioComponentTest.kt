package com.pafoid.skate.engine.ecs.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class AudioComponentTest {

    private lateinit var audioComponent: AudioComponent

    @BeforeEach
    fun setUp() {
        audioComponent = AudioComponent()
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
}
