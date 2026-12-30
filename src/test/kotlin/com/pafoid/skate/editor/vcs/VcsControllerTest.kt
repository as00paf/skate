package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.vcs.CommitChangesCommand
import com.pafoid.skate.editor.commands.vcs.SwitchBranchCommand
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.EditorFocused
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.VcsAuthenticationFailed
import com.pafoid.skate.editor.events.VcsCommitted
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.RecordingProject
import com.pafoid.skate.editor.ui.actions.VcsControls
import com.pafoid.skate.editor.vcs.auth.CredentialStore
import com.pafoid.skate.editor.vcs.auth.GitCredential
import com.pafoid.skate.editor.vcs.auth.GitCredentials
import com.pafoid.skate.editor.vcs.auth.SessionCredentialStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.eclipse.jgit.api.Git
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class VcsControllerTest {
    @AfterEach
    fun resetViews() = EditorViews.reset()

    @TempDir
    lateinit var dir: File

    private val events = EventSystem(mockk(relaxed = true))
    private val undo = UndoRedoManager(events, mockk(relaxed = true))
    private var playing = false
    private var unsaved = false
    private val session by lazy { VcsSession({ dir }, VcsRunner.Immediate) }

    private val toasts = mutableListOf<String>()
    private val errors = mutableListOf<EditorError>()

    private fun handler(): VcsController {
        events.subscribe<EditorError> { errors += it }
        return VcsController(
            events, undo, session, { playing }, { unsaved }, { "C:/p/Game.skateproject" }, LoggerService(),
        ) { key, args ->
            toasts += "$key$args"
        }.also { it.start() }
    }

    private fun repo() {
        session.followProject()
        File(dir, "Scenes").mkdirs()
        File(dir, "Scenes/A.scene").writeText("{}\n")
        session.run({ it.init(VcsAuthor("T", "t@example.com"), "first") })
    }

    @Test
    fun Commit_RunsAsAnExecuteOnlyCommand() {
        handler()
        repo()
        File(dir, "Scenes/A.scene").writeText("{\"a\":1}\n")
        EditorViews.vcs.commit("Edit A", listOf("Scenes/A.scene"))
        assertEquals(listOf("Edit A", "first"), session.state.history.map { it.message })
        assertTrue(session.state.changes.isEmpty())
        val id = session.state.history.first().id
        assertEquals("vcs.toast.committed[${id.take(7)}, 1]", toasts.last())
    }

    @Test
    fun Commit_PublishesTheNewCommitId() {
        handler()
        repo()
        val committed = mutableListOf<String>()
        events.subscribe<VcsCommitted> { committed += it.commitId }
        File(dir, "Scenes/A.scene").writeText("{\"a\":1}\n")
        EditorViews.vcs.commit("Edit A", listOf("Scenes/A.scene"))
        assertEquals(listOf(session.state.history.first().id), committed)
    }

    @Test
    fun CreateBranch_FromAnotherBranchWithoutCheckout() {
        handler()
        repo()
        EditorViews.vcs.createBranch("side", from = "main", checkout = false)
        assertEquals("main", session.state.branches?.current)
        assertTrue("side" in session.state.branches?.local.orEmpty())
        assertEquals("vcs.toast.branch_created[side]", toasts.last())
    }

    @Test
    fun AFailedAction_ShowsAnEditorError() {
        handler()
        repo()
        EditorViews.vcs.deleteBranch("main")
        val error = errors.single()
        assertEquals(VCS_ERROR_TITLE, error.titleKey)
        assertEquals("vcs.error.delete_current", error.messageKey)
        assertEquals(listOf<Any>("main"), error.messageArgs)
    }

    @Test
    fun SavesAndFileChanges_RequestARefresh() {
        var now = 0L
        val s = VcsSession({ dir }, VcsRunner.Immediate, clock = { now })
        VcsController(events, undo, s, { false }, { false }, { null }, LoggerService()).also { it.start() }
        s.followProject()
        val v = s.state.version
        events.publish(FileSystemEvent.FileSystemChangedEvent(null))
        now += VcsSession.REFRESH_INTERVAL_MS
        s.followProject()
        assertEquals(v + 1, s.state.version)
    }

    @Test
    fun BranchSwitchedInAnotherProgram_ShowsInTheButtonOnFocus() {
        var now = 0L
        val s = VcsSession({ dir }, VcsRunner.Immediate, clock = { now })
        VcsController(events, undo, s, { false }, { false }, { null }, LoggerService()).also { it.start() }
        val button = { BranchButtonModel.label(s.state, hasProject = true)?.args?.first() }
        val otherProgram = JGitVcsService(dir)
        File(dir, "a.txt").writeText("a")
        otherProgram.init(VcsAuthor("T", "t@example.com"), "First")
        s.followProject()
        assertEquals("main", button())

        otherProgram.createBranch("side", checkout = true)
        now += VcsSession.REFRESH_INTERVAL_MS
        s.followProject()
        assertEquals("main", button())

        events.publish(EditorFocused)
        s.followProject()
        assertEquals("side", button())
    }

    @Test
    fun ASceneSave_RequestsOneRefresh() {
        val vcs = mockk<VcsSession>(relaxed = true)
        VcsController(events, undo, vcs, { false }, { false }, { null }, LoggerService()).also { it.start() }
        val scenes = SceneManager(mockk(relaxed = true), events, Serializer(), mockk(relaxed = true), LoggerService())
        scenes.saveScene(Scene("Main"), dir.path)
        scenes.flushSaves()
        verify(exactly = 1) { vcs.requestRefresh() }
    }

    @Test
    fun Actions_AreRefusedDuringPlay() {
        handler()
        repo()
        playing = true
        File(dir, "Scenes/A.scene").writeText("{\"a\":1}\n")
        EditorViews.vcs.commit("Edit A", listOf("Scenes/A.scene"))
        assertEquals("vcs.error.playing", errors.single().messageKey)
        assertEquals(1, session.state.history.size)
    }

    @Test
    fun SwitchBranch_WaitsForUnsavedScenesThenReloadsTheProject() {
        handler()
        repo()
        EditorViews.vcs.createBranch("other")
        assertEquals("other", session.state.branches?.current)
        val reloads = RecordingProject().install().opened
        unsaved = true
        EditorViews.vcs.switchBranch("main")
        assertEquals("vcs.error.unsaved_changes", errors.single().messageKey)
        assertEquals("other", session.state.branches?.current)
        unsaved = false
        EditorViews.vcs.switchBranch("main")
        assertEquals("main", session.state.branches?.current)
        assertEquals(listOf("C:/p/Game.skateproject"), reloads)
        assertEquals("vcs.toast.switched[main]", toasts.last())
    }

    @Test
    fun Commands_AreExecutedThroughTheUndoManager() {
        val manager = mockk<UndoRedoManager>(relaxed = true)
        val captured = slot<Command>()
        every { manager.executeCommand(capture(captured)) } returns Unit
        VcsController(events, manager, session, { false }, { false }, { null }, LoggerService()).also { it.start() }
        EditorViews.vcs.commit("m", listOf("a"))
        assertTrue(captured.captured is CommitChangesCommand)
        EditorViews.vcs.switchBranch("main")
        assertTrue(captured.captured is SwitchBranchCommand)
        verify(exactly = 2) { manager.executeCommand(any()) }
    }

    @Test
    fun SetRemote_MovesUrlCredentialsToTheStoreAndWritesNoSecretUnderTheProject() {
        handler()
        repo()
        EditorViews.vcs.setRemote("https://me:ghp_SECRET@github.com/me/game.git")
        assertEquals("https://github.com/me/game.git", session.state.origin?.url)
        assertEquals(GitCredential("me", "ghp_SECRET"), session.credentials.forUrl("https://github.com/me/game.git"))
        assertEquals("vcs.toast.remote_set_credentials_moved[https://github.com/me/game.git]", toasts.last())
        val leaks = dir.walkTopDown()
            .filter { it.isFile && it.readBytes().toString(Charsets.ISO_8859_1).contains("ghp_SECRET") }
            .toList()
        assertEquals(emptyList<File>(), leaks)
    }

    @Test
    fun SignIn_StoresTheTokenAndSignOutRemovesIt() {
        handler()
        EditorViews.vcs.signIn("github.com", " ", " tok ")
        assertEquals(GitCredential("git", "tok"), session.credentials.forUrl("https://github.com/x.git"))
        assertEquals("vcs.toast.signed_in_session[github.com]", toasts.last())
        EditorViews.vcs.signIn("github.com", "me", "  ")
        assertEquals("vcs.signin.token_required", errors.last().messageKey)
        EditorViews.vcs.signOut("github.com")
        assertEquals(null, session.credentials.forUrl("https://github.com/x.git"))
    }

    @Test
    fun PushAndPull_ThroughALocalRemote_ReloadOnlyWhenFilesChanged() {
        handler()
        repo()
        val bare = File(dir.parentFile, "${dir.name}-remote.git")
        Git.init().setBare(true).setDirectory(bare).setInitialBranch("main").call().close()
        try {
            val reloads = RecordingProject().install().opened
            EditorViews.vcs.setRemote(bare.toURI().toString())
            EditorViews.vcs.push()
            assertEquals("vcs.toast.pushed[]", toasts.last())
            assertEquals(0, session.state.branches?.tracking?.ahead)
            EditorViews.vcs.pull()
            assertEquals("vcs.toast.up_to_date[]", toasts.last())
            assertEquals(emptyList<String>(), reloads)
            unsaved = true
            EditorViews.vcs.pull()
            assertEquals("vcs.error.unsaved_changes", errors.last().messageKey)
        } finally {
            bare.deleteRecursively()
        }
    }

    @Test
    fun AuthenticationFailure_AsksForSignInInsteadOfAnError() {
        val vcs = mockk<VcsService>(relaxed = true)
        every { vcs.isRepository() } returns true
        every { vcs.push(any()) } throws VcsException("vcs.error.auth_required", "github.com")
        val authSession = VcsSession(
            { dir }, VcsRunner.Immediate, factory = { vcs },
            credentials = GitCredentials(SessionCredentialStore()),
        )
        VcsController(events, undo, authSession, { false }, { false }, { null }, LoggerService()).also { it.start() }
        events.subscribe<EditorError> { errors += it }
        val asked = mutableListOf<String>()
        events.subscribe<VcsAuthenticationFailed> { asked += it.host }
        authSession.followProject()
        EditorViews.vcs.push()
        assertEquals(listOf("github.com"), asked)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun AFailingCredentialStore_IsLogged_AndNeverReachesTheWindow() {
        val store = mockk<CredentialStore>(relaxed = true)
        every { store.put(any(), any()) } throws IllegalStateException("CredWriteW failed")
        val broken = VcsSession({ dir }, VcsRunner.Immediate, credentials = GitCredentials(store))
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        VcsController(events, undo, broken, { false }, { false }, { null }, logger).start()
        EditorViews.vcs.signIn("github.com", "me", "tok")
        assertEquals(1, logger.logs.count { it.level == LoggerService.LogLevel.ERROR })
        assertTrue(errors.isEmpty())
    }

    @Test
    fun Close_StopsListening_AndTakesItsControlsBack() {
        val controller = handler()
        controller.close()
        assertSame(VcsControls.None, EditorViews.vcs)
        session.onActionFailed(VcsException("vcs.error.playing"))
        assertTrue(errors.isEmpty())
    }
}
