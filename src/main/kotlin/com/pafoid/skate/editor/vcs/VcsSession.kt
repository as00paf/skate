package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.vcs.auth.GitCredential
import com.pafoid.skate.editor.vcs.auth.GitCredentials
import com.pafoid.skate.editor.vcs.auth.SessionCredentialStore
import com.pafoid.skate.engine.core.JobSystem
import java.io.File

interface VcsRunner {
    fun background(block: () -> Unit)
    fun main(block: () -> Unit)

    class Jobs(private val jobs: JobSystem) : VcsRunner {
        override fun background(block: () -> Unit) {
            jobs.runIO { block() }
        }

        override fun main(block: () -> Unit) {
            jobs.runOnMain { block() }
        }
    }

    object Immediate : VcsRunner {
        override fun background(block: () -> Unit) = block()
        override fun main(block: () -> Unit) = block()
    }
}

class DiffSlot {
    var key: String? = null
        internal set
    var diff: FileDiff? = null
        internal set

    var version: Int = -1
        internal set

    fun clear() {
        key = null
        diff = null
        version = -1
    }
}

class MergePreviewSlot {
    var branch: String? = null
        internal set
    var preview: MergePreview? = null
        internal set
    var error: VcsException? = null
        internal set

    val loading: Boolean get() = branch != null && preview == null && error == null

    fun clear() {
        branch = null
        preview = null
        error = null
    }
}

class VcsSession(
    private val projectRoot: () -> File?,
    private val runner: VcsRunner,
    private val factory: (File) -> VcsService = ::JGitVcsService,
    private val historyLimit: Int = 300,
    private val clock: () -> Long = System::currentTimeMillis,
    val credentials: GitCredentials = GitCredentials(SessionCredentialStore()),
    private val settings: () -> VcsSettings = { VcsSettings() },
) {
    data class State(
        val root: File? = null,
        val isRepository: Boolean = false,
        val changes: List<FileChange> = emptyList(),
        val branches: VcsBranches? = null,
        val history: List<VcsCommit> = emptyList(),
        val error: VcsException? = null,
        val remotes: List<VcsRemote> = emptyList(),
        val busy: Boolean = false,
        val acting: Boolean = false,
        val loaded: Boolean = false,
        val merging: VcsMerge? = null,
        val version: Int = 0,
    ) {
        val entries: List<ChangeEntry> get() = VcsStatusModel.entries(changes)
        val initializing: Boolean get() = acting && loaded && !isRepository
        val conflicts: List<String> get() = changes.filter { it.kind == ChangeKind.CONFLICTING }.map { it.path }
        val hasConflicts: Boolean get() = changes.any { it.kind == ChangeKind.CONFLICTING }
        val origin: VcsRemote? get() = remotes.firstOrNull { it.name == VcsService.ORIGIN }
    }

    var onActionFailed: (VcsException) -> Unit = {}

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
        service?.takeIf { serviceRoot == root }?.let { return it }
        return factory(root).also {
            service = it
            serviceRoot = root
        }
    }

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

    fun autoFetchDue(): Boolean {
        val minutes = settings().autoFetchMinutes
        if (minutes <= 0) return false
        val s = state
        if (!s.loaded || !s.isRepository || s.origin == null || s.busy || s.merging != null) return false
        return clock() - lastAutoFetchAt >= minutes * 60_000L
    }

    fun refresh() {
        run(action = null)
    }

    fun requestRefresh() {
        refreshRequested = true
    }

    fun run(action: ((VcsService) -> Unit)?, onSuccess: () -> Unit = {}): Boolean = start(action, null, onSuccess)

    fun runQuietly(action: (VcsService) -> Unit, onSuccess: () -> Unit = {}): Boolean = start(action, {}, onSuccess)

    private fun start(action: ((VcsService) -> Unit)?, onFailure: ((VcsException) -> Unit)?, onSuccess: () -> Unit): Boolean {
        val root = state.root ?: projectRoot()?.absoluteFile ?: return false
        if (state.busy) return false
        state = state.copy(root = root, busy = true, acting = action != null)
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

    fun showDiff(slot: DiffSlot, path: String) = loadDiff(slot, "work:$path") { it.diff(path) }

    fun showCommitDiff(slot: DiffSlot, commitId: String, path: String) =
        loadDiff(slot, "commit:$commitId:$path") { it.diffInCommit(commitId, path) }

    fun showConflictDiff(slot: DiffSlot, path: String) = loadDiff(slot, "conflict:$path") { it.conflictDiff(path) }

    private fun loadDiff(slot: DiffSlot, key: String, read: (VcsService) -> FileDiff) {
        val root = state.root ?: return
        slot.key = key
        val version = state.version
        runner.background {
            val result = runCatching { read(serviceFor(root)) }.getOrNull()
            runner.main {
                if (slot.key == key) {
                    slot.diff = result
                    slot.version = version
                }
            }
        }
    }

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

    fun refuse(error: VcsException) {
        onActionFailed(error)
    }

    fun credentialFor(vcs: VcsService): GitCredential? =
        vcs.remotes().firstOrNull { it.name == VcsService.ORIGIN }?.let { credentials.forUrl(it.url) }

    fun author(): VcsAuthor {
        val root = state.root
        val configured = root?.let { runCatching { serviceFor(it).configuredAuthor() }.getOrNull() }
        return settings().author(configured)
    }

    companion object {
        const val REFRESH_INTERVAL_MS = 1000L
    }
}
