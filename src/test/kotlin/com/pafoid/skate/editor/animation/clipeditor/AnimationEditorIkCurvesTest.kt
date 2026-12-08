package com.pafoid.skate.editor.animation.clipeditor

import com.pafoid.skate.editor.commands.animation.ClipEditCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.SkWeightKey
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** ANI-32: the Animation editor keys IK weight curves; every edit is one undo step and is saved in the `.skanim`. */
class AnimationEditorIkCurvesTest {
    @TempDir lateinit var dir: File

    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val actions = ArrayList<String>()
    private val clip = SkClip(name = "reach", fps = 10f, duration = 2f)

    private fun opened(c: SkClip = clip) = AnimationEditorController(
        execute = { cmd -> (cmd as? ClipEditCommand)?.let { actions += it.action }; undo.executeCommand(cmd) },
        rigFor = { null },
    ).also { assertTrue(it.open(File(dir, "reach.skanim").apply { writeText(SkAnimFormat.encode(c)) }), it.error) }

    private fun AnimationEditorController.weights(chain: String = "Left foot") = clip!!.ikCurve(chain)!!.keys.map { it.time to it.weight }

    @Test
    fun AddCurve_KeysFullWeightAtThePlayhead_ShowsIt_AndUndoes() {
        val c = opened()
        assertNull(c.shownIkCurve())
        assertTrue("Left foot" in c.ikChainSuggestions(), "preset chain names are offered")
        c.seek(0.5f)
        c.addIkCurve("Left foot")
        assertEquals(listOf(0.5f to 1f), c.weights())
        assertEquals("Left foot", c.shownIkCurve()!!.chain)
        assertEquals(0, c.selectedIkKey)
        assertFalse("Left foot" in c.ikChainSuggestions(), "a chain with a curve is not offered again")
        c.addIkCurve("Left foot")
        assertEquals(listOf("add_ik_curve"), actions, "a taken name adds nothing")
        undo.undo()
        assertNull(c.clip!!.ikCurve("Left foot"))
        c.refresh()
        assertNull(c.shownIkCurve())
    }

    @Test
    fun KeyAtPlayhead_UsesTheCurvesWeightThere_ThenEditsTheKey() {
        val c = opened(clip.copy(ikCurves = listOf(SkIkCurve("Left foot", keys = listOf(SkWeightKey(0f, 0f), SkWeightKey(2f, 1f))))))
        c.seek(1f)
        c.keyIkWeight("Left foot")
        assertEquals(listOf(0f to 0f, 1f to 0.5f, 2f to 1f), c.weights(), "the new key does not change the curve")
        assertEquals(1, c.selectedIkKey)
        c.setIkKey("Left foot", 1f, 1.04f, 0.9f)
        assertEquals(1f to 0.9f, c.weights()[1], "time snapped to the 10 fps grid, weight set")
        c.keyIkWeight("Left foot", 0.2f)
        assertEquals(1f to 0.2f, c.weights()[1], "explicit weight replaces the key at the playhead")
        c.deleteIkKey("Left foot", 1f)
        assertEquals(listOf(0f to 0f, 2f to 1f), c.weights())
        assertNull(c.selectedIkKey)
        assertEquals(listOf("key_ik_weight", "set_ik_key", "key_ik_weight", "delete_ik_key"), actions)
    }

    @Test
    fun DraggingAKey_IsOneUndoStep_AndEscapeCancels() {
        val c = opened(clip.copy(ikCurves = listOf(SkIkCurve("Left foot", keys = listOf(SkWeightKey(0.5f, 0f), SkWeightKey(1f, 1f))))))
        c.beginIkKeyDrag("Left foot", 1f)
        assertTrue(c.dragging)
        c.dragIkKeyTo(1.2f, 0.7f)
        c.dragIkKeyTo(1.52f, 0.6f)
        assertEquals(listOf(0.5f to 0f, 1.5f to 0.6f), c.weights())
        c.endDrag()
        assertEquals(listOf("move_ik_key"), actions)
        assertEquals(1, c.selectedIkKey)
        undo.undo()
        assertEquals(listOf(0.5f to 0f, 1f to 1f), c.weights())

        c.beginIkKeyDrag("Left foot", 0.5f)
        c.dragIkKeyTo(0.8f, 1f)
        c.cancelDrag()
        assertEquals(listOf(0.5f to 0f, 1f to 1f), c.weights())
        assertEquals(1, actions.size, "a cancelled drag leaves no undo step")
        c.beginIkKeyDrag("Left foot", 0.7f)
        assertFalse(c.dragging, "no key there")
    }

    @Test
    fun RenameSmoothRemove_AndSave() {
        val c = opened()
        c.addIkCurve("Left foot")
        c.addIkCurve("Look")
        assertEquals("Look", c.shownIkCurve()!!.chain)
        c.renameIkCurve("Look", "Left foot")
        assertEquals("Look", c.shownIkCurve()!!.chain, "name taken: no rename")
        c.renameIkCurve("Look", "Head look")
        c.setIkCurveSmooth("Head look", true)
        assertTrue(c.shownIkCurve()!!.smooth)
        c.removeIkCurve("Left foot")
        c.save()
        val saved = SkAnimFormat.decode(File(dir, "reach.skanim").readText())
        assertEquals(listOf("Head look"), saved.ikCurves.map { it.chain })
        assertTrue(saved.ikCurves.single().smooth)
        assertEquals(listOf("add_ik_curve", "add_ik_curve", "rename_ik_curve", "set_ik_smooth", "remove_ik_curve"), actions)
    }

    /** EDT-143: the rename popup greys Rename for a name that would rename nothing (it used to do nothing on click). */
    @Test
    fun CanRename_OnlyToAFreeNewName() {
        val c = opened()
        assertFalse(c.canRenameIkCurve("Look", "Head"), "no clip curve to rename")
        c.addIkCurve("Left foot")
        c.addIkCurve("Look")

        assertTrue(c.canRenameIkCurve("Look", " Head look "))
        assertFalse(c.canRenameIkCurve("Look", "   "), "blank")
        assertFalse(c.canRenameIkCurve("Look", "Look"), "unchanged")
        assertFalse(c.canRenameIkCurve("Look", "Left foot"), "taken by another curve")
        assertFalse(c.canRenameIkCurve("Missing", "Head"), "no such curve")
    }

    @Test
    fun RetimingTheClip_StretchesItsCurves() {
        val c = opened(clip.copy(ikCurves = listOf(SkIkCurve("Left foot", keys = listOf(SkWeightKey(1f, 1f))))))
        c.retimeClip(4f)
        assertEquals(listOf(2f to 1f), c.weights())
    }

    @Test
    fun WeightGraph_MapsZeroToTheBottomAndOneToTheTop() {
        val g = IkWeightGraph(top = 100f, height = 220f)
        assertEquals(310f, g.weightToY(0f), 1e-4f)
        assertEquals(110f, g.weightToY(1f), 1e-4f)
        assertEquals(0.5f, g.yToWeight(210f), 1e-4f)
        assertEquals(1f, g.yToWeight(0f), "clamped above")
        assertEquals(0f, g.yToWeight(999f), "clamped below")
        assertEquals(0.25f, g.yToWeight(g.weightToY(0.2512f)), 1e-4f, "rounded to 0.01")
    }
}
