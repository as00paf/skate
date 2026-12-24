package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class WriteTextFileCommandTest {

    private val dir: File = createTempDirectory("edt198write").toFile()

    @AfterEach
    fun cleanup() {
        dir.deleteRecursively()
    }

    @Test
    fun NewFile_IsDeletedOnUndo_AndAfterChangeRunsOnEachChange() {
        val file = File(dir, "sub/m.skmat")
        var reloads = 0
        val command = SaveMaterialFileCommand(file, "{}") { reloads++ }

        command.execute()
        assertTrue(command.wasSuccessful())
        assertEquals("{}", file.readText())
        command.undo()
        assertFalse(file.exists())
        assertEquals(2, reloads)
        assertEquals("m.skmat", command.getTargetName())
    }

    @Test
    fun FailedWrite_ReportsThePath_AndUndoLeavesTheFileAlone() {
        val blocker = File(dir, "blocker").apply { writeText("x") }
        var reloads = 0
        val command = SaveMaterialFileCommand(File(blocker, "m.skmat"), "{}") { reloads++ }

        command.execute()
        command.undo()

        assertFalse(command.wasSuccessful())
        assertTrue(command.getFailureReason().orFail().contains("m.skmat"))
        assertEquals("x", blocker.readText())
        assertEquals(0, reloads)
    }

    @Test
    fun ImportSettings_WithoutAProject_AreRefusedWithAReason() {
        val texture = File(dir, "t.png").apply { writeBytes(byteArrayOf(1)) }
        var reimported = false
        val command = SaveTextureImportSettingsCommand(texture, TextureImportSettings(), null) { reimported = true; true }

        command.execute()

        assertFalse(command.wasSuccessful())
        assertEquals("${texture.absolutePath}: no project is open", command.getFailureReason())
        assertFalse(AssetMeta.sidecarOf(texture).exists())
        assertFalse(reimported)
        assertEquals("t.png", command.getTargetName())
    }
}
