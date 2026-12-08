package com.pafoid.skate.editor.vcs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * EDT-83: Merge into current on real repositories. Each case of the design's work-loss table (R1-R10) that the service
 * guards: the preview changes nothing, a refused merge changes nothing, conflicts keep structured files loadable, and
 * Abort puts everything back as it was.
 */
class JGitMergeTest {
    @TempDir
    lateinit var dir: File

    private val author = VcsAuthor("Tester", "tester@example.com")
    private val vcs by lazy { JGitVcsService(dir) }

    private fun write(path: String, text: String) = File(dir, path).apply { parentFile.mkdirs(); writeText(text) }
    /** The file's text with LF line ends (checkout writes the platform's). */
    private fun read(path: String) = File(dir, path).readText().replace("\r\n", "\n")
    private fun commit(message: String, vararg paths: String) = vcs.commit(message, paths.toList(), author)

    private fun project() {
        write("Game.skateproject", "{}\n")
        write("Scenes/MainScene.scene", "{\n  \"x\": 1\n}\n")
        write("Scripts/spin.kts", "one\n")
        vcs.init(author, "Initial commit")
    }

    /** `feature` adds a texture and edits the script; `main` edits the scene ([conflicting]: both edit the scene). */
    private fun branches(conflicting: Boolean) {
        project()
        vcs.createBranch("feature")
        write("Assets/rail.png", "png")
        write("Scripts/spin.kts", "two\n")
        if (conflicting) write("Scenes/MainScene.scene", "{\n  \"x\": 3\n}\n")
        commit("feature work", "Assets/rail.png", "Scripts/spin.kts", "Scenes/MainScene.scene")
        vcs.checkout("main")
        write("Scenes/MainScene.scene", "{\n  \"x\": 2\n}\n")
        commit("main work", "Scenes/MainScene.scene")
    }

    /** Everything a merge could touch: HEAD, the status and every file's content. */
    private fun snapshot(): Triple<String?, List<FileChange>, Map<String, String>> = Triple(
        vcs.branches().head,
        vcs.status(),
        dir.walkTopDown().onEnter { it.name != ".git" }.filter { it.isFile }.associate { it.relativeTo(dir).invariantSeparatorsPath to it.readText() },
    )

    @Test
    fun aCleanMerge_IsPreviewed_ThenCommittedWithTwoParents() {
        branches(conflicting = false)
        val before = snapshot()
        val preview = vcs.mergePreview("feature")
        assertEquals(snapshot(), before, "the preview writes nothing")
        assertEquals(1, preview.incoming)
        assertEquals(listOf("Assets/rail.png", "Scripts/spin.kts"), preview.files)
        assertEquals(emptyList<String>(), preview.conflicts)
        assertFalse(preview.fastForward)
        assertFalse(preview.upToDate)

        assertEquals(MergeOutcome.MERGED, vcs.merge("feature", author))
        val top = vcs.log(1).single()
        assertEquals(2, top.parents.size)
        assertEquals("Merge branch 'feature' into main", top.message)
        assertEquals("Tester", top.author)
        assertEquals("two\n", read("Scripts/spin.kts"))
        assertEquals("{\n  \"x\": 2\n}\n", read("Scenes/MainScene.scene"))
        assertEquals(emptyList<FileChange>(), vcs.status())
        assertNull(vcs.mergeInProgress())
        assertEquals(MergeOutcome.UP_TO_DATE, vcs.merge("feature", author))
        assertTrue(vcs.mergePreview("feature").upToDate)
    }

    @Test
    fun aBranchAhead_FastForwards_WithoutAMergeCommit() {
        project()
        vcs.createBranch("feature")
        write("Scripts/spin.kts", "two\n")
        val tip = commit("feature work", "Scripts/spin.kts")
        vcs.checkout("main")
        val preview = vcs.mergePreview("feature")
        assertTrue(preview.fastForward)
        assertEquals(listOf("Scripts/spin.kts"), preview.files)
        assertEquals(MergeOutcome.FAST_FORWARD, vcs.merge("feature", author))
        assertEquals(tip, vcs.branches().head)
        assertEquals("main", vcs.branches().current)
    }

    @Test
    fun aConflictingMerge_IsPredicted_KeepsTheSceneLoadable_AndCanBeFinished() {
        branches(conflicting = true)
        val preview = vcs.mergePreview("feature")
        assertEquals(listOf("Scenes/MainScene.scene"), preview.conflicts)

        assertEquals(MergeOutcome.CONFLICTS, vcs.merge("feature", author))
        assertEquals(preview.conflicts, vcs.status().filter { it.kind == ChangeKind.CONFLICTING }.map { it.path }, "predicted = real")
        assertEquals("{\n  \"x\": 2\n}\n", read("Scenes/MainScene.scene"), "R4: our version on disk, no markers")
        assertEquals(VcsMerge("feature", "Merge branch 'feature' into main"), vcs.mergeInProgress()?.let { it.copy(message = it.message.lineSequence().first()) })
        assertEquals("two\n", read("Scripts/spin.kts"), "the clean part is merged")

        // R9: nothing else starts on top of it
        assertEquals("vcs.error.merge_in_progress", assertThrows<VcsException> { vcs.merge("feature", author) }.messageKey)
        assertEquals("vcs.error.merge_in_progress", assertThrows<VcsException> { vcs.pull(null, author) }.messageKey)

        vcs.resolve("Scenes/MainScene.scene", Resolution.THEIRS)
        vcs.commit(vcs.mergeInProgress()!!.message, listOf("Scenes/MainScene.scene"), author)
        assertEquals(2, vcs.log(1).single().parents.size)
        assertNull(vcs.mergeInProgress())
        assertEquals("{\n  \"x\": 3\n}\n", read("Scenes/MainScene.scene"))
    }

    @Test
    fun abort_PutsHeadStatusAndFilesBackAsBeforeTheMerge() {
        branches(conflicting = true)
        write("notes.txt", "my untracked notes\n")
        val before = snapshot()
        assertEquals(MergeOutcome.CONFLICTS, vcs.merge("feature", author))
        assertTrue(File(dir, "Assets/rail.png").isFile)
        vcs.resolve("Scenes/MainScene.scene", Resolution.THEIRS)

        vcs.abortMerge()
        assertEquals(before, snapshot(), "R5: same HEAD, status and files; untracked notes kept")
        assertNull(vcs.mergeInProgress())
        assertEquals("vcs.error.not_merging", assertThrows<VcsException> { vcs.abortMerge() }.messageKey)
    }

    @Test
    fun refusals_ChangeNothing() {
        branches(conflicting = false)
        // R1: uncommitted tracked changes
        write("Scripts/spin.kts", "local edit\n")
        val dirty = snapshot()
        assertEquals("vcs.error.uncommitted_changes_merge", assertThrows<VcsException> { vcs.merge("feature", author) }.messageKey)
        assertEquals(dirty, snapshot())
        vcs.discard(listOf("Scripts/spin.kts"))

        // R3: an untracked file where the other branch adds one
        write("Assets/rail.png", "my own rail")
        val blocked = assertThrows<VcsException> { vcs.merge("feature", author) }
        assertEquals("vcs.error.merge_blocked", blocked.messageKey)
        assertEquals("Assets/rail.png", blocked.args.single())
        assertEquals("my own rail", read("Assets/rail.png"))
        assertNull(vcs.mergeInProgress())
        File(dir, "Assets/rail.png").delete()

        assertEquals("vcs.error.merge_self", assertThrows<VcsException> { vcs.merge("main", author) }.messageKey)
        assertEquals("vcs.error.unknown_branch", assertThrows<VcsException> { vcs.merge("nope", author) }.messageKey)
        assertEquals("vcs.error.unknown_branch", assertThrows<VcsException> { vcs.mergePreview("nope") }.messageKey)

        // R10: detached HEAD
        org.eclipse.jgit.api.Git.open(dir).use { it.checkout().setName(vcs.log(1).single().id).call() }
        assertTrue(vcs.branches().detached)
        assertEquals("vcs.error.detached", assertThrows<VcsException> { vcs.merge("feature", author) }.messageKey)
    }

    @Test
    fun mergedName_ReadsBranchAndPullMessages() {
        assertEquals("feature/rails", JGitVcsService.mergedName("Merge branch 'feature/rails' into main\n\nConflicts:"))
        assertEquals("origin/main", JGitVcsService.mergedName("Merge origin/main into main"))
        assertEquals("origin/main", JGitVcsService.mergedName("Merge remote-tracking branch 'origin/main'"))
        assertNull(JGitVcsService.mergedName("Something else"))
    }
}
