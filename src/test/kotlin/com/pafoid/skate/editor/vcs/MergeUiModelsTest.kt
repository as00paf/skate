package com.pafoid.skate.editor.vcs

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** EDT-83 slice 3: the pure parts of the merge UI: the confirmation's text, the locked Commit selection, strings. */
class MergeUiModelsTest {
    private fun preview(incoming: Int = 2, files: Int = 3, conflicts: Int = 0, fastForward: Boolean = false) =
        MergePreview("feature", incoming, (1..files).map { "f$it" }, (1..conflicts).map { "c$it" }, fastForward)

    @Test
    fun theConfirmation_SaysWhatTheMergeWillDo() {
        MergeConfirmModel.summary(preview(incoming = 0, files = 0), "main").let {
            assertFalse(it.canMerge, "nothing to merge: Close only")
            assertEquals(listOf(MergeConfirmModel.Line("vcs.merge.up_to_date", listOf("main", "feature"))), it.lines)
        }
        MergeConfirmModel.summary(preview(fastForward = true), "main").let {
            assertTrue(it.canMerge)
            assertEquals(listOf("vcs.merge.fast_forward", "vcs.merge.summary"), it.lines.map { l -> l.key })
        }
        MergeConfirmModel.summary(preview(), "main").let {
            assertEquals(listOf("vcs.merge.summary", "vcs.merge.no_conflicts"), it.lines.map { l -> l.key })
            assertEquals(listOf<Any>(2, "feature", 3), it.lines[0].args)
            assertTrue(it.conflicts.isEmpty())
        }
        MergeConfirmModel.summary(preview(conflicts = 13), "main").let {
            assertEquals(MergeConfirmModel.Line("vcs.merge.conflicts", listOf(13)), it.lines[1])
            assertEquals(MergeConfirmModel.MAX_LISTED, it.conflicts.size)
            assertEquals(3, it.moreConflicts)
            assertTrue(it.canMerge)
        }
    }

    private fun entry(path: String, kind: ChangeKind = ChangeKind.MODIFIED) = VcsStatusModel.entries(listOf(FileChange(path, kind))).single()

    @Test
    fun duringAMerge_EveryMergedFileIsCommitted_AndTheTicksAreLocked() {
        val a = entry("Scripts/a.kts")
        val b = entry("Scripts/b.kts")
        val sel = ChangeSelection()
        sel.sync(listOf(a, b))
        sel.toggle(b.path)
        assertEquals(listOf("Scripts/a.kts"), sel.paths(listOf(a, b)))

        sel.locked = true
        assertEquals(listOf("Scripts/a.kts", "Scripts/b.kts"), sel.paths(listOf(a, b)), "R6: what Git will commit")
        assertTrue(sel.isSelected(b.path))
        assertTrue(sel.allSelected(listOf(a, b)))
        sel.toggle(a.path)
        sel.toggleAll(listOf(a, b))
        assertEquals(listOf("Scripts/a.kts", "Scripts/b.kts"), sel.paths(listOf(a, b)), "ticks cannot change")

        sel.locked = false
        assertEquals(listOf("Scripts/a.kts"), sel.paths(listOf(a, b)), "the user's own ticks come back")
    }

    @Test
    fun theMergeMessage_LeavesOutGitsComments() {
        val prepared = "Merge branch 'feature' into main\n\n# Conflicts:\n#\tScenes/A.scene\n"
        assertEquals("Merge branch 'feature' into main", VcsStatusModel.mergeCommitMessage(prepared))
        assertEquals("Merge origin/main into main", VcsStatusModel.mergeCommitMessage("Merge origin/main into main\n"))
    }

    @Test
    fun stringsExistInEnglishAndFrench() {
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        val keys = listOf(
            "vcs.popup.merge_into", "vcs.popup.merge_into.tooltip", "vcs.popup.merging", "vcs.popup.abort_merge", "vcs.popup.abort_merge.tooltip",
            "vcs.merge.title", "vcs.merge.heading", "vcs.merge.checking", "vcs.merge.up_to_date", "vcs.merge.fast_forward",
            "vcs.merge.summary", "vcs.merge.no_conflicts", "vcs.merge.conflicts", "vcs.merge.more", "vcs.merge.abort_hint",
            "vcs.merge.confirm", "vcs.merge.confirm.tooltip", "vcs.abort_merge.title", "vcs.abort_merge.message", "vcs.abort_merge.confirm",
            "vcs.commit.merge_banner", "vcs.commit.merge_locked", "vcs.conflicts.merging", "vcs.button.merging", "vcs.button.merging.tooltip",
            "vcs.toast.merge_up_to_date", "vcs.toast.merge_fast_forward", "vcs.toast.merged", "vcs.toast.merge_conflicts", "vcs.toast.merge_aborted",
            "vcs.error.merge_in_progress", "vcs.error.uncommitted_changes_merge", "vcs.error.merge_blocked", "vcs.error.merge_self",
            "vcs.error.not_merging", "command.MergeBranchCommand", "command.AbortMergeCommand",
        )
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            keys.forEach { assertFalse(strings.getString(it).startsWith("!!"), "$locale $it") }
        }
    }
}
