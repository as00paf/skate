package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.ecs.components.WaterComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-52: the water inspector's Audio section (AUD-15 fields): defaults, custom values, ranges and undo tracking. */
class WaterAudioInspectorTest {
    private val defaults = WaterAudioConfig()

    @Test
    fun values_StartOnTheDefault_AndTickingSeedsIt() {
        val water = WaterComponent()
        for (v in WaterAudioValue.entries) {
            assertNull(v.get(water), v.name)
            assertEquals(v.default(defaults), v.effective(water, defaults))
            v.setCustom(water, true, defaults)
            assertEquals(v.default(defaults), v.get(water), "ticking changes nothing audible")
            v.set(water, v.range(water, defaults).start)
            v.setCustom(water, false, defaults)
            assertNull(v.get(water), "unticked: back to the default")
            assertTrue(v.labelKey == "component.WaterComponent.${v.fieldName}")
        }
    }

    @Test
    fun ranges_VolumesAreUnit_DistancesKeepMinBelowMax() {
        val water = WaterComponent(ambienceMinDistance = 4f, ambienceMaxDistance = 20f)
        assertEquals(0f..1f, WaterAudioValue.AMBIENCE_VOLUME.range(water, defaults))
        assertEquals(0f..20f, WaterAudioValue.AMBIENCE_MIN_DISTANCE.range(water, defaults))
        assertEquals(4f..WaterAudioValue.MAX_DISTANCE, WaterAudioValue.AMBIENCE_MAX_DISTANCE.range(water, defaults))
        // Not custom: the pair is bounded by the defaults
        assertEquals(0f..defaults.splashMaxDistance, WaterAudioValue.SPLASH_MIN_DISTANCE.range(water, defaults))
    }

    @Test
    fun splashClips_CustomListStartsFromTheDefaults_AddRemove() {
        val water = WaterComponent()
        WaterSplashClips.setCustom(water, true, defaults)
        assertEquals(defaults.splashClips, water.splashClips)
        WaterSplashClips.add(water, "Assets/Sounds/plop.wav", defaults)
        WaterSplashClips.add(water, "Assets/Sounds/plop.wav", defaults)
        assertEquals(defaults.splashClips + "Assets/Sounds/plop.wav", water.splashClips, "no duplicates")
        WaterSplashClips.remove(water, 0)
        assertEquals(defaults.splashClips.drop(1) + "Assets/Sounds/plop.wav", water.splashClips)
        WaterSplashClips.setCustom(water, false, defaults)
        assertNull(water.splashClips)
    }

    @Test
    fun ambienceClip_NoneIsSilent_UntickedIsTheDefault() {
        val water = WaterComponent()
        WaterAmbienceClip.setCustom(water, true, defaults)
        assertEquals(defaults.ambienceClip, water.ambienceClip)
        WaterAmbienceClip.pick(water, null)
        assertEquals("", water.ambienceClip, "a custom ambience with no clip is silent")
        assertEquals("", defaults.withOverrides(ambienceClip = water.ambienceClip).ambienceClip)
        WaterAmbienceClip.pick(water, "Assets/Sounds/lake.wav")
        assertEquals("Assets/Sounds/lake.wav", defaults.withOverrides(ambienceClip = water.ambienceClip).ambienceClip, "the runtime plays it")
        WaterAmbienceClip.setCustom(water, false, defaults)
        assertNull(water.ambienceClip)
    }

    @Test
    fun edits_AreOneUndoStepPerGesture_ThroughTheInspectorTracker() {
        val water = WaterComponent()
        val tracker = InspectorEditTracker(clock = { 0L })
        // Ticking Custom is a click: one gesture, settled before the next widget is used
        tracker.track(water) { WaterAudioValue.SPLASH_VOLUME.setCustom(water, true, defaults) }
        val tick = tracker.settle(anyItemActive = false).single().changes.mapKeys { it.key.name }.getValue("splashVolume")
        assertEquals(null, tick.before)
        assertEquals(defaults.splashVolume, tick.after)

        // A drag over several frames is one edit from the value before it
        tracker.track(water) { water.splashVolume = 0.6f }
        tracker.track(water) { water.splashVolume = 0.3f }
        assertTrue(tracker.settle(anyItemActive = true).isEmpty(), "still dragging")
        val drag = tracker.settle(anyItemActive = false).single().changes.mapKeys { it.key.name }.getValue("splashVolume")
        assertEquals(defaults.splashVolume, drag.before)
        assertEquals(0.3f, drag.after)

        tracker.track(water) { WaterSplashClips.setCustom(water, true, defaults) }
        val clips = tracker.settle(anyItemActive = false).single().changes.mapKeys { it.key.name }.getValue("splashClips")
        assertEquals(null, clips.before)
        assertEquals(defaults.splashClips, clips.after)
    }
}
