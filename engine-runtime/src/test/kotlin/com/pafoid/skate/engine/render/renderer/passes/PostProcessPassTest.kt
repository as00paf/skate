package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.post.PostProcessProfile
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Post Process Pass Tests")
class PostProcessPassTest {

    private fun createPostProcessPass(
        settings: PostProcessSettings = PostProcessSettings(),
        config: PostProcessConfig = PostProcessConfig(),
    ): PostProcessPass {
        val frameBuffer = mockk<FrameBuffer>(relaxed = true)
        val bloomShader = mockk<Shader>()
        val tonemapShader = mockk<Shader>()
        val gammaShader = mockk<Shader>()
        val fxaaShader = mockk<Shader>()
        val ssaoShader = mockk<Shader>()
        val vaoLoader = mockk<VAOLoader>(relaxed = true)
        return PostProcessPass(
            frameBuffer = frameBuffer,
            useFbo = true,
            bloomShader = bloomShader,
            tonemapShader = tonemapShader,
            gammaShader = gammaShader,
            fxaaShader = fxaaShader,
            ssaoShader = ssaoShader,
            vaoLoader = vaoLoader,
            settings = settings,
            config = config,
        )
    }

    @Test
    @DisplayName("should resolve enabled effects in canonical pipeline order")
    fun shouldResolveEnabledEffectsInCanonicalPipelineOrder() {
        val pass = createPostProcessPass()

        assertEquals(
            listOf(
                PostEffect.BLOOM,
                PostEffect.FXAA,
            ),
            pass.resolvedEffects()
        )
    }

    @Test
    @DisplayName("should resolve no effects when the post process pass is disabled")
    fun shouldResolveNoEffectsWhenPassIsDisabled() {
        val pass = createPostProcessPass()
        pass.toggleEnable()

        assertFalse(pass.isEnabled)
        assertTrue(pass.resolvedEffects().isEmpty())
    }

    @Test
    @DisplayName("should restore resolved effects when the pass is re-enabled")
    fun shouldRestoreResolvedEffectsWhenPassIsReEnabled() {
        val pass = createPostProcessPass()
        pass.toggleEnable()
        pass.toggleEnable()

        assertTrue(pass.isEnabled)
        assertEquals(
            listOf(
                PostEffect.BLOOM,
                PostEffect.FXAA,
            ),
            pass.resolvedEffects()
        )
    }

    @Test
    @DisplayName("should not allow disabling the post process pass when canDisable is false")
    fun shouldNotAllowDisablingPostProcessPassWhenCanDisableIsFalse() {
        val pass = FixedPostProcessPass(
            frameBuffer = mockk<FrameBuffer>(relaxed = true),
            useFbo = true,
            bloomShader = mockk<Shader>(),
            tonemapShader = mockk<Shader>(),
            gammaShader = mockk<Shader>(),
            fxaaShader = mockk<Shader>(),
            ssaoShader = mockk<Shader>(),
            vaoLoader = mockk<VAOLoader>(relaxed = true),
        )

        pass.toggleEnable()

        assertTrue(pass.isEnabled)
        assertEquals(2, pass.resolvedEffects().size) // bloom + FXAA (tonemap and gamma are off by default)
    }

    @Test
    @DisplayName("should toggle individual effects through the stages, in the saved project defaults")
    fun shouldToggleIndividualEffectsThroughTheStages() {
        val config = PostProcessConfig()
        val pass = createPostProcessPass(config = config)
        val ssao = PostEffect.DEFAULT_PIPELINE.indexOf(PostEffect.SSAO)

        assertFalse(pass.isStageEnabled(ssao))
        pass.setStageEnabled(ssao, true)
        assertTrue(config.projectDefaults.ssaoEnabled)
        assertTrue(pass.isStageEnabled(ssao))
        pass.setStageEnabled(ssao, false)
        assertFalse(config.projectDefaults.ssaoEnabled)
    }

    @Test
    @DisplayName("stage toggles edit the last rendered scene's override when it has one (REN-45 4.1)")
    fun stageTogglesEditTheSceneOverride() {
        val config = PostProcessConfig()
        val pass = createPostProcessPass(config = config)
        val overrides = PostProcessComponent(setOf(PostProcessParam.BLOOM_ENABLED), PostProcessProfile(bloomEnabled = false))
        val scene = Scene("post").apply { attachComponent(overrides) }
        pass.isEnabled = false // records the scene without touching the GPU
        pass.execute(scene)
        val bloom = PostEffect.DEFAULT_PIPELINE.indexOf(PostEffect.BLOOM)

        assertFalse(pass.isStageEnabled(bloom), "shows the scene's authored value")
        pass.setStageEnabled(bloom, true)
        assertTrue(overrides.values.bloomEnabled)
        assertTrue(config.projectDefaults.bloomEnabled, "the project is untouched")
    }

    @Test
    @DisplayName("resolve applies the scene overrides and the quality cap")
    fun resolveAppliesOverridesAndCap() {
        val config = PostProcessConfig(PostProcessProfile(ssaoEnabled = true), PostProcessQuality.MEDIUM)
        val pass = createPostProcessPass(config = config)
        val scene = Scene("post").apply {
            attachComponent(
                PostProcessComponent(setOf(PostProcessParam.FXAA_ENABLED), PostProcessProfile(fxaaEnabled = false)),
            )
        }
        pass.resolve(scene)
        assertEquals(listOf(PostEffect.BLOOM), pass.resolvedEffects())
        assertFalse(pass.isEffectEnabled(PostEffect.SSAO), "capped by Medium")
        assertTrue(pass.isEffectAuthored(PostEffect.SSAO), "authored on: only the cap hides it")
    }

    @Test
    @DisplayName("should skip execution when no post processing effect is enabled")
    fun shouldSkipExecutionWhenNoPostProcessingEffectIsEnabled() {
        val none = PostProcessProfile(bloomEnabled = false, fxaaEnabled = false)
        val pass = createPostProcessPass(config = PostProcessConfig(none))

        pass.execute(mockk<Scene>(relaxed = true))

        // No effects enabled -> nothing to render, and no GL state was touched.
        assertTrue(pass.resolvedEffects().isEmpty())
    }

    @Test
    @DisplayName("should skip execution when the post process pass is disabled")
    fun shouldSkipExecutionWhenPostProcessPassIsDisabled() {
        val pass = createPostProcessPass()
        pass.toggleEnable()

        pass.execute(mockk<Scene>(relaxed = true))

        assertTrue(pass.resolvedEffects().isEmpty())
    }

    private class FixedPostProcessPass(
        frameBuffer: FrameBuffer,
        useFbo: Boolean,
        bloomShader: Shader,
        tonemapShader: Shader,
        gammaShader: Shader,
        fxaaShader: Shader,
        ssaoShader: Shader,
        vaoLoader: VAOLoader,
    ) : PostProcessPass(
        frameBuffer = frameBuffer,
        useFbo = useFbo,
        bloomShader = bloomShader,
        tonemapShader = tonemapShader,
        gammaShader = gammaShader,
        fxaaShader = fxaaShader,
        ssaoShader = ssaoShader,
        vaoLoader = vaoLoader,
    ) {
        override val canDisable: Boolean = false
    }
}
