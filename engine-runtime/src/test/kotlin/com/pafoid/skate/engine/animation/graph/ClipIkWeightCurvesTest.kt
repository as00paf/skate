package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.SkWeightKey
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ClipIkWeightCurvesTest {
    /** 0 → 1 linearly over the clip's 1 s. */
    private val ramp: AnimationSampler = SkIkCurve("feet", keys = listOf(SkWeightKey(0f, 0f), SkWeightKey(1f, 1f))).toSampler().orFail()
    private fun curved() = ClipMotion("curved", 1f, mapOf("feet" to ramp)) { _, _ -> }
    private fun plain() = ClipMotion("plain", 1f) { _, _ -> }

    @Test
    fun ClipMotion_SamplesItsCurveAtClipTime() {
        val slowRamp = SkIkCurve("feet", keys = listOf(SkWeightKey(0f, 0f), SkWeightKey(2f, 1f))).toSampler().orFail()
        val m = ClipMotion("slow", 2f, mapOf("feet" to slowRamp)) { _, _ -> }
        assertEquals(
            0.25f,
            m.ikWeight("feet", AnimParameters(), 0.25f).orFail(),
            1e-5f,
            "normalized 0.25 of 2 s = 0.5 s",
        )
        assertNull(m.ikWeight("look", AnimParameters(), 0.5f))
        assertEquals(setOf("feet"), m.ikCurveChains)
        assertNull(plain().ikWeight("feet", AnimParameters(), 0.5f))
    }

    @Test
    fun BlendTrees_BlendCurvesByWeight_AChildWithoutOneCountsAsOne() {
        val params = AnimParameters().apply { setFloat("x", 0.5f) }
        val tree = BlendTree1D("x", listOf(0f to curved(), 1f to plain()))
        assertEquals(0.6f, tree.ikWeight("feet", params, 0.2f).orFail(), 1e-5f)
        params.setFloat("x", 0f)
        assertEquals(0.2f, tree.ikWeight("feet", params, 0.2f).orFail(), 1e-5f)
        assertNull(BlendTree1D("x", listOf(0f to plain(), 1f to plain())).ikWeight("feet", params, 0.2f))
        val tree2 = BlendTree2D("x", "y", listOf(Triple(0f, 0f, curved()), Triple(1f, 0f, plain())))
        assertEquals(setOf("feet"), tree2.ikCurveChains)
        assertEquals(
            0.2f,
            tree2.ikWeight("feet", AnimParameters(), 0.2f).orFail(),
            1e-5f,
            "at (0, 0) only the curved child counts",
        )
    }

    @Test
    fun FittedMotion_KeepsItsClipsCurves() {
        val fitted = FittedMotion(curved(), 0, Vector3f())
        assertEquals(0.4f, fitted.ikWeight("feet", AnimParameters(), 0.4f).orFail(), 1e-5f)
        assertEquals(setOf("feet"), fitted.ikCurveChains)
    }

    private val asset = AnimationControllerAsset(
        "c", "walk",
        listOf(StateDef("walk", "curved", ik = mapOf("feet" to 0.5f)), StateDef("stand", "plain")),
        listOf(TransitionDef(null, "stand", listOf(TransitionCondition("stand", ConditionOp.TRIGGER)), duration = 0.4f)),
    )

    private fun machine() = AnimationStateMachine(asset, mapOf("curved" to curved(), "plain" to plain()), 1)

    @Test
    fun StateMachine_MultipliesTheStateWeightByTheCurveAtTheStatesTime() {
        val m = machine()
        assertEquals(0f, m.ikWeight("feet"), 1e-5f, "curve starts at 0")
        m.update(0.5f)
        assertEquals(0.25f, m.ikWeight("feet"), 1e-5f, "state 0.5 x curve 0.5")
        assertEquals(1f, m.ikWeight("look"), 1e-5f, "a chain without curve or state weight stays at 1")
    }

    @Test
    fun StateMachine_CrossfadesFromTheCurvedWeight() {
        val m = machine()
        m.update(0.5f) // 0.25 on screen
        m.parameters.setTrigger("stand")
        m.update(0f)
        assertEquals(0.25f, m.ikWeight("feet"), 1e-5f, "fade just started")
        m.update(0.2f) // walk keeps playing under the fade: curve 0.7, state 0.5 -> 0.35, half way to stand's 1
        assertEquals(0.675f, m.ikWeight("feet"), 1e-5f)
        m.update(0.2f)
        assertEquals(1f, m.ikWeight("feet"), 1e-5f)
    }
}
