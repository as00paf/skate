package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.destruction.FractureGenerator
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class FractureGeneratorModalTest {
    @TempDir
    lateinit var dir: File

    private val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
    private val published = mutableListOf<Pair<File, FractureGenerator.Settings>>()

    private fun box(name: String, open: Boolean = false): File = File(dir, "$name.obj").apply {
        writeText(
            "v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nv 0 0 1\nv 1 0 1\nv 1 1 1\nv 0 1 1\n" +
                "f 1 4 3 2\nf 5 6 7 8\nf 1 2 6 5\nf 2 3 7 6\nf 4 8 7 3\n" + (if (open) "" else "f 1 5 8 4\n"),
        )
    }

    @Test
    fun Generate_ClosedModel_GeneratesAndCloses() {
        val modal = FractureGeneratorModal(strings, { file, settings -> published += file to settings })
        val crate = box("crate")
        modal.show(crate)

        assertTrue(modal.generate())
        assertEquals(crate, published.single().first)
        assertFalse(modal.generate(), "once generated, a second click does nothing")
        assertEquals(1, published.size)
    }

    @Test
    fun Generate_ModelTheGeneratorRefuses_StaysOpenAndSaysWhy() {
        val modal = FractureGeneratorModal(strings, { file, settings -> published += file to settings })
        modal.show(box("bucket", open = true))
        assertNull(modal.shownSummary)

        assertFalse(modal.generate())
        assertTrue(published.isEmpty(), "nothing is saved")
        assertEquals(strings.getString("msg.fracture.generate_not_closed", "bucket.obj"), modal.shownSummary)
    }
}
