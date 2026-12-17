package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostEffect
import com.pafoid.skate.engine.render.renderer.passes.PostProcessSettings
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PostProcessProfileTest {

    @Test
    fun Profile_DefaultsMatchTheHistoricalSettingsDefaults() {
        assertEquals(PostProcessProfile(), PostProcessProfile.from(PostProcessSettings()))
        val out = PostProcessSettings().apply { PostEffect.entries.forEach { setEnabled(it, true) }; bloomIntensity = 3f }
        PostProcessProfile().writeTo(out)
        assertEquals(PostProcessProfile(), PostProcessProfile.from(out))
    }

    @Test
    fun Param_EveryEffectHasOneToggleAndEveryParamRoundTrips() {
        for (effect in PostEffect.entries) {
            val params = PostProcessParam.of(effect)
            assertEquals(1, params.count { it.isStageToggle }, effect.name)
            assertTrue(params.none { it.isStageToggle && !it.isToggle }, effect.name)
            assertEquals(params.first(), PostProcessParam.toggleOf(effect))
        }
        for (p in PostProcessParam.entries) {
            val profile = PostProcessProfile()
            if (p.isToggle) {
                val flipped = profile.with(p, !profile.getBoolean(p))
                assertEquals(!profile.getBoolean(p), flipped.getBoolean(p), p.name)
                assertEquals(1, PostProcessParam.entries.count { !flipped.sameValue(it, profile) }, "only $p changed")
            } else {
                val v = (p.min + p.max) / 2f
                assertEquals(v, profile.with(p, v).getFloat(p), p.name)
                assertEquals(1, PostProcessParam.entries.count { !profile.with(p, v).sameValue(it, profile) }, "only $p changed")
            }
            assertTrue(p.labelKey.startsWith("lbl.post_process.param."))
        }
    }

    @Test
    fun Profile_WriteParamWritesOnlyThatParam() {
        val edited = PostProcessProfile(ssaoEnabled = true, bloomIntensity = 2f, gammaValue = 1.8f)
        for (p in PostProcessParam.entries) {
            val out = PostProcessSettings()
            edited.writeParam(p, out)
            val result = PostProcessProfile.from(out)
            for (other in PostProcessParam.entries) {
                val expected = if (other == p) edited else PostProcessProfile()
                assertTrue(result.sameValue(other, expected), "$p wrote $other")
            }
        }
    }

    @Test
    fun Profile_ValuesAreClampedToTheirRange() {
        assertEquals(5f, PostProcessProfile().with(PostProcessParam.BLOOM_INTENSITY, 99f).bloomIntensity)
        assertEquals(1f, PostProcessProfile().with(PostProcessParam.GAMMA_VALUE, 0f).gammaValue)
        val wild = PostProcessProfile(fxaaStrength = -3f, tonemappingExposure = 0f, ssaoRadius = 100f)
        val clamped = wild.clamped()
        assertEquals(0f, clamped.fxaaStrength)
        assertEquals(0.01f, clamped.tonemappingExposure)
        assertEquals(8f, clamped.ssaoRadius)
    }

    @Test
    fun Profile_WrongKindAccessThrows() {
        assertThrows(IllegalArgumentException::class.java) { PostProcessProfile().getFloat(PostProcessParam.BLOOM_ENABLED) }
        assertThrows(IllegalArgumentException::class.java) { PostProcessProfile().getBoolean(PostProcessParam.BLOOM_INTENSITY) }
    }

    @Test
    fun Profile_JsonRoundTrip_AndMissingFieldsLoadAsDefaults() {
        val json = Json { ignoreUnknownKeys = true }
        val profile = PostProcessProfile(ssaoEnabled = true, bloomThreshold = 0.7f, fxaaEnabled = false)
        assertEquals(profile, json.decodeFromString(PostProcessProfile.serializer(), json.encodeToString(PostProcessProfile.serializer(), profile)))
        val partial = json.decodeFromString(PostProcessProfile.serializer(), """{"bloomIntensity":0.4}""")
        assertEquals(PostProcessProfile(bloomIntensity = 0.4f), partial)
        assertFalse(partial.ssaoEnabled)
    }
}
