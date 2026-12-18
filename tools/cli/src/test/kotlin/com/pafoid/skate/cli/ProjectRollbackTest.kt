package com.pafoid.skate.cli

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [ProjectRollback]: what a dry run or a failed batch puts back in the project folder. */
class ProjectRollbackTest {
    private val root: File = Files.createTempDirectory("skate-rollback-test").toFile()

    @AfterTest
    fun cleanup() {
        runCatching { root.deleteRecursively() }
    }

    private fun file(path: String, text: String) = File(root, path).apply { parentFile.mkdirs(); writeText(text) }

    @Test
    fun Restore_DeletesNewFilesAndFolders_AndPutsBackChangedAndDeletedOnes() {
        val scene = file("Scenes/Main.scene", "main")
        val removed = file("Assets/Materials/old.skmat", "old")
        val rollback = ProjectRollback.take(root)

        file("Scenes/New.scene", "new")
        file("Assets/Terrain/Deep/t.skterrain", "terrain")
        scene.writeText("changed, longer")
        removed.delete()

        val result = rollback.restore()
        assertEquals(listOf("Assets/Terrain/Deep/t.skterrain", "Scenes/New.scene"), result.deleted)
        assertEquals(listOf("Assets/Materials/old.skmat", "Scenes/Main.scene"), result.restored)
        assertEquals(emptyList(), result.notRestored)
        assertEquals("main", scene.readText())
        assertEquals("old", removed.readText())
        assertFalse(File(root, "Scenes/New.scene").exists())
        assertFalse(File(root, "Assets/Terrain").exists(), "folders the run made are removed")
    }

    @Test
    fun Restore_LeavesOutputsAlone_AndReportsMediaItDidNotCopy() {
        val model = file("Assets/Models/a.glb", "model")
        val rollback = ProjectRollback.take(root)

        file("Captures/shot.png", "png")
        file("Builds/game.bin", "bin")
        file(".skate/play/build/x", "x")
        model.writeText("rewritten model")

        val result = rollback.restore()
        assertTrue(result.deleted.isEmpty(), result.toString())
        assertEquals(listOf("Assets/Models/a.glb"), result.notRestored, "media is not copied: reported, not put back")
        val outputs = listOf("Captures/shot.png", "Builds/game.bin", ".skate/play/build/x")
        outputs.forEach { assertTrue(File(root, it).isFile, it) }
    }

    @Test
    fun Restore_OfAnUntouchedProject_DoesNothing() {
        file("Scenes/Main.scene", "main")
        assertTrue(ProjectRollback.take(root).restore().isEmpty)
    }
}
