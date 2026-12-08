package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.vcs.auth.GitCredential
import com.pafoid.skate.editor.vcs.auth.GitCredentials
import com.pafoid.skate.editor.vcs.auth.SessionCredentialStore
import com.pafoid.skate.engine.core.JobSystem
import java.io.File

/** Where [VcsSession] runs Git work and where it publishes results. */
interface VcsRunner {
    fun background(block: () -> Unit)
    fun main(block: () -> Unit)

    /** Git on [JobSystem.runIO], results back on the frame with [JobSystem.runOnMain] (EDT-60 §3). */
    class Jobs(private val jobs: JobSystem) : VcsRunner {
        override fun background(block: () -> Unit) {
            jobs.runIO { block() }
        }

        override fun main(block: () -> Unit) {
            jobs.runOnMain { block() }
        }
    }

    /** Runs everything at once, on the caller's thread (tests). */
    object Immediate : VcsRunner {
        override fun background(block: () -> Unit) = block()
        override fun main(block: () -> Unit) = block()
    }
}

/**
 * One view's diff (EDT-79): the Commit dialog, the Conflicts dialog and the Git log each own one, so they never
 * overwrite each other's. [key] says what was asked for; a result that arrives after the view asked for something
 * else is dropped.
 */
class DiffSlot {
    var key: String? = null
        internal set
    var diff: FileDiff? = null
        internal set

    /** The [VcsSession.State.version] the diff was read at; a working-tree diff is re-read when it is older. */
    var version: Int = -1
        internal set

    fun clear() {
        key = null
        diff = null
        version = -1
    }
}

/** EDT-83: the merge confirmation's preview: what [branch] would bring in, or why it could not be read. */
class MergePreviewSlot {
    var branch: String? = null
        internal set
    var preview: MergePreview? = null
        internal set
    var error: VcsException? = null
        internal set

    /** True while the preview of [branch] is being read. */
    val loading: Boolean get() = branch != null && preview == null && error == null

    fun clear() {
        branch = null
        preview = null
        error = null
    }
}

/**
 * EDT-60, EDT-79: the editor's view of the current project's repository, shared by the status-bar branch button, the
 * Commit and Conflicts dialogs and the Git log window. Reads (status, branches, history, diffs) and the commands' Git
 * actions run one at a time in the background through [runner]; [state] changes only on the main side, so the UI
 * reads it without locking.
 *
 * [state.error] only holds read errors (a failed `git status`). A refused or failed action goes to [onActionFailed]
 * instead (the handler shows it as an `EditorError`, EDT-79 Q9).
 */
class VcsSession(
    private val projectRoot: () -> File?,
    private val runner: VcsRunner,
    private val factory: (File) -> VcsService = ::JGitVcsService,
    private val historyLimit: Int = 300,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Git credentials per host (EDT-60 §5); the editor passes the OS store. */
    val credentials: GitCredentials = GitCredentials(SessionCredentialStore()),
    /** Editor Settings › Version Control (EDT-105): identity and auto-fetch, read when used. */
    private val settings: () -> VcsSettings = { VcsSettings() },
) {
    data class State(
        val root: File? = null,
        val isRepository: Boolean = false,
        val changes: List<FileChange> = emptyList(),
        val branches: VcsBranches? = null,
        /** Every local branch's history, newest first (the Git log). */
        val history: List<VcsCommit> = emptyList(),
        val error: VcsException? = null,
        /** The remotes (EDT-60 phase 2), without credentials. */
        val remotes: List<VcsRemote> = emptyList(),
        val busy: Boolean = false,
        val loaded: Boolean = false,
        /** The merge in progress (EDT-83: Merge into current, or a conflicting Update Project), or null. */
        val merging: VcsMerge? = null,
        /** Goes up with every completed read, so views can tell their data is stale. */
        val version: Int = 0,
    ) {
        val entries: List<ChangeEntry> get() = VcsStatusModel.entries(changes)
        val conflicts: List<String> get() = changes.filter { it.kind == ChangeKind.CONFLICTING }.map { it.path }
        val hasConflicts: Boolean get() = changes.any { it.kind == ChangeKind.CONFLICTING }
        val origin: VcsRemote? get() = remotes.firstOrNull { it.name == VcsService.ORIGIN }
    }

    /** Called on the main side with every refused or failed action. */
    var onActionFailed: (VcsException) -> Unit = {}

    /**
     * EDT-105: called on the main side when an automatic fetch is due (see [autoFetchDue]); the handler runs a quiet
     * Fetch.
     */
    var onAutoFetch: () -> Unit = {}

    private var refreshRequested = false
    private var lastReadAt = Long.MIN_VALUE / 2
    private var lastAutoFetchAt = 0L

    @Volatile
    var state = State()
        private set

    private var service: VcsService? = null
    private var serviceRoot: File? = null

    private fun serviceFor(root: File): VcsService {
        if (serviceRoot != root) {
            service = factory(root)
            serviceRoot = root
        }
        return service!!
    }

    /**
     * Call every frame: re-reads the repository when the project changed, and runs a [requestRefresh] once
     * [REFRESH_INTERVAL_MS] has passed since the last read.
     */
    fun followProject() {
        val root = projectRoot()?.absoluteFile
        if (root != state.root && !state.busy) {
            state = State(root = root, version = state.version)
            refreshRequested = false
            lastAutoFetchAt = clock()
            if (root != null) refresh()
            return
        }
        if (refreshRequested && !state.busy && state.root != null && clock() - lastReadAt >= REFRESH_INTERVAL_MS) {
            refreshRequested = false
            refresh()
        }
        if (autoFetchDue()) {
            lastAutoFetchAt = clock()
            onAutoFetch()
        }
    }

    /**
     * EDT-105: true when Version Control's auto-fetch interval has passed since the project opened or the last automatic
     * fetch, and a fetch can run now: a repository with `origin`, idle, no merge in progress.
     */
    fun autoFetchDue(): Boolean {
        val minutes = settings().autoFetchMinutes
        if (minutes <= 0) return false
        val s = state
        if (!s.loaded || !s.isRepository || s.origin == null || s.busy || s.merging != null) return false
        return clock() - lastAutoFetchAt >= minutes * 60_000L
    }

    /** Re-reads now (an explicit Refresh button). */
    fun refresh() {
        run(action = null)
    }

    /**
     * Asks for a re-read soon (EDT-79 §6: a popup or dialog opened, the editor window got focus, files changed, a
     * scene was saved). Requests are coalesced: [followProject] runs at most one read per [REFRESH_INTERVAL_MS].
     */
    fun requestRefresh() {
        refreshRequested = true
    }

    /**
     * Runs [action] on the repository in the background, then re-reads status, branches and history. Returns false
     * (and does nothing) while another action runs or no project is open. [onSuccess] runs on the main side.
     */
    fun run(action: ((VcsService) -> Unit)?, onSuccess: () -> Unit = {}): Boolean = start(action, null, onSuccess)

    /** [run] for a background action (EDT-105 auto-fetch): a failure is dropped instead of reaching [onActionFailed]. */
    fun runQuietly(action: (VcsService) -> Unit, onSuccess: () -> Unit = {}): Boolean = start(action, {}, onSuccess)

    private fun start(action: ((VcsService) -> Unit)?, onFailure: ((VcsException) -> Unit)?, onSuccess: () -> Unit): Boolean {
        val root = state.root ?: projectRoot()?.absoluteFile ?: return false
        if (state.busy) return false
        state = state.copy(root = root, busy = true)
        lastReadAt = clock()
        runner.background {
            val svc = serviceFor(root)
            val failure = try {
                action?.invoke(svc)
                null
            } catch (e: VcsException) {
                e
            } catch (e: RuntimeException) {
                VcsException("vcs.error.git", e.message ?: e.javaClass.simpleName, cause = e)
            }
            val snapshot = read(svc)
            runner.main {
                state = snapshot.copy(root = root, busy = false, version = state.version + 1)
                lastReadAt = clock()
                if (failure == null) onSuccess() else (onFailure ?: onActionFailed)(failure)
            }
        }
        return true
    }

    private fun read(svc: VcsService): State = try {
        if (!svc.isRepository()) State(loaded = true)
        else State(
            isRepository = true, changes = svc.status(), branches = svc.branches(),
            history = svc.log(historyLimit, allBranches = true), remotes = svc.remotes(), loaded = true,
            merging = svc.mergeInProgress(),
        )
    } catch (e: VcsException) {
        State(loaded = true, isRepository = svc.isRepository(), error = e)
    }

    /** Loads the working-tree diff of [path] into [slot]. */
    fun showDiff(slot: DiffSlot, path: String) = loadDiff(slot, "work:$path") { it.diff(path) }

    /** Loads how [commitId] changed [path] into [slot]. */
    fun showCommitDiff(slot: DiffSlot, commitId: String, path: String) =
        loadDiff(slot, "commit:$commitId:$path") { it.diffInCommit(commitId, path) }

    /** Loads a conflicted file's two sides (ours against theirs) into [slot]. */
    fun showConflictDiff(slot: DiffSlot, path: String) = loadDiff(slot, "conflict:$path") { it.conflictDiff(path) }

    private fun loadDiff(slot: DiffSlot, key: String, read: (VcsService) -> FileDiff) {
        val root = state.root ?: return
        slot.key = key
        val version = state.version
        runner.background {
            // A read failure (the file vanished, the conflict was resolved meanwhile) just shows no diff.
            val result = runCatching { read(serviceFor(root)) }.getOrNull()
            runner.main {
                if (slot.key == key) {
                    slot.diff = result
                    slot.version = version
                }
            }
        }
    }

    /**
     * EDT-83: reads what merging [branch] into the current branch would do into [slot] (the merge confirmation), in
     * the background and without touching the repository. A result for a branch the slot no longer asks for is dropped.
     */
    fun previewMerge(slot: MergePreviewSlot, branch: String) {
        val root = state.root ?: return
        slot.branch = branch
        slot.preview = null
        slot.error = null
        runner.background {
            val result = runCatching { serviceFor(root).mergePreview(branch) }
            runner.main {
                if (slot.branch == branch) {
                    slot.preview = result.getOrNull()
                    slot.error = result.exceptionOrNull()?.let { it as? VcsException ?: VcsException("vcs.error.git", it.message ?: it.javaClass.simpleName) }
                }
            }
        }
    }

    /** Reports a refusal decided before any Git work (Play running, unsaved scenes, another action running). */
    fun refuse(error: VcsException) {
        onActionFailed(error)
    }

    /** The stored credential for [vcs]'s `origin` host, or null (public remotes, local paths, not signed in). */
    fun credentialFor(vcs: VcsService): GitCredential? =
        vcs.remotes().firstOrNull { it.name == VcsService.ORIGIN }?.let { credentials.forUrl(it.url) }

    /** The author for a new commit: Version Control's identity (EDT-105), else Git's own configuration, else the OS user. */
    fun author(): VcsAuthor {
        val root = state.root
        val configured = root?.let { runCatching { serviceFor(it).configuredAuthor() }.getOrNull() }
        return settings().author(configured)
    }

    companion object {
        /** At most one automatic re-read per second (EDT-79 §6). */
        const val REFRESH_INTERVAL_MS = 1000L
    }
}
