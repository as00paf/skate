package com.pafoid.skate.engine.render.texture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TextureQualityLevelTest {

    @Test
    fun `fromName maps by name`() {
        assertEquals(TextureQualityLevel.LOW, TextureQualityLevel.fromName("LOW"))
        assertEquals(TextureQualityLevel.MEDIUM, TextureQualityLevel.fromName("MEDIUM"))
        assertEquals(TextureQualityLevel.HIGH, TextureQualityLevel.fromName("HIGH"))
    }

    @Test
    fun `fromName is case-insensitive`() {
        assertEquals(TextureQualityLevel.HIGH, TextureQualityLevel.fromName("high"))
        assertEquals(TextureQualityLevel.HIGH, TextureQualityLevel.fromName("High"))
    }

    @Test
    fun `fromName returns DEFAULT for unknown names`() {
        assertEquals(TextureQualityLevel.MEDIUM, TextureQualityLevel.fromName("UNKNOWN"))
        assertEquals(TextureQualityLevel.MEDIUM, TextureQualityLevel.fromName(null ?: ""))
    }
}
