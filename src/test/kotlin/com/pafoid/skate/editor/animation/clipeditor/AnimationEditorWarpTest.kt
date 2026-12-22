package com.pafoid.skate.editor.animation.clipeditor

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.animation.ClipEditCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkKey
import com.pafoid.skate.engine.animation.edit.SkTrack
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath.TRANSLATION
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AnimationEditorWarpTest {
    @TempDir lateinit var dir: File

    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val executed = ArrayList<Command>()
    private val skeleton = Skeleton(Bone(0, "Hips", Matrix4f().translation(0f, 1f, 0f)), 1)

    private val walk = SkClip(
        name = "walk", fps = 10f, duration = 2f,
        tracks = listOf(SkTrack("Hips", TRANSLATION, keys = listOf(SkKey(0f, listOf(0f, 0f, 0f)), SkKey(1f, listOf(2f, 0f, 0f)), SkKey(2f, listOf(2f, 0f, 0f))))),
    )

    private fun opened(clip: SkClip = walk) = AnimationEditorController(
        execute = { executed += it; undo.executeCommand(it) },
        rigFor = { skeleton },
        loadAnimationFile = { error("no") },
    ).also { c -> assertTrue(c.open(File(dir, "${clip.name}.skanim").apply { writeText(SkAnimFormat.encode(clip)) }), c.error) }

    private fun frames(w: SkWarpWindow?) = w?.copy(start = Math.round(w.start * 10f) / 10f, end = Math.round(w.end * 10f) / 10f)

    private fun actions() = executed.map { (it as ClipEditCommand).action }

    @Test
    fun AddRenameAxesRemove_EachUndoable() {
        val c = opened()
        c.seek(0.2f)
        c.addWarpWindow()
        assertEquals(
            SkWarpWindow("warp", 0.2f, 0.7f),
            frames(c.clip.orFail().warpWindow("warp")),
            "from the playhead, a quarter of the clip",
        )
        assertEquals("warp", c.selectedWarp)
        c.renameWarpWindow("warp", " land ")
        assertEquals("land", c.selectedWarp)
        c.setWarpAxes("land", horizontal = true, vertical = true, yaw = false)
        c.setWarpRange("land", 0.83f, 0.31f)
        assertEquals(SkWarpWindow("land", 0.3f, 0.8f, vertical = true, yaw = false), frames(c.selectedWarpWindow()), "ordered, snapped to frames")
        c.removeWarpWindow("land")
        assertNull(c.selectedWarp)
        assertEquals(listOf("add_warp", "rename_warp", "set_warp_axes", "set_warp_range", "remove_warp"), actions())

        undo.undo()
        assertNotNull(c.clip.orFail().warpWindow("land"))
        repeat(4) { undo.undo() }
        assertTrue(c.clip.orFail().warpWindows.isEmpty())
        undo.redo()
        assertNotNull(c.clip.orFail().warpWindow("warp"))
    }

    @Test
    fun DraggingOnTheRow_CreatesMovesAndResizes_OneStepEach() {
        val c = opened()
        c.beginWarpDrag(AnimationEditorController.WarpDragMode.CREATE, 0.5f)
        c.dragWarpTo(0.2f); c.dragWarpTo(0.11f)
        c.endDrag()
        assertEquals(
            SkWarpWindow("warp", 0.1f, 0.5f),
            frames(c.clip.orFail().warpWindow("warp")),
            "dragged backwards: ordered, snapped",
        )
        assertEquals("warp", c.selectedWarp)

        c.beginWarpDrag(AnimationEditorController.WarpDragMode.MOVE, 0.3f, "warp")
        c.dragWarpTo(0.6f); c.dragWarpTo(3f)
        c.endDrag()
        assertEquals(
            SkWarpWindow("warp", 1.6f, 2f),
            frames(c.clip.orFail().warpWindow("warp")),
            "moved, kept inside the clip",
        )

        c.beginWarpDrag(AnimationEditorController.WarpDragMode.START, 1.6f, "warp")
        c.dragWarpTo(5f)
        c.endDrag()
        assertTrue(
            c.clip.orFail().warpWindow("warp").orFail().let { it.end > it.start },
            "an end never crosses the other",
        )
        assertEquals(listOf("add_warp", "move_warp", "move_warp"), actions())

        c.beginWarpDrag(AnimationEditorController.WarpDragMode.CREATE, 0.5f)
        c.endDrag()
        assertEquals(3, executed.size, "a click on the row without a drag adds nothing")
        c.beginWarpDrag(AnimationEditorController.WarpDragMode.CREATE, 0.5f)
        c.dragWarpTo(0.9f)
        c.cancelDrag()
        assertEquals(1, c.clip.orFail().warpWindows.size, "Esc drops the new window")
        assertNull(c.selectedWarp)
    }

    @Test
    fun SelectingAKey_DropsTheWarpSelection_AndAStaleSelectionGoesAway() {
        val c = opened(walk.copy(warpWindows = listOf(SkWarpWindow("land", 0.2f, 0.8f))))
        c.selectWarp("land")
        c.selectKey(com.pafoid.skate.engine.animation.edit.KeyRef("Hips", TRANSLATION, 1f))
        assertNull(c.selectedWarp)
        c.selectWarp("land")
        c.removeWarpWindow("land")
        undo.undo()
        assertFalse(c.selectedWarp == "land" && c.clip.orFail().warpWindow("land") == null)
    }

    @Test
    fun RootPathPreview_TheWarpedPathLandsOnTheGhostTarget() {
        val c = opened(walk.copy(warpWindows = listOf(SkWarpWindow("land", 0.2f, 0.8f))))
        assertNull(c.warpPath(), "nothing selected, nothing drawn")
        c.selectWarp("land")
        c.warpPreviewOffset.set(0f, 0f, 0.3f)
        val path = c.warpPath().orFail()
        assertTrue(path.moves)
        val authoredEnd = MotionWarp.sample(path.authored, 0.8f).position
        assertEquals(1.6f, authoredEnd.x, 1e-3f, "the hips are 1.6 m along at 0.8 s")
        val target = path.target.orFail()
        assertEquals(0.3f, target.position.distance(authoredEnd), 1e-3f, "the ghost is the offset away from the authored landing")
        assertEquals(0f, MotionWarp.sample(path.warped, 0.8f).position.distance(target.position), 1e-3f)
        assertTrue(c.warpPath() === path, "cached while nothing changes")
        c.warpPreviewTurn = 30f
        assertFalse(c.warpPath() === path)
    }

    @Test
    fun RootPathPreview_AClipThatStaysPut_SaysSo() {
        val still = walk.copy(tracks = emptyList(), warpWindows = listOf(SkWarpWindow("land", 0.2f, 0.8f)))
        val c = opened(still)
        c.selectWarp("land")
        assertFalse(c.warpPath().orFail().moves)
    }
}
