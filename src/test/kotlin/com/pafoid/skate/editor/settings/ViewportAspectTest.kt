package com.pafoid.skate.editor.settings

import com.pafoid.skate.engine.ui.UiInsets
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ViewportAspectTest {
    @Test
    fun Presets_AreTheDesignsList_ByIdIgnoresCase() {
        assertEquals(
            listOf("free", "16:9", "16:10", "21:9", "32:9", "4:3", "9:16", "9:19.5"),
            AspectPreset.entries.map { it.id },
        )
        assertEquals(AspectPreset.FREE, aspectPresetById(" FREE "))
        assertEquals(AspectPreset.PHONE_9_19_5, aspectPresetById("9:19.5"))
        assertNull(aspectPresetById("5:4"))
        val phones = AspectPreset.entries.filter { it.phone }
        assertEquals(listOf(AspectPreset.PORTRAIT_9_16, AspectPreset.PHONE_9_19_5), phones)
    }

    @Test
    fun PresetMatching_FindsTheRatio_OrNull() {
        assertEquals(AspectPreset.ULTRAWIDE_21_9, aspectPresetMatching(21f / 9f))
        assertNull(aspectPresetMatching(1.85f))
        assertNull(aspectPresetMatching(0f), "0 is adaptive, not Free")
    }

    @Test
    fun Aspect_FollowsTheProjectUntilAPresetIsChosen() {
        assertEquals(0f, ViewportAspect().aspect(0f), "adaptive project: the panel's own ratio")
        assertEquals(16f / 9f, ViewportAspect().aspect(16f / 9f), "FIXED project: its ratio is the default")
        assertEquals(0f, ViewportAspect(AspectPreset.FREE).aspect(16f / 9f), "Free overrides the project")
        assertEquals(32f / 9f, ViewportAspect(AspectPreset.SUPERWIDE_32_9).aspect(4f / 3f))
    }

    @Test
    fun Fit_IsTheLargestCentredRectOfTheRatio() {
        assertEquals(332 to 720, fitAspect(1280, 720, AspectPreset.PHONE_9_19_5.ratio))
        assertEquals(1280 to 360, fitAspect(1280, 720, AspectPreset.SUPERWIDE_32_9.ratio))
        assertEquals(1280 to 720, fitAspect(1280, 720, 0f), "free keeps the whole area")
        assertEquals(405 to 720, fitAspect(1280, 720, AspectPreset.PORTRAIT_9_16.ratio))
    }

    @Test
    fun SafeArea_OnlyWhenSimulated_OnTheLongEdgeOfPhoneRatios() {
        val phone = ViewportAspect(AspectPreset.PHONE_9_19_5, simulateSafeArea = true)
        assertEquals(UiInsets(top = SIMULATED_NOTCH_PIXELS), phone.safeArea(332, 720))
        assertEquals(UiInsets(top = 88), phone.safeArea(664, 1440, notchPixels = 88), "HiDPI passes a scaled notch")
        assertEquals(UiInsets.NONE, phone.copy(simulateSafeArea = false).safeArea(332, 720))
        val wide = ViewportAspect(AspectPreset.WIDE_16_9, simulateSafeArea = true)
        assertEquals(UiInsets.NONE, wide.safeArea(1280, 720), "not a phone ratio")
        val project = ViewportAspect(null, simulateSafeArea = true)
        assertEquals(UiInsets(top = SIMULATED_NOTCH_PIXELS), project.safeArea(400, 800), "a portrait project ratio")
        assertEquals(UiInsets.NONE, project.safeArea(800, 400))
    }
}
