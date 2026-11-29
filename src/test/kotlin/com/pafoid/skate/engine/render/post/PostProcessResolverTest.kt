package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostEffect
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessSettings
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-45 §4: project defaults → per-field scene overrides → quality cap; §4.1 stage edits. */
class PostProcessResolverTest {

    private val allOn = PostProcessProfile(ssaoEnabled = true, tonemappingEnabled = true, gammaEnabled = true)

    private fun resolve(defaults: PostProcessProfile, scene: PostProcessComponent? = null, quality: PostProcessQuality = PostProcessQuality.ULTRA) =
        PostProcessSettings().also { PostProcessResolver.resolve(defaults, scene, quality, it) }

    @Test
    fun Resolve_DefaultsOnly() {
        val defaults = PostProcessProfile(bloomIntensity = 0.3f, gammaEnabled = true)
        assertEquals(defaults, PostProcessProfile.from(resolve(defaults)))
    }

    @Test
    fun Resolve_PerFieldOverrideReplacesOnlyThatField() {
        val scene = PostProcessComponent(
            overrides = setOf(PostProcessParam.BLOOM_INTENSITY),
            values = PostProcessProfile(bloomIntensity = 2f, bloomThreshold = 9f, fxaaEnabled = false),
        )
        val out = resolve(PostProcessProfile(), scene)
        assertEquals(2f, out.bloomIntensity)
        assertEquals(1f, out.bloomThreshold, "not overridden: project value")
        assertTrue(out.fxaaEnabled, "not overridden: project value")
        assertEquals(PostProcessProfile.from(out), PostProcessResolver.authored(PostProcessProfile(), scene))
    }

    @Test
    fun Resolve_DisabledComponentOverridesNothing() {
        val scene = PostProcessComponent(setOf(PostProcessParam.FXAA_ENABLED), PostProcessProfile(fxaaEnabled = false)).apply { enabled = false }
        assertTrue(resolve(PostProcessProfile(), scene).fxaaEnabled)
        assertTrue(PostProcessResolver.authoredBoolean(PostProcessProfile(), scene, PostProcessParam.FXAA_ENABLED))
    }

    @Test
    fun QualityCap_FollowsTheTable_AndNeverChangesValues() {
        val expected = mapOf(
            PostProcessQuality.LOW to setOf(PostEffect.TONEMAPPING, PostEffect.GAMMA_CORRECTION),
            PostProcessQuality.MEDIUM to setOf(PostEffect.BLOOM, PostEffect.TONEMAPPING, PostEffect.GAMMA_CORRECTION, PostEffect.FXAA),
            PostProcessQuality.HIGH to PostEffect.entries.toSet(),
            PostProcessQuality.ULTRA to PostEffect.entries.toSet(),
        )
        val tuned = allOn.copy(bloomIntensity = 0.7f, ssaoRadius = 0.2f)
        for ((quality, running) in expected) {
            val out = resolve(tuned, quality = quality)
            assertEquals(running, out.enabledEffects().toSet(), quality.name)
            assertEquals(0.7f, out.bloomIntensity, "values untouched at $quality")
            assertEquals(0.2f, out.ssaoRadius, "values untouched at $quality")
            assertEquals(PostProcessQualityCap.ssrSteps(quality), out.ssrSteps)
        }
    }

    @Test
    fun QualityCap_NeverSwitchesAnEffectOn() {
        val none = PostProcessProfile(bloomEnabled = false, fxaaEnabled = false)
        for (quality in PostProcessQuality.entries) assertTrue(resolve(none, quality = quality).enabledEffects().isEmpty(), quality.name)
    }

    @Test
    fun QualityCap_SsrSteps() {
        assertEquals(listOf(0, 16, 32, 32), PostProcessQuality.entries.map(PostProcessQualityCap::ssrSteps))
    }

    @Test
    fun SetAuthored_WritesWhereTheValueComesFrom() {
        val config = PostProcessConfig()
        val scene = PostProcessComponent(setOf(PostProcessParam.BLOOM_ENABLED), PostProcessProfile(bloomEnabled = true))

        PostProcessResolver.setAuthored(config, scene, PostProcessParam.BLOOM_ENABLED, false)
        assertFalse(scene.values.bloomEnabled, "overridden: the scene is edited")
        assertTrue(config.projectDefaults.bloomEnabled)

        PostProcessResolver.setAuthored(config, scene, PostProcessParam.FXAA_ENABLED, false)
        assertFalse(config.projectDefaults.fxaaEnabled, "not overridden: the project is edited")
        assertTrue(scene.values.fxaaEnabled)

        PostProcessResolver.setAuthored(config, null, PostProcessParam.SSAO_ENABLED, true)
        assertTrue(config.projectDefaults.ssaoEnabled)
    }

    @Test
    fun Component_TickingSeedsFromTheProject_UntickingKeepsTheValue() {
        val project = PostProcessProfile(bloomIntensity = 0.4f)
        val scene = PostProcessComponent()
        scene.setOverride(PostProcessParam.BLOOM_INTENSITY, true, project)
        assertEquals(0.4f, scene.values.bloomIntensity)
        assertTrue(scene.overrides(PostProcessParam.BLOOM_INTENSITY))

        scene.values = scene.values.with(PostProcessParam.BLOOM_INTENSITY, 1.5f)
        scene.setOverride(PostProcessParam.BLOOM_INTENSITY, false, project)
        assertFalse(scene.overrides(PostProcessParam.BLOOM_INTENSITY))
        assertEquals(1.5f, scene.values.bloomIntensity)

        val state = scene.state()
        scene.reset()
        assertTrue(scene.overrides.isEmpty())
        scene.restore(state)
        assertEquals(state, scene.state())
    }

    @Test
    fun Component_JsonRoundTrip() {
        val json = Json
        val c = PostProcessComponent(setOf(PostProcessParam.GAMMA_VALUE, PostProcessParam.SSAO_ENABLED), PostProcessProfile(gammaValue = 2.6f, ssaoEnabled = true))
        val back = json.decodeFromString(PostProcessComponent.serializer(), json.encodeToString(PostProcessComponent.serializer(), c))
        assertEquals(c.state(), back.state())
    }

    @Test
    fun Config_ListenersRunOnRealChangesOnly() {
        val config = PostProcessConfig()
        val seen = mutableListOf<PostProcessProfile>()
        val listener: (PostProcessProfile) -> Unit = { seen += it }
        config.addDefaultsListener(listener)
        config.projectDefaults = PostProcessProfile()
        assertTrue(seen.isEmpty(), "same profile: no event")
        config.projectDefaults = PostProcessProfile(bloomEnabled = false)
        assertEquals(listOf(PostProcessProfile(bloomEnabled = false)), seen)
        config.removeDefaultsListener(listener)
        config.projectDefaults = PostProcessProfile()
        assertEquals(1, seen.size)
    }
}
