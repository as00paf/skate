package com.pafoid.skate.engine.animation.graph

import org.joml.Quaternionf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

/** ANI-57: controller layers, an upper-body OVERRIDE layer and an ADDITIVE one, over a base state. */
class ControllerLayerTest {

    // Two bones: 0 stands for the legs (outside the mask), 1 for the arms (inside it).
    private val upper = BoneMask(floatArrayOf(0f, 1f))

    private fun clip(name: String, dur: Float = 1f, fill: (Float, Pose) -> Unit) = ClipMotion(name, dur) { t, out -> fill(t, out) }

    private val walk = clip("walk") { _, out -> out.translations[0] = 1f; out.translations[3] = 1f }
    private val aim = clip("aim") { _, out -> out.translations[0] = 9f; out.translations[3] = 5f }
    // The flinch (0.5 s): from 2 at its first frame to 5 at its end on bone 1, and a turn about X growing to 30 degrees.
    private val hit = clip("hit", 0.5f) { seconds, out ->
        val t = seconds / 0.5f
        out.translations[3] = 2f + 3f * t
        val q = Quaternionf().rotateX((PI / 6).toFloat() * t)
        out.rotations[4] = q.x; out.rotations[5] = q.y; out.rotations[6] = q.z; out.rotations[7] = q.w
    }

    private val aimLayer = LayerDef(
        name = "Upper body",
        defaultState = "off",
        states = listOf(StateDef("off", ""), StateDef("aim", "aim", events = listOf(AnimEventDef(0.5f, "aim_half")))),
        transitions = listOf(
            TransitionDef("off", "aim", listOf(TransitionCondition("aiming", ConditionOp.TRUE)), duration = 0.2f),
            TransitionDef("aim", "off", listOf(TransitionCondition("aiming", ConditionOp.FALSE)), duration = 0.2f),
        ),
        mask = AnimatorMaskDef(MaskPreset.UPPER_BODY),
    )

    private val hitLayer = LayerDef(
        name = "Hit",
        defaultState = "off",
        states = listOf(StateDef("off", ""), StateDef("hit", "hit", loop = false)),
        transitions = listOf(
            TransitionDef(null, "hit", listOf(TransitionCondition("hit", ConditionOp.TRIGGER)), duration = 0f),
            TransitionDef("hit", "off", hasExitTime = true, exitTime = 1f, duration = 0f),
        ),
        blend = LayerBlend.ADDITIVE,
    )

    private fun machine(vararg layers: LayerDef, masks: List<BoneMask?> = layers.map { if (it.blend == LayerBlend.OVERRIDE) upper else null }) =
        AnimationStateMachine(
            AnimationControllerAsset(
                "enemy", "walk",
                listOf(StateDef("walk", "walk"), StateDef("run", "run")),
                listOf(
                    TransitionDef(null, "run", listOf(TransitionCondition("running", ConditionOp.TRUE)), duration = 0.4f),
                    TransitionDef(null, "walk", listOf(TransitionCondition("running", ConditionOp.FALSE)), duration = 0.4f),
                ),
                layers = layers.toList(),
            ),
            mapOf("walk" to walk, "run" to clip("run") { _, out -> out.translations[0] = 3f; out.translations[3] = 3f }, "aim" to aim, "hit" to hit, "" to RestMotion()),
            2,
            layerMasks = masks,
        )

    @Test
    fun `OverrideLayer_Off_LeavesTheBasePose`() {
        val m = machine(aimLayer)
        m.update(0.1f)
        assertEquals(1f, m.pose.translations[0], 1e-5f)
        assertEquals(1f, m.pose.translations[3], 1e-5f)
        assertEquals(0f, m.layerWeight(0), 1e-5f)
    }

    @Test
    fun `OverrideLayer_FadesInOverItsTransition_OnTheMaskedBonesOnly`() {
        val m = machine(aimLayer)
        m.parameters.setBool("aiming", true)
        m.update(0.01f) // the layer starts its transition
        m.update(0.1f)
        assertEquals(0.5f, m.layerWeight(0), 0.06f)
        assertEquals(3f, m.pose.translations[3], 0.25f)
        m.update(0.2f)
        assertEquals(1f, m.layerWeight(0), 1e-5f)
        assertEquals(5f, m.pose.translations[3], 1e-4f, "the arms aim")
        assertEquals(1f, m.pose.translations[0], 1e-5f, "the legs keep walking")
    }

    @Test
    fun `OverrideLayer_FadesOut_WhenItsParameterGoesOff`() {
        val m = machine(aimLayer)
        m.parameters.setBool("aiming", true)
        m.update(0.01f); m.update(0.3f)
        m.parameters.setBool("aiming", false)
        m.update(0.01f); m.update(0.3f)
        assertEquals(0f, m.layerWeight(0), 1e-5f)
        assertEquals(1f, m.pose.translations[3], 1e-5f)
    }

    @Test
    fun `OverrideLayer_KeepsAiming_WhileTheBaseChangesState`() {
        val m = machine(aimLayer)
        m.parameters.setBool("aiming", true)
        m.update(0.01f); m.update(0.3f)
        m.parameters.setBool("running", true)
        m.update(0.01f); m.update(0.5f)
        assertEquals("run", m.currentState)
        assertEquals(3f, m.pose.translations[0], 1e-4f, "the legs run")
        assertEquals(5f, m.pose.translations[3], 1e-4f, "the arms still aim")
    }

    @Test
    fun `InterruptedBaseFade_DoesNotApplyTheLayerTwice`() {
        val m = machine(aimLayer)
        m.parameters.setBool("aiming", true)
        m.update(0.01f); m.update(0.3f)
        m.parameters.setBool("running", true)
        m.update(0.01f); m.update(0.1f) // mid fade walk -> run
        m.parameters.setBool("running", false)
        m.update(0.01f) // interrupted: the frozen source is the base pose, not the aimed one
        m.update(0.5f)
        assertEquals(1f, m.pose.translations[0], 1e-4f)
        assertEquals(5f, m.pose.translations[3], 1e-4f)
    }

    @Test
    fun `AdditiveLayer_AddsTheClipsMovementFromItsFirstFrame_ThenEnds`() {
        val m = machine(hitLayer)
        m.parameters.setTrigger("hit")
        m.update(0.01f)
        assertFalse(m.parameters.hasTrigger("hit"), "the layer used the trigger")
        assertEquals("hit", m.layers[0].currentState)
        m.update(0.24f) // half way through the 0.5 s flinch
        val t = m.layers[0].normalizedTime
        assertEquals(1f + 3f * t, m.pose.translations[3], 1e-3f, "walk + the flinch's movement, not its 2 m offset")
        assertEquals(1f, m.pose.translations[0], 1e-5f, "bone 0 does not move in the flinch")
        val q = Quaternionf(m.pose.rotations[4], m.pose.rotations[5], m.pose.rotations[6], m.pose.rotations[7])
        assertEquals((PI / 6).toFloat() * t, q.angle(), 1e-3f)
        m.update(0.3f); m.update(0.01f)
        assertEquals("off", m.layers[0].currentState)
        assertEquals(1f, m.pose.translations[3], 1e-5f)
    }

    @Test
    fun `AdditiveLayer_OnTopOfTheAimLayer`() {
        val m = machine(aimLayer, hitLayer)
        m.parameters.setBool("aiming", true)
        m.update(0.01f); m.update(0.3f)
        m.parameters.setTrigger("hit")
        m.update(0.01f); m.update(0.24f)
        val t = m.layers[1].normalizedTime
        assertEquals(5f + 3f * t, m.pose.translations[3], 1e-3f)
    }

    @Test
    fun `LayerEvents_ArePublished_WithTheBaseOnes`() {
        val m = machine(aimLayer)
        m.parameters.setBool("aiming", true)
        m.update(0.01f)
        m.update(0.6f)
        assertTrue(m.firedEvents.any { it.name == "aim_half" && it.state == "aim" })
    }

    @Test
    fun `Reset_PutsTheLayersBackInTheirDefaultState`() {
        val m = machine(aimLayer)
        m.parameters.setBool("aiming", true)
        m.update(0.01f); m.update(0.3f)
        m.parameters.setBool("aiming", false)
        m.reset()
        assertEquals("off", m.layers[0].currentState)
        assertEquals(1f, m.pose.translations[3], 1e-5f)
    }

    @Test
    fun `LayerWeight_ScalesTheLayer`() {
        val m = machine(aimLayer.copy(weight = 0.5f))
        m.parameters.setBool("aiming", true)
        m.update(0.01f); m.update(0.3f)
        assertEquals(3f, m.pose.translations[3], 1e-4f)
    }

    @Test
    fun `Asset_InfersLayerParameters_ChecksLayerMotions_AndRoundTrips`() {
        val asset = AnimationControllerAsset("c", "walk", listOf(StateDef("walk", "walk")), layers = listOf(aimLayer, hitLayer))
        val params = ControllerParameters.effective(asset).associate { it.name to it.type }
        assertEquals(ParameterType.BOOL, params["aiming"])
        assertEquals(ParameterType.TRIGGER, params["hit"])
        assertEquals(listOf("Upper body: off -> aim", "Upper body: aim -> off"), ControllerParameters.usages(asset, "aiming"))
        assertEquals(listOf("Layer 'Upper body' state 'aim' uses unknown motion 'aim'", "Layer 'Hit' state 'hit' uses unknown motion 'hit'"), asset.issues(setOf("walk")))
        assertTrue(asset.issues(setOf("walk", "aim", "hit")).isEmpty())
        assertEquals(asset, animationControllerFromJson(asset.toJson()))
    }

    @Test
    fun `RenameParameter_RenamesItInTheLayers`() {
        val editor = ControllerEditor(AnimationControllerAsset("c", "walk", listOf(StateDef("walk", "walk")), layers = listOf(aimLayer)))
        editor.renameParameter("aiming", "aim")
        assertEquals(listOf("aim", "aim"), editor.asset.layers[0].transitions.map { it.conditions.single().parameter })
    }
}
