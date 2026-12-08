package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.VcsAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.VcsActionHandler
import com.pafoid.skate.editor.vcs.BranchPopupModel.Action
import com.pafoid.skate.engine.core.EventSystem
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * EDT-83 slice 2: Merge into current from the branch popup to Git and back: the popup's refusals, the session's merge
 * state and preview, and the handler's commands, toasts, reloads and refusals on a real repository.
 */
class MergeFlowTest {
    @TempDir
    lateinit var dir: File

    // --- Popup and button models (no Git) ---

    private val root = File("p")
    private val branches = VcsBranches("main", listOf("main", "feature"), head = "a1b2c3d4e5f6")
    private val commit = VcsCommit("a1b2c3d4e5f6", "first", "T", 0, emptyList())
    private val clean = VcsSession.State(root = root, isRepository = true, loaded = true, branches = branches, history = listOf(commit))
    private val merging = clean.copy(merging = VcsMerge("feature", "Merge branch 'feature' into main"))

    @Test
    fun mergeRefusals_FollowTheDesignTable() {
        fun refusal(s: VcsSession.State, branch: String = "feature", playing: Boolean = false, unsaved: Boolean = false) =
            BranchPopupModel.mergeRefusal(s, branch, playing, unsaved)
        assertNull(refusal(clean))
        assertNull(refusal(clean.copy(changes = listOf(FileChange("notes.txt", ChangeKind.UNTRACKED)))), "untracked files are fine")
        assertEquals("vcs.busy", refusal(clean.copy(busy = true)))
        assertEquals("vcs.error.playing", refusal(clean, playing = true))
        assertEquals("vcs.error.unsaved_scenes", refusal(clean, unsaved = true))
        assertEquals("vcs.error.merge_in_progress", refusal(merging))
        assertEquals("vcs.error.detached", refusal(clean.copy(branches = VcsBranches(null, listOf("main", "feature"), head = "a1b2c3d"))))
        assertEquals("vcs.error.no_commits", refusal(clean.copy(history = emptyList())))
        assertEquals("vcs.error.merge_self", refusal(clean, branch = "main"))
        assertEquals("vcs.error.uncommitted_changes_merge", refusal(clean.copy(changes = listOf(FileChange("Scenes/A.scene", ChangeKind.MODIFIED)))))
    }

    @Test
    fun duringAMerge_ThePopupOffersAbort_AndRefusesUpdate() {
        fun actions(s: VcsSession.State, playing: Boolean = false) = BranchPopupModel.actions(s, playing).associateBy { it.action }
        assertFalse(Action.ABORT_MERGE in actions(clean))
        val abort = actions(merging).getValue(Action.ABORT_MERGE)
        assertTrue(abort.enabled)
        assertFalse(actions(merging, playing = true).getValue(Action.ABORT_MERGE).enabled)

        val withRemote = merging.copy(remotes = listOf(VcsRemote(VcsService.ORIGIN, "https://example.com/r.git")))
        actions(withRemote).getValue(Action.UPDATE).let {
            assertFalse(it.enabled)
            assertEquals("vcs.error.merge_in_progress", it.reasonKey)
        }
        assertTrue(actions(clean.copy(remotes = withRemote.remotes)).getValue(Action.UPDATE).enabled)
    }

    @Test
    fun theButton_ShowsAMergeWaitingForItsCommit() {
        val label = BranchButtonModel.label(merging, hasProject = true)!!
        assertEquals("vcs.button.merging", label.textKey)
        assertEquals(BranchButtonModel.Tone.WARNING, label.tone)
        assertEquals(listOf<Any>("feature", "main"), label.tooltipArgs)
        val conflicted = merging.copy(changes = listOf(FileChange("Scenes/A.scene", ChangeKind.CONFLICTING)))
        assertEquals("vcs.button.conflicts", BranchButtonModel.label(conflicted, hasProject = true)!!.textKey, "conflicts first")
    }

    // --- Session and handler on a real repository ---

    private val events = EventSystem(mockk(relaxed = true))
    private val undo = UndoRedoManager(events, mockk(relaxed = true))
    private val session by lazy { VcsSession({ dir }, VcsRunner.Immediate) }
    private var playing = false
    private var unsaved = false
    private val toasts = mutableListOf<String>()
    private val errors = mutableListOf<String>()
    private val reloads = mutableListOf<String>()
    private val author = VcsAuthor("T", "t@example.com")

    private fun write(path: String, text: String) = File(dir, path).apply { parentFile.mkdirs(); writeText(text) }

    private fun handler() {
        events.subscribe<EditorError> { errors += it.messageKey.orEmpty() }
        events.subscribe<ProjectEvent.OpenProjectRequested> { reloads += it.projectPath }
        VcsActionHandler(events, undo, session, { playing }, { unsaved }, { "C:/p/Game.skateproject" }) { key, args -> toasts += "$key$args" }
    }

    /** main and feature both change the scene ([conflicting]) or feature only adds a script. */
    private fun repo(conflicting: Boolean) {
        val vcs = JGitVcsService(dir)
        write("Scenes/A.scene", "{\"a\":0}\n")
        vcs.init(author, "first")
        vcs.createBranch("feature")
        write("Scripts/s.kts", "x\n")
        if (conflicting) write("Scenes/A.scene", "{\"a\":2}\n")
        vcs.commit("feature", listOf("Scripts/s.kts", "Scenes/A.scene"), author)
        vcs.checkout("main")
        write("Scenes/A.scene", "{\"a\":1}\n")
        vcs.commit("main", listOf("Scenes/A.scene"), author)
        session.followProject()
    }

    @Test
    fun previewMerge_FillsItsSlot_AndDropsALateAnswer() {
        repo(conflicting = true)
        val slot = MergePreviewSlot()
        session.previewMerge(slot, "feature")
        assertFalse(slot.loading)
        assertEquals(listOf("Scenes/A.scene"), slot.preview!!.conflicts)
        assertEquals(1, slot.preview!!.incoming)
        session.previewMerge(slot, "nope")
        assertNull(slot.preview)
        assertEquals("vcs.error.unknown_branch", slot.error!!.messageKey)
        slot.clear()
        assertFalse(slot.loading)
    }

    @Test
    fun aCleanMerge_FromTheHandler_ToastsAndReloads() {
        handler()
        repo(conflicting = false)
        events.publish(VcsAction.Merge("feature"))
        val head = session.state.branches!!.head!!.take(7)
        assertEquals("vcs.toast.merged[feature, main, $head]", toasts.last())
        assertEquals(1, reloads.size)
        assertEquals(2, session.state.history.first { it.id == session.state.branches!!.head }.parents.size)
        assertNull(session.state.merging)
        assertEquals(0, undo.getUndoCount(), "execute-only: Git history is not undone with Ctrl+Z")

        events.publish(VcsAction.Merge("feature"))
        assertEquals("vcs.toast.merge_up_to_date[main, feature]", toasts.last())
        assertEquals(1, reloads.size, "nothing changed, no reload")
    }

    @Test
    fun aConflictingMerge_ThenAbort_FromTheHandler() {
        handler()
        repo(conflicting = true)
        events.publish(VcsAction.Merge("feature"))
        assertEquals("vcs.toast.merge_conflicts[1]", toasts.last())
        assertEquals("feature", session.state.merging?.theirs)
        assertEquals(listOf("Scenes/A.scene"), session.state.conflicts)
        assertEquals(1, reloads.size)

        events.publish(VcsAction.AbortMerge)
        assertEquals("vcs.toast.merge_aborted[]", toasts.last())
        assertNull(session.state.merging)
        assertTrue(session.state.changes.isEmpty())
        assertEquals(2, reloads.size)
        assertEquals("{\"a\":1}\n", File(dir, "Scenes/A.scene").readText().replace("\r\n", "\n"))
        assertTrue(errors.isEmpty(), "$errors")
    }

    @Test
    fun refusals_FromTheHandler_ShowAnErrorAndChangeNothing() {
        handler()
        repo(conflicting = false)
        val head = session.state.branches!!.head
        unsaved = true
        events.publish(VcsAction.Merge("feature"))
        assertEquals("vcs.error.unsaved_scenes", errors.last())
        unsaved = false
        playing = true
        events.publish(VcsAction.Merge("feature"))
        assertEquals("vcs.error.playing", errors.last())
        playing = false
        write("Scenes/A.scene", "{\"a\":9}\n")
        session.refresh()
        events.publish(VcsAction.Merge("feature"))
        assertEquals("vcs.error.uncommitted_changes_merge", errors.last())
        events.publish(VcsAction.AbortMerge)
        assertEquals("vcs.error.not_merging", errors.last())
        assertEquals(head, session.state.branches!!.head)
        assertTrue(reloads.isEmpty())
    }
}
