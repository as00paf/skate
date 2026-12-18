package com.pafoid.skate.engine.render.rhi.glcommon

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UniformCacheTest {
    private val located = ArrayList<String>()
    private val cache = UniformCache { name -> located += name; if (name == "uMissing") -1 else located.size }

    @Test
    fun Slot_ResolvesEachNameOnce() {
        val a = cache.slot("uA")
        cache.slot("uA")
        cache.slot("uB")
        assertEquals(listOf("uA", "uB"), located)
        assertEquals(1, a.location)
    }

    @Test
    fun Vector_UploadsOnlyChangedValues() {
        val s = cache.slot("uColor")
        assertTrue(cache.changed(s, 3, 1f, 2f, 3f))
        assertFalse(cache.changed(s, 3, 1f, 2f, 3f))
        assertTrue(cache.changed(s, 3, 1f, 2f, 4f))
        assertTrue(cache.changed(s, 4, 1f, 2f, 4f, 0f), "a different component count is a different value")
    }

    @Test
    fun Float_ComparesBitsSoNegativeZeroIsUploaded() {
        val s = cache.slot("uBias")
        assertTrue(cache.changed(s, 1, 0f))
        assertTrue(cache.changed(s, 1, -0f))
        assertFalse(cache.changed(s, 1, -0f))
        assertTrue(cache.changed(s, 1, Float.NaN))
        assertFalse(cache.changed(s, 1, Float.NaN))
    }

    @Test
    fun IntAndFloatOfTheSameBits_AreDifferentValues() {
        val s = cache.slot("uFlag")
        assertTrue(cache.changed(s, 1, Float.fromBits(1)))
        assertTrue(cache.changed(s, 1))
        assertFalse(cache.changed(s, 1))
    }

    @Test
    fun Arrays_DetectAChangeInAnyElement() {
        val s = cache.slot("uMatrix")
        val m = FloatArray(16) { it.toFloat() }
        assertTrue(cache.changed(s, m))
        assertFalse(cache.changed(s, m.copyOf()))
        m[15] = 99f
        assertTrue(cache.changed(s, m))

        val t = cache.slot("uTextures")
        assertTrue(cache.changed(t, intArrayOf(0, 1, 2)))
        assertFalse(cache.changed(t, intArrayOf(0, 1, 2)))
        assertTrue(cache.changed(t, intArrayOf(0, 1)))
    }

    @Test
    fun MissingUniform_NeverNeedsAnUpload() {
        val s = cache.slot("uMissing")
        assertFalse(cache.changed(s, 1, 1f))
        assertFalse(cache.changed(s, 7))
        assertFalse(cache.changed(s, FloatArray(16)))
        assertFalse(cache.changed(s, intArrayOf(1)))
    }

    private val program = HashMap<String, Int>()
    private val relinked = UniformCache { name -> program[name] ?: -1 }

    private fun replayed(): Map<Int, String> {
        val out = LinkedHashMap<Int, String>()
        relinked.relocate { slot, v ->
            val values = if (v.isFloat) (0 until v.count).map { Float.fromBits(v.bits[it]) } else (0 until v.count).map { v.bits[it] }
            out[slot.location] = values.joinToString(",")
        }
        return out
    }

    @Test
    fun Relocate_FindsTheNewLocations_AndReplaysTheLastValues() {
        program += mapOf("uColor" to 1, "uUnit" to 2, "uModel" to 3, "uUnits" to 4)
        val color = relinked.slot("uColor").also { relinked.changed(it, 3, 1f, 2f, 3f) }
        relinked.changed(relinked.slot("uUnit"), 5)
        relinked.changed(relinked.slot("uModel"), FloatArray(16) { it.toFloat() })
        relinked.changed(relinked.slot("uUnits"), intArrayOf(7, 8))
        program.replaceAll { _, location -> location + 10 }
        val replay = replayed()
        assertEquals(mapOf(11 to "1.0,2.0,3.0", 12 to "5", 13 to (0 until 16).joinToString(",") { "$it.0" }, 14 to "7,8"), replay)
        assertEquals(11, color.location)
        assertFalse(relinked.changed(color, 3, 1f, 2f, 3f), "the replayed value is still the cached one")
    }

    @Test
    fun Relocate_SkipsUniformsTheNewProgramLacks_AndSlotsNeverSet() {
        program += mapOf("uGone" to 1, "uUnset" to 2)
        relinked.changed(relinked.slot("uGone"), 1, 4f)
        relinked.slot("uUnset")
        program.remove("uGone")
        assertEquals(emptyMap<Int, String>(), replayed())
        assertEquals(-1, relinked.slot("uGone").location)
    }

    @Test
    fun Relocate_ReplaysAValueSetWhileTheUniformHadNoLocation() {
        val unit = relinked.slot("uShadowMap")
        assertFalse(relinked.changed(unit, 3), "no upload without a location")
        program["uShadowMap"] = 6
        assertEquals(mapOf(6 to "3"), replayed())
    }
}
