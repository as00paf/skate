package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.Scene
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.pow

class ToneCurveTest {

    @AfterEach
    fun resetShared() = ToneUniforms.set(ToneCurve.ACES_FITTED, 1f)

    @Test
    fun Unmap_InvertsMap_ForBothCurvesAndExposures() {
        for (curve in ToneCurve.entries) for (exposure in floatArrayOf(0.5f, 1f, 2f)) {
            for (radiance in floatArrayOf(0f, 0.01f, 0.18f, 0.5f, 1f, 3f)) {
                val display = curve.map(radiance, exposure)
                assertEquals(radiance, curve.unmap(display, exposure), 1e-3f + radiance * 2e-3f,
                    "$curve x$exposure at $radiance")
            }
        }
    }

    @Test
    fun Reinhard_IsTheFormerTransform() {
        for (x in floatArrayOf(0.1f, 1f, 4f)) assertEquals((x / (1f + x)).pow(1f / 2.2f), ToneCurve.REINHARD.map(x),
            1e-6f)
    }

    @Test
    fun Aces_HasMoreContrastThanReinhard() {
        // Darker shadows, brighter mid-tones and highlights
        assertTrue(ToneCurve.ACES_FITTED.map(0.02f) < ToneCurve.REINHARD.map(0.02f))
        assertTrue(ToneCurve.ACES_FITTED.map(0.18f) > ToneCurve.REINHARD.map(0.18f))
        assertTrue(ToneCurve.ACES_FITTED.map(1f) > ToneCurve.REINHARD.map(1f))
        val aces = ToneCurve.ACES_FITTED.map(1f) - ToneCurve.ACES_FITTED.map(0.05f)
        val reinhard = ToneCurve.REINHARD.map(1f) - ToneCurve.REINHARD.map(0.05f)
        assertTrue(aces > reinhard + 0.1f, "range 0.05..1: ACES $aces, Reinhard $reinhard")
    }

    @Test
    fun Aces_RollsOffBelowWhite_ForLitSurfaces() {
        // A white surface in full sun (radiance about 1) is bright but not clipped
        assertTrue(ToneCurve.ACES_FITTED.map(1f) < 0.95f)
        assertEquals(1f, ToneCurve.ACES_FITTED.map(100f), 1e-6f)
    }

    @Test
    fun Exposure_IsUploadedInStops_SoAnUnsetUniformMeansOne() {
        assertEquals(0f, ToneCurve.exposureEv(1f), 1e-6f)
        assertEquals(1f, ToneCurve.exposureEv(2f), 1e-6f)
        assertEquals(-3f, ToneCurve.exposureEv(0.125f), 1e-5f)
        assertEquals(2f, ToneCurve.exposureOf(ToneCurve.exposureEv(2f)), 1e-5f)
        assertEquals(ToneCurve.ACES_FITTED.map(0.5f, 2f), ToneCurve.ACES_FITTED.map(1f), 1e-6f)
    }

    @Test
    fun ShaderIds_ZeroIsTheDefaultCurve() {
        assertEquals(0, ToneCurve.ACES_FITTED.shaderId)
        assertEquals(1, ToneCurve.REINHARD.shaderId)
        assertEquals(ToneCurve.ACES_FITTED, ToneCurve.of(PostProcessProfile.DEFAULT.sceneFilmicCurve))
        assertEquals(1f, PostProcessProfile.DEFAULT.sceneExposure)
    }

    @Test
    fun Resolve_TakesTheSceneOverride_ElseTheProjectDefault() {
        val config = PostProcessConfig(PostProcessProfile(sceneFilmicCurve = false, sceneExposure = 1.5f))
        val scene = Scene("s")
        ToneUniforms.resolve(scene, config)
        assertEquals(ToneCurve.REINHARD, ToneUniforms.curve)
        assertEquals(1.5f, ToneUniforms.exposure)

        scene.addComponent(PostProcessComponent(setOf(PostProcessParam.SCENE_FILMIC_CURVE),
            PostProcessProfile(sceneFilmicCurve = true, sceneExposure = 4f)))
        ToneUniforms.resolve(scene, config)
        assertEquals(ToneCurve.ACES_FITTED, ToneUniforms.curve)
        assertEquals(1.5f, ToneUniforms.exposure, "exposure is not overridden")
    }

    @Test
    fun Profile_ClampsSceneExposure() {
        assertEquals(8f, PostProcessProfile().with(PostProcessParam.SCENE_EXPOSURE, 50f).sceneExposure)
        assertEquals(0.125f, PostProcessProfile().with(PostProcessParam.SCENE_EXPOSURE, 0f).sceneExposure)
    }

    @Test
    fun Shader_MirrorsTheCurveConstants() {
        val glsl = File("assets/Shaders/tone.glsl").readText()
        assertTrue("(x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14)" in glsl)
        assertTrue("TONE_GAMMA = ${ToneCurve.GAMMA}" in glsl)
        assertTrue("TONE_MAX_LINEAR = ${ToneCurve.MAX_LINEAR}" in glsl)
        assertTrue("uToneCurve == ${ToneCurve.REINHARD.shaderId} ?" in glsl)
    }
}
