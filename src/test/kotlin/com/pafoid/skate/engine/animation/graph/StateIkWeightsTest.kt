package com.pafoid.skate.engine.animation.graph

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ANI-30: per-state IK weights in the controller asset, crossfaded over transition durations. */
class StateIkWeightsTest {
    private fun motion(dur: Float = 1f) = ClipMotion("c", dur) { _, _ -> }

    private val asset = AnimationControllerAsset(
        "c", "walk",
        listOf(
            StateDef("walk", "m"),
            StateDef("ride", "m", ik = mapOf("feet" to 0f, "look" to 0.5f)),
            StateDef("trick", "m", ik = mapOf("look" to 0f)),
            StateDef("snap", "m", ik = mapOf("feet" to 0f)),
        ),
        listOf(
            TransitionDef(null, "ride", listOf(TransitionCondition("ride", ConditionOp.TRIGGER)), duration = 0.4f),
            TransitionDef(null, "trick", listOf(TransitionCondition("trick", ConditionOp.TRIGGER)), duration = 0.5f),
            TransitionDef(null, "snap", listOf(TransitionCondition("snap", ConditionOp.TRIGGER)), duration = 0f),
        ),
    )

    private fun machine() = AnimationStateMachine(asset, mapOf("m" to motion()), 1)

    private fun AnimationStateMachine.go(trigger: String) { parameters.setTrigger(trigger); update(0f) }

    @Test
    fun UnlistedChainsKeepWeightOne_ListedOnesAreClamped() {
        val s = StateDef("s", "m", ik = mapOf("a" to 0.3f, "b" to 2f, "c" to -1f))
        assertEquals(1f, s.ikWeight("other"))
        assertEquals(0.3f, s.ikWeight("a"))
        assertEquals(1f, s.ikWeight("b"))
        assertEquals(0f, s.ikWeight("c"))
        assertEquals(1f, machine().ikWeight("feet"), "default state lists nothing")
    }

    @Test
    fun WeightRampsLinearlyOverTheTransitionDuration() {
        val m = machine()
        m.go("ride")
        assertEquals("ride", m.nextState)
        assertEquals(1f, m.ikWeight("feet"), 1e-5f, "fade just started")
        m.update(0.1f); assertEquals(0.75f, m.ikWeight("feet"), 1e-5f)
        assertEquals(0.875f, m.ikWeight("look"), 1e-5f)
        m.update(0.1f); assertEquals(0.5f, m.ikWeight("feet"), 1e-5f)
        m.update(0.1f); assertEquals(0.25f, m.ikWeight("feet"), 1e-5f)
        m.update(0.1f)
        assertEquals("ride", m.currentState)
        assertEquals(0f, m.ikWeight("feet"), 1e-5f)
        assertEquals(0.5f, m.ikWeight("look"), 1e-5f)
        assertEquals(1f, m.ikWeight("hands"), 1e-5f, "a chain no state lists stays at 1")
    }

    @Test
    fun GameplayBlendOverrideSetsTheRampTime() {
        val m = machine()
        m.blendOverrides["ride"] = 1f
        m.go("ride")
        m.update(0.25f)
        assertEquals(0.75f, m.ikWeight("feet"), 1e-5f)
    }

    @Test
    fun InterruptedFadeStartsFromTheWeightOnScreen() {
        val m = machine()
        m.go("ride")
        m.update(0.2f)
        assertEquals(0.5f, m.ikWeight("feet"), 1e-5f)
        assertEquals(0.75f, m.ikWeight("look"), 1e-5f)
        m.go("trick") // 0.5 s fade, trick lists look = 0 and leaves feet at 1
        assertEquals("trick", m.nextState)
        assertEquals(0.5f, m.ikWeight("feet"), 1e-5f, "no jump on interrupt")
        assertEquals(0.75f, m.ikWeight("look"), 1e-5f)
        m.update(0.25f)
        assertEquals(0.75f, m.ikWeight("feet"), 1e-5f)
        assertEquals(0.375f, m.ikWeight("look"), 1e-5f)
        m.update(0.25f)
        assertEquals("trick", m.currentState)
        assertEquals(1f, m.ikWeight("feet"), 1e-5f)
        assertEquals(0f, m.ikWeight("look"), 1e-5f)
    }

    @Test
    fun ZeroDurationTransitionSwitchesAtOnce_ResetGoesBackToTheDefault() {
        val m = machine()
        m.go("snap")
        assertEquals("snap", m.currentState)
        assertEquals(0f, m.ikWeight("feet"))
        m.reset()
        assertEquals(1f, m.ikWeight("feet"))
    }

    @Test
    fun JsonRoundTrip_OldFilesReadWithoutWeights() {
        val back = AnimationControllerAsset.fromJson(asset.toJson())
        assertEquals(mapOf("feet" to 0f, "look" to 0.5f), back.states.first { it.name == "ride" }.ik)
        val old = AnimationControllerAsset.fromJson("""{"name":"c","defaultState":"a","states":[{"name":"a","motion":"m"}]}""")
        assertEquals(emptyMap<String, Float>(), old.states.single().ik)
    }

    @Test
    fun OutOfRangeWeightsAreWarnedNotFatal() {
        val bad = asset.copy(states = asset.states + StateDef("odd", "m", ik = mapOf("feet" to 1.5f)))
        assertTrue(bad.warnings().any { "'odd'" in it && "feet" in it }, bad.warnings().toString())
        assertTrue(bad.issues(setOf("m")).isEmpty())
    }

    @Test
    fun EditorSetsRenamesAndRemovesWeights() {
        val e = ControllerEditor(asset)
        e.setIkWeight("walk", "hands", 3f)
        assertEquals(mapOf("hands" to 1f), e.asset.states.first { it.name == "walk" }.ik, "clamped")
        e.renameIkWeight("ride", "feet", "legs")
        assertEquals(listOf("legs", "look"), e.asset.states.first { it.name == "ride" }.ik.keys.toList(), "order kept")
        assertThrows(IllegalArgumentException::class.java) { e.renameIkWeight("ride", "legs", "look") }
        assertThrows(IllegalArgumentException::class.java) { e.setIkWeight("ride", " ", 1f) }
        e.removeIkWeight("ride", "legs")
        assertEquals(mapOf("look" to 0.5f), e.asset.states.first { it.name == "ride" }.ik)
    }
}
