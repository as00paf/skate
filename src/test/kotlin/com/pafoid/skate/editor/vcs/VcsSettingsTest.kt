package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.VcsActionHandler
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * EDT-105: Editor Settings › Version Control. The Git settings persist in the editor settings file, and Git uses them:
 * the commit author, the first branch and `.gitattributes` of Initialize, and the quiet background fetch.
 */
class VcsSettingsTest {
    @TempDir
    lateinit var dir: File

    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }

    private fun manager(file: File) = EditorSettingsManager(Serializer(), EventSystem(), logger, mockk<StringManager>(relaxed = true), file)

    @Test
    fun theGitSettings_PersistAcrossRestarts() {
        val file = File(dir, "editor.config")
        val first = manager(file).apply { loadSettings() }
        assertEquals(VcsSettings(), first.editorSettings.vcs, "defaults: Git's identity, main, no auto-fetch, automatic endings")
        first.update {
            it.copy(vcs = VcsSettings(" Ada ", "ada@example.com ", "trunk", 15, GitLineEndings.LF))
        }

        val restarted = manager(file).apply { loadSettings() }
        assertEquals(VcsSettings("Ada", "ada@example.com", "trunk", 15, GitLineEndings.LF), restarted.editorSettings.vcs)
    }

    @Test
    fun anOlderSettingsFile_WithoutVersionControl_ReadsTheDefaults() {
        val file = File(dir, "editor.config")
        val json = Serializer().encode(EditorSettings())
        file.writeText(json.replace(Regex(""","?\s*"vcs"\s*:\s*\{[^}]*\}"""), ""))
        assertFalse(file.readText().contains("\"vcs\""))
        assertEquals(VcsSettings(), manager(file).apply { loadSettings() }.editorSettings.vcs)
    }

    @Test
    fun saving_KeepsABranchGitAccepts_AndTheIntervalInRange() {
        assertEquals("main", VcsSettings(defaultBranch = "my branch").sanitized().defaultBranch)
        assertEquals("feature/x", VcsSettings(defaultBranch = " feature/x ").sanitized().defaultBranch)
        assertEquals(VcsSettings.MAX_AUTO_FETCH_MINUTES, VcsSettings(autoFetchMinutes = 999).sanitized().autoFetchMinutes)
        assertEquals(0, VcsSettings(autoFetchMinutes = -3).sanitized().autoFetchMinutes)
        for (bad in listOf("", "a b", "a..b", "-x", "x/", "x.", "x.lock", "a/.b", "a~1", "a^", "a:b", "a?", "a*", "a[b", "a\\b", "@", "a@{b", "a//b")) {
            assertNotNull(VcsSettings.branchNameProblem(bad), bad)
        }
        for (good in listOf("main", "master", "trunk", "develop", "release/1.0", "feature-x_2")) {
            assertNull(VcsSettings.branchNameProblem(good), good)
        }
    }

    @Test
    fun theAuthor_ComesFromTheSettings_ThenGit_ThenTheOsUser() {
        val git = VcsAuthor("Git Name", "git@example.com")
        assertEquals(git, VcsSettings().author(git, "os"))
        assertEquals(VcsAuthor("os", "os@users.noreply.skate"), VcsSettings().author(null, "os"))
        assertEquals(VcsAuthor("Ada", "ada@example.com"), VcsSettings("Ada", "ada@example.com").author(git, "os"))
        assertEquals(VcsAuthor("Ada", "git@example.com"), VcsSettings("Ada").author(git, "os"), "each field on its own")
        assertEquals(VcsAuthor("os", "ada@example.com"), VcsSettings(authorEmail = "ada@example.com").author(null, "os"))
    }

    @Test
    fun commits_AreByTheSettingsIdentity() {
        val settings = VcsSettings("Ada Lovelace", "ada@example.com")
        val session = VcsSession({ dir }, VcsRunner.Immediate, factory = { JGitVcsService(it) { settings } }, settings = { settings })
        session.followProject()
        session.run({ it.init(session.author(), "first") })
        assertEquals("Ada Lovelace", session.state.history.single().author)
        assertEquals(VcsAuthor("Ada Lovelace", "ada@example.com"), session.author())
    }

    @Test
    fun initialize_UsesTheDefaultBranch_AndTheLineEndings() {
        val settings = VcsSettings(defaultBranch = "trunk", lineEndings = GitLineEndings.LF)
        val vcs = JGitVcsService(dir) { settings }
        vcs.init(VcsAuthor("T", "t@example.com"), "first")
        assertEquals("trunk", vcs.branches().current)
        val attributes = File(dir, ".gitattributes").readText()
        assertTrue(attributes.contains("* text=auto eol=lf\n"), attributes)
        assertTrue(attributes.contains("*.scene text eol=lf"))

        val other = File(dir, "other").apply { mkdirs() }
        JGitVcsService(other).init(VcsAuthor("T", "t@example.com"), "first")
        assertEquals("main", JGitVcsService(other).branches().current, "the default stays main")
        assertTrue(File(other, ".gitattributes").readText().contains("* text=auto\n"))
        assertEquals(GitIgnoreTemplate.gitattributes, GitIgnoreTemplate.gitattributes(GitLineEndings.AUTO))
    }

    // --- Auto-fetch ---

    private var now = 0L
    private var settings = VcsSettings(autoFetchMinutes = 5)
    private val events = EventSystem(mockk(relaxed = true))
    private val undo = UndoRedoManager(events, mockk(relaxed = true))
    private val errors = mutableListOf<EditorError>()
    private var playing = false

    private fun project(): VcsSession {
        val project = File(dir, "Game").apply { mkdirs() }
        File(project, "a.txt").writeText("a\n")
        val session = VcsSession({ project }, VcsRunner.Immediate, clock = { now }, settings = { settings })
        events.subscribe<EditorError> { errors += it }
        VcsActionHandler(events, undo, session, { playing }, { false }, { null })
        session.followProject()
        session.run({ it.init(VcsAuthor("T", "t@example.com"), "first") })
        return session
    }

    /** A bare `origin` with one commit the project does not have yet. */
    private fun origin(session: VcsSession): File {
        val bare = File(dir, "origin.git")
        val other = File(dir, "other").apply { mkdirs() }
        val vcs = JGitVcsService(other)
        vcs.init(VcsAuthor("O", "o@example.com"), "remote first")
        org.eclipse.jgit.api.Git.cloneRepository().setURI(other.toURI().toString()).setDirectory(bare).setBare(true).call().close()
        session.run({ it.setRemote(bare.toURI().toString()) })
        return bare
    }

    /** The remote branches fetched into the project's repository. */
    private fun remoteBranches(session: VcsSession): List<String> = org.eclipse.jgit.api.Git.open(session.state.root!!).use { g ->
        g.repository.refDatabase.getRefsByPrefix("refs/remotes/").map { it.name }
    }

    @Test
    fun autoFetch_RunsEveryInterval_WithoutTouchingTheRedoStack() {
        val session = project()
        origin(session)
        assertTrue(remoteBranches(session).isEmpty())
        undo.executeCommand(Marker())
        undo.undo()
        assertEquals(1, undo.getRedoCount())

        now += 4 * 60_000L
        session.followProject()
        assertTrue(remoteBranches(session).isEmpty(), "not yet: 5 minutes")
        now += 60_000L
        assertTrue(session.autoFetchDue())
        session.followProject()
        assertEquals(listOf("refs/remotes/origin/main"), remoteBranches(session), "origin fetched")
        assertEquals(1, undo.getRedoCount(), "the background fetch never clears Redo")
        assertFalse(session.autoFetchDue(), "the next one in 5 minutes")
        assertTrue(errors.isEmpty())
    }

    @Test
    fun autoFetch_IsOff_WithoutAnOrigin_DuringPlay_AndFailsSilently() {
        val session = project()
        now += 60 * 60_000L
        assertFalse(session.autoFetchDue(), "no origin")
        session.run({ it.setRemote(File(dir, "missing.git").toURI().toString()) })
        settings = settings.copy(autoFetchMinutes = 0)
        assertFalse(session.autoFetchDue(), "0 = off")

        settings = settings.copy(autoFetchMinutes = 5)
        playing = true
        session.followProject()
        assertFalse(session.autoFetchDue(), "the skipped turn waits for the next interval")
        playing = false
        now += 5 * 60_000L
        session.followProject()
        assertTrue(errors.isEmpty(), "a failed background fetch shows nothing: $errors")
        assertFalse(session.state.busy)
    }

    @Test
    fun stringsExistInEnglishAndFrench() {
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        val keys = listOf(
            "settings.editor.vcs", "settings.editor.vcs.identity", "settings.editor.vcs.repository", "settings.editor.vcs.remote",
            "settings.editor.vcs.default_branch.invalid", "settings.editor.vcs.line_endings.auto", "settings.editor.vcs.line_endings.lf",
            "settings.editor.vcs.auto_fetch.off", "settings.editor.vcs.auto_fetch.format",
        ) + listOf("author_name", "author_email", "default_branch", "line_endings", "auto_fetch").flatMap { k ->
            listOf("settings.editor.vcs.$k", "settings.editor.vcs.$k.desc")
        } + listOf("author_name", "author_email", "default_branch").map { "settings.editor.vcs.$it.hint" }
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            keys.forEach { assertFalse(strings.getString(it).startsWith("!!"), "$locale $it") }
        }
        strings.setLocale("en")
        assertEquals("Not a valid Git branch name (no spaces, ~ ^ : ? * [ \\ or ..). Saving uses main.", strings.getString("settings.editor.vcs.default_branch.invalid", "main"))
    }

    private class Marker : Command {
        override fun execute() = Unit
        override fun undo() = Unit
        override fun getDisplayName() = "Marker"
        override fun getTargetName(): String? = null
    }
}
