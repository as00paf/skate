package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.animation.WarpWindow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** ANI-47: warp windows in `.skanim` clips: the file format, the runtime clip and the pure edits. */
class WarpWindowsTest {
    private val land = SkWarpWindow("land", 0.5f, 1.5f, vertical = true)
    private val clip = SkClip(name = "vault", duration = 2f, warpWindows = listOf(land))

    @Test
    fun Format_RoundTrips_AndReadsClipsWithoutWindows() {
        assertEquals(clip, SkAnimFormat.decode(SkAnimFormat.encode(clip)))
        assertEquals(emptyList<SkWarpWindow>(), SkAnimFormat.decode("""{"version":1,"name":"old","duration":1.0}""").warpWindows)
    }

    @Test
    fun Format_RejectsBadWindows() {
        fun bad(vararg w: SkWarpWindow) = assertThrows<IllegalArgumentException> { SkAnimFormat.validate(clip.copy(warpWindows = w.toList())) }
        bad(SkWarpWindow(" ", 0f, 1f))
        bad(land, land.copy(start = 0f))
        bad(SkWarpWindow("a", 1f, 1f))
        bad(SkWarpWindow("a", -0.1f, 1f))
        bad(SkWarpWindow("a", 1f, 2.5f))
    }

    @Test
    fun RuntimeClip_CarriesTheWindows() {
        assertEquals(listOf(WarpWindow("land", 0.5f, 1.5f, vertical = true)), SkAnimFormat.toAnimation(clip, "v.skanim").warpWindows)
    }

    @Test
    fun Add_OrdersAndClamps_IgnoresBlankOrTakenNames_FindsFreeNames() {
        val added = WarpEditing.add(clip, " plant ", 0.4f, -1f)
        assertEquals(listOf("plant", "land"), added.warpWindows.map { it.name }, "sorted by start")
        assertEquals(SkWarpWindow("plant", 0f, 0.4f), added.warpWindow("plant"))
        assertSame(clip, WarpEditing.add(clip, "land", 0f, 1f))
        assertSame(clip, WarpEditing.add(clip, " ", 0f, 1f))
        assertEquals("land 2", WarpEditing.freeName(clip, "land"))
        assertEquals("warp", WarpEditing.freeName(clip))
        val tiny = WarpEditing.add(clip, "t", 2f, 2f).warpWindow("t")!!
        assertEquals(2f, tiny.end, 1e-6f, "a click makes the shortest window, inside the clip")
    }

    @Test
    fun RenameRangeAxesRemove() {
        assertEquals(land.copy(name = "drop"), WarpEditing.rename(clip, "land", "drop").warpWindow("drop"))
        val two = WarpEditing.add(clip, "x", 0f, 0.2f)
        assertSame(two, WarpEditing.rename(two, "x", "land"), "name taken")
        assertEquals(land.copy(start = 0.2f, end = 0.9f), WarpEditing.setRange(clip, "land", 0.9f, 0.2f).warpWindow("land"))
        assertEquals(land.copy(horizontal = false, vertical = true, yaw = false), WarpEditing.setAxes(clip, "land", false, true, false).warpWindow("land"))
        assertNull(WarpEditing.remove(clip, "land").warpWindow("land"))
    }

    @Test
    fun ClipRetimeTrimAndCut_MoveTheWindowsWithTheClip() {
        assertEquals(land.copy(start = 1f, end = 3f), ClipEditing.retimeClip(clip, 4f).warpWindow("land"))
        assertEquals(land.copy(end = 1.2f), ClipEditing.setDuration(clip, 1.2f).warpWindow("land"))
        assertNull(ClipEditing.setDuration(clip, 0.4f).warpWindow("land"), "starts after the new end")
        assertEquals(land.copy(start = 0f, end = 0.75f), ClipEditing.trim(clip, 0.75f, 1.75f).warpWindow("land"))
    }
}
