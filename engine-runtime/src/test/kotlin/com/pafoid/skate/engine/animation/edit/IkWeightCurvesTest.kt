package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class IkWeightCurvesTest {
    private val rise = SkIkCurve("Left foot", keys = listOf(SkWeightKey(0.5f, 0f), SkWeightKey(1f, 1f), SkWeightKey(1.5f, 0f)))
    private val clip = SkClip(name = "c", duration = 2f, ikCurves = listOf(rise))

    @Test
    fun LinearCurve_InterpolatesAndHoldsItsEnds() {
        assertEquals(0f, rise.sample(0f), 1e-5f, "before the first key: its value")
        assertEquals(0.5f, rise.sample(0.75f), 1e-5f)
        assertEquals(1f, rise.sample(1f), 1e-5f)
        assertEquals(0.5f, rise.sample(1.25f), 1e-5f)
        assertEquals(0f, rise.sample(2f), 1e-5f, "after the last key: its value")
        assertEquals(1f, SkIkCurve("x").sample(0.3f), "no keys: no change")
    }

    @Test
    fun SmoothCurve_EasesInAndOut() {
        val smooth = rise.copy(smooth = true)
        assertEquals(0.5f, smooth.sample(0.75f), 1e-4f, "symmetric halfway")
        assertEquals(0.15625f, smooth.sample(0.625f), 1e-4f, "smoothstep(0.25)")
        assertTrue(smooth.sample(0.55f) < rise.sample(0.55f), "slower start than linear")
    }

    @Test
    fun Format_RoundTripsCurves_AndReadsClipsWithoutThem() {
        assertEquals(clip, SkAnimFormat.decode(SkAnimFormat.encode(clip)))
        val old = """{"version":1,"name":"old","duration":1.0}"""
        assertEquals(emptyList<SkIkCurve>(), SkAnimFormat.decode(old).ikCurves)
    }

    @Test
    fun Format_RejectsBadCurves() {
        fun bad(vararg curves: SkIkCurve) = assertThrows<IllegalArgumentException> { SkAnimFormat.validate(clip.copy(ikCurves = curves.toList())) }
        bad(SkIkCurve(" "))
        bad(rise, rise.copy())
        bad(SkIkCurve("a", keys = listOf(SkWeightKey(0f, 1.5f))))
        bad(SkIkCurve("a", keys = listOf(SkWeightKey(0.5f, 0f), SkWeightKey(0.5f, 1f))))
        bad(SkIkCurve("a", keys = listOf(SkWeightKey(-0.1f, 0f))))
    }

    @Test
    fun RuntimeClip_CarriesCurves_AndWrapsTimeLikeThePose() {
        val animation = SkAnimFormat.toAnimation(clip, "c.skanim")
        assertEquals(setOf("Left foot"), animation.ikWeights.keys)
        assertEquals(1f, animation.ikWeight("Left foot", 1f).orFail(), 1e-5f)
        assertEquals(1f, animation.ikWeight("Left foot", 3f).orFail(), 1e-5f, "3 s wraps to 1 s in a 2 s clip")
        assertNull(animation.ikWeight("Right foot", 1f))
        assertTrue(SkAnimFormat.toAnimation(clip.copy(ikCurves = listOf(SkIkCurve("empty"))), "c").ikWeights.isEmpty(), "a curve without keys does nothing")
        assertTrue(Animation("a", emptyList(), 1f, "a").ikWeights.isEmpty())
    }

    @Test
    fun AddCurve_StartsWithAFullWeightKey_AndIgnoresBlankOrTakenNames() {
        val added = IkCurveEditing.addCurve(clip, " Look ", 0.4f)
        assertEquals(SkIkCurve("Look", keys = listOf(SkWeightKey(0.4f, 1f))), added.ikCurve("Look"))
        assertSame(clip, IkCurveEditing.addCurve(clip, "Left foot"))
        assertSame(clip, IkCurveEditing.addCurve(clip, "  "))
        assertNull(IkCurveEditing.removeCurve(added, "Look").ikCurve("Look"))
    }

    @Test
    fun RenameAndSmooth() {
        assertEquals(rise.copy(chain = "Right foot"), IkCurveEditing.renameCurve(clip, "Left foot", "Right foot").ikCurve("Right foot"))
        val two = IkCurveEditing.addCurve(clip, "Look")
        assertSame(two, IkCurveEditing.renameCurve(two, "Look", "Left foot"), "name taken")
        assertTrue(IkCurveEditing.setSmooth(clip, "Left foot", true).ikCurve("Left foot").orFail().smooth)
    }

    @Test
    fun Keys_SetReplacesAtTheSameTime_MoveAndRemove() {
        val set = IkCurveEditing.setKey(clip, "Left foot", 1f, 0.4f)
        assertEquals(
            listOf(0.5f to 0f, 1f to 0.4f, 1.5f to 0f),
            set.ikCurve("Left foot").orFail().keys.map { it.time to it.weight },
        )
        val clamped = IkCurveEditing.setKey(clip, "Left foot", 9f, 2f).ikCurve("Left foot").orFail().keys.last()
        assertEquals(SkWeightKey(2f, 1f), clamped, "time and weight clamped")
        val moved = IkCurveEditing.moveKey(clip, "Left foot", 1f, 1.2f, 0.8f).ikCurve("Left foot").orFail().keys
        assertEquals(listOf(0.5f to 0f, 1.2f to 0.8f, 1.5f to 0f), moved.map { it.time to it.weight })
        assertSame(clip, IkCurveEditing.moveKey(clip, "Left foot", 0.7f, 1f, 1f), "no key at 0.7")
        assertEquals(2, IkCurveEditing.removeKey(clip, "Left foot", 1f).ikCurve("Left foot").orFail().keys.size)
    }

    @Test
    fun ClipRetimeTrimAndCut_MoveCurveKeysWithTheClip() {
        val retimed = ClipEditing.retimeClip(clip, 4f).ikCurve("Left foot").orFail().keys.map { it.time }
        assertEquals(listOf(1f, 2f, 3f), retimed)
        assertEquals(
            listOf(0.5f, 1f),
            ClipEditing.setDuration(clip, 1.2f).ikCurve("Left foot").orFail().keys.map { it.time },
        )
        val trimmed = ClipEditing.trim(clip, 0.75f, 1.25f).ikCurve("Left foot").orFail()
        assertEquals(listOf(0f to 0.5f, 0.25f to 1f, 0.5f to 0.5f), trimmed.keys.map { it.time to it.weight }, "cut points keep the weight played there")
    }
}
