package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.OpFailure
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ProjectSaveTest {
    private val dir: File = Files.createTempDirectory("skate-save-test").toFile()
    private val root = File(dir, "project").apply { mkdirs() }
    private val copy = File(dir, "copy").apply { mkdirs() }

    @AfterTest
    fun cleanup() {
        dir.deleteRecursively()
    }

    private fun write(base: File, path: String, text: String) =
        File(base, path).apply { parentFile.mkdirs() }.writeText(text)

    private fun files(): Map<String, String> = root.walkTopDown().filter { it.isFile }
        .associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }

    private fun before() = files().keys.associateWith { checkNotNull(FileStamp.of(File(root, it))) }

    @Test
    fun Save_ThatFailsPartway_PutsEverythingBack() {
        write(root, "Scenes/Main.scene", "main")
        write(root, "Assets/old.txt", "old")
        write(root, "blocker", "a file where the batch has a folder")
        val saved = files()
        write(copy, "Assets/new/a.txt", "a")
        write(copy, "Scenes/Main.scene", "changed")
        write(copy, "blocker/b.txt", "b")
        val changes = ProjectChanges(
            written = listOf("Assets/new/a.txt", "Scenes/Main.scene", "blocker/b.txt"),
            deleted = listOf("Assets/old.txt"),
        )
        val failure = assertFailsWith<OpFailure> { ProjectSave(copy, root, before()).run(changes) }
        assertContains(failure.message.orEmpty(), "nothing was saved")
        assertEquals(saved, files())
        assertEquals(false, File(root, "Assets/new").exists())
    }

    @Test
    fun Save_RenamesAFileWhoseNameOnlyChangesCase() {
        write(root, "Assets/tree.txt", "tree")
        write(copy, "Assets/Tree.txt", "tree")
        val changes = ProjectChanges(written = listOf("Assets/Tree.txt"), deleted = listOf("Assets/tree.txt"))
        ProjectSave(copy, root, before()).run(changes)
        assertEquals(mapOf("Assets/Tree.txt" to "tree"), files())
    }

    @Test
    fun Save_ReplacesAReadOnlyBuild() {
        write(root, "Builds/Game.exe", "old")
        write(copy, "Builds/Game.exe", "new game")
        File(root, "Builds/Game.exe").setReadOnly()
        ProjectSave(copy, root, before()) { it.startsWith("Builds") }
            .run(ProjectChanges(written = listOf("Builds/Game.exe"), deleted = emptyList()))
        assertEquals(mapOf("Builds/Game.exe" to "new game"), files())
    }

    @Test
    fun Interruption_WhileSaving_IsReportedByTheNextBatch() {
        val stopped = ".skate/cache/batch-${Long.MAX_VALUE}-1"
        write(root, "$stopped/new/Scenes/Main.scene", "not started")
        ProjectSave.refuseAfterInterruption(root)
        assertEquals(emptyMap(), files())

        write(root, "$stopped/old/Scenes/Main.scene", "replaced")
        val failure = assertFailsWith<OpFailure> { ProjectSave.refuseAfterInterruption(root) }
        assertContains(failure.message.orEmpty(), File(root, stopped).path)
        assertEquals("replaced", File(root, "$stopped/old/Scenes/Main.scene").readText())
    }
}
