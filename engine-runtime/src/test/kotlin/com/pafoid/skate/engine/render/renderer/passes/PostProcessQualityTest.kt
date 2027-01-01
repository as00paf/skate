package com.pafoid.skate.engine.render.renderer.passes

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PostProcessQualityTest {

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
