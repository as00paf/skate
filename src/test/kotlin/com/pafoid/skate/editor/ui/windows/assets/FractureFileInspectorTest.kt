package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** PHY-29f: the `.skfracture` file inspector edits anchored and persistent flags and saves undoably. */
class FractureFileInspectorTest {
    @TempDir
    lateinit var dir: File

    private val hull = listOf(-0.1f, 0.1f).flatMap { x -> listOf(-0.1f, 0.1f).flatMap { y -> listOf(-0.1f, 0.1f).map { z -> Vector3f(x, y, z) } } }
    private val data = FractureData(
        model = "fence.glb",
        pieces = listOf(FracturePiece("post_anchor", 0, hull, Vector3f(), 1f, anchored = true), FracturePiece("plank", 1, hull, Vector3f(), 1f)),
    )

    private fun file() = File(dir, "fence.skfracture").apply { writeText(FractureFormat.encode(data)) }

    @Test
    fun Draft_PersistentAndAnchoredExcludeEachOther_RevertRestores() {
        val draft = FractureFileDraft()
        draft.show(file(), FractureFormat.encode(data))

        draft.setPersistent(0, true)
        assertTrue(draft.data.pieces[0].persistent)
        assertFalse(draft.data.pieces[0].anchored)
        draft.setAnchored(0, true)
        assertFalse(draft.data.pieces[0].persistent)
        draft.setAnchored(1, true)
        assertTrue(draft.dirty)
        draft.revert()
        assertEquals(data, draft.data)
        assertFalse(draft.dirty)
    }

    @Test
    fun Draft_UnreadableFile_ReportsTheError() {
        val draft = FractureFileDraft()

        draft.show(File(dir, "bad.skfracture"), "{ not json")

        assertNotNull(draft.error)
        assertTrue(FractureFileDraft.handles(File("a/Fence.SKFRACTURE")))
        assertFalse(FractureFileDraft.handles(File("a/fence.glb")))
    }

    @Test
    fun Apply_WritesTheFile_AndUndoPutsItBack() {
        val commands = mutableListOf<Command>()
        val inspector = FractureFileInspector(mockk<StringManager>(relaxed = true)) { it.execute(); commands += it }
        val file = file()
        val before = file.readText()
        inspector.refresh(file)

        inspector.draft.setPersistent(1, true)
        assertTrue(inspector.apply(file))

        assertTrue(FractureFormat.decode(file.readText()).pieces[1].persistent)
        assertFalse(inspector.draft.dirty)
        commands.single().undo()
        assertEquals(before, file.readText())
    }

    @Test
    fun View_FitsEveryPointInTheBox() {
        val points = hull.map { Vector3f(it).mul(5f).add(3f, 1f, 0f) }

        val screen = FractureView.project(points, yaw = 0.7f, pitch = 0.45f, w = 200f, h = 100f)

        for (i in points.indices) {
            assertTrue(screen[i * 2] in 7.99f..192.01f, "x ${screen[i * 2]}")
            assertTrue(screen[i * 2 + 1] in 7.99f..92.01f, "y ${screen[i * 2 + 1]}")
        }
    }

    @Test
    fun ChangedOnDisk_WhileEditing_KeepsTheEdits_AndRevertLoadsTheNewVersion() {
        val inspector = FractureFileInspector(mockk<StringManager>(relaxed = true))
        val file = file()
        inspector.refresh(file)
        inspector.draft.setPersistent(1, true)

        // A re-bake rewrites the file while the plank is ticked: the edit stays, and the inspector says so.
        val rebaked = data.copy(pieces = data.pieces + FracturePiece("rail", 2, hull, Vector3f(), 1f))
        file.writeText(FractureFormat.encode(rebaked))
        file.setLastModified(file.lastModified() + 5_000)
        inspector.refresh(file)
        assertTrue(inspector.draft.data.pieces[1].persistent)
        assertTrue(inspector.changedOnDisk(file))

        // Revert shows the file as it is now, not the copy read before the re-bake.
        inspector.draft.revert()
        inspector.refresh(file)
        assertEquals(rebaked, inspector.draft.data)
        assertFalse(inspector.changedOnDisk(file))
    }
}
