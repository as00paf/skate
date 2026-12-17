package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.render.post.PostProcessConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PostProcessQualityPresetTest {

    @Test
    fun `apply only sets the shared quality tier and leaves the settings alone (REN-45)`() {
        val shared = PostProcessConfig.shared
        val before = shared.quality
        try {
            val settings = PostProcessSettings()
            PostProcessQualityPreset.apply(PostProcessQuality.LOW, settings)
            assertEquals(PostProcessQuality.LOW, shared.quality)
            assertTrue(settings.bloomEnabled, "authored values are never changed by the preset")
            assertEquals(0.05f, settings.bloomIntensity)
        } finally {
            shared.quality = before
        }
    }

    @Test
    fun `PostProcessQuality fromGraphicsQuality maps by name`() {
        assertEquals(PostProcessQuality.LOW, PostProcessQuality.fromGraphicsQuality("LOW"))
        assertEquals(PostProcessQuality.MEDIUM, PostProcessQuality.fromGraphicsQuality("MEDIUM"))
        assertEquals(PostProcessQuality.HIGH, PostProcessQuality.fromGraphicsQuality("HIGH"))
        assertEquals(PostProcessQuality.ULTRA, PostProcessQuality.fromGraphicsQuality("ULTRA"))
    }

    @Test
    fun `PostProcessQuality fromGraphicsQuality is case-insensitive`() {
        assertEquals(PostProcessQuality.HIGH, PostProcessQuality.fromGraphicsQuality("high"))
        assertEquals(PostProcessQuality.HIGH, PostProcessQuality.fromGraphicsQuality("High"))
    }

    @Test
    fun `PostProcessQuality fromGraphicsQuality returns DEFAULT for unknown names`() {
        assertEquals(PostProcessQuality.MEDIUM, PostProcessQuality.fromGraphicsQuality("UNKNOWN"))
        assertEquals(PostProcessQuality.MEDIUM, PostProcessQuality.fromGraphicsQuality(null ?: ""))
    }
}
