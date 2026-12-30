package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.vcs.AbortMergeCommand
import com.pafoid.skate.editor.commands.vcs.CommitChangesCommand
import com.pafoid.skate.editor.commands.vcs.CreateBranchCommand
import com.pafoid.skate.editor.commands.vcs.DeleteBranchCommand
import com.pafoid.skate.editor.commands.vcs.DiscardChangesCommand
import com.pafoid.skate.editor.commands.vcs.FetchCommand
import com.pafoid.skate.editor.commands.vcs.InitRepositoryCommand
import com.pafoid.skate.editor.commands.vcs.MergeBranchCommand
import com.pafoid.skate.editor.commands.vcs.PullCommand
import com.pafoid.skate.editor.commands.vcs.PushCommand
import com.pafoid.skate.editor.commands.vcs.ResolveConflictCommand
import com.pafoid.skate.editor.commands.vcs.SetRemoteCommand
import com.pafoid.skate.editor.commands.vcs.SwitchBranchCommand
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.EditorFocused
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.ScriptSaved
import com.pafoid.skate.editor.events.VcsAuthenticationFailed
import com.pafoid.skate.editor.events.VcsCommitted
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EventListeners
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.VcsControls
import com.pafoid.skate.editor.vcs.auth.GitCredential
import com.pafoid.skate.editor.vcs.auth.RemoteUrls
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.events.SceneAction

internal const val VCS_ERROR_TITLE = "vcs.error.title"

private const val AUTH_REQUIRED = "vcs.error.auth_required"

private const val DEFAULT_USER = "git"

private const val SHORT_ID = 7

@Suppress("TooManyFunctions", "LongParameterList")
class VcsController(
    private val eventSystem: EventSystem,
    private val undoRedoManager: UndoRedoManager,
    private val session: VcsSession,
    private val playing: () -> Boolean,
    private val unsavedChanges: () -> Boolean,
    private val projectPath: () -> String?,
    private val logger: LoggerService,
    private val notify: (key: String, args: List<Any>) -> Unit = { _, _ -> },
) : VcsControls, EditorService {
    private val listeners = EventListeners(eventSystem)

    override fun start() {
        session.onActionFailed = ::onActionFailed
        session.onAutoFetch = { if (!playing()) FetchCommand(session, quiet = true).execute() }
        listeners.listen<ProjectEvent.Saved> { session.requestRefresh() }
        listeners.listen<FileSystemEvent.FileSystemChangedEvent> { session.requestRefresh() }
        listeners.listen<ScriptSaved> { session.requestRefresh() }
        listeners.listen<SceneAction.Saved> { session.requestRefresh() }
        listeners.listen<EditorFocused> { session.requestRefresh() }
        EditorViews.vcs = this
    }

    override fun close() {
        listeners.close()
        session.onActionFailed = {}
        session.onAutoFetch = {}
        if (EditorViews.vcs === this) EditorViews.vcs = VcsControls.None
    }

    private fun onActionFailed(e: VcsException) {
        val host = e.args.firstOrNull()
        if (e.messageKey == AUTH_REQUIRED && host != null) {
            eventSystem.publish(VcsAuthenticationFailed(host.toString()))
        } else {
            eventSystem.publish(EditorError(VCS_ERROR_TITLE, messageKey = e.messageKey, messageArgs = e.args.toList()))
        }
    }

    override val available: Boolean
        get() = session.state.let { it.isRepository && it.origin != null && !it.busy }

    override fun fetch() = run(false) { FetchCommand(session) { notify("vcs.toast.fetched", emptyList()) } }

    override fun initialize(firstMessage: String) = run(false) {
        InitRepositoryCommand(session, firstMessage) { notify("vcs.toast.initialized", emptyList()) }
    }

    override fun commit(message: String, paths: List<String>) = run(false) {
        CommitChangesCommand(session, message, paths) { c ->
            val id = c.commitId.orEmpty()
            notify("vcs.toast.committed", listOf(id.take(SHORT_ID), paths.size))
            eventSystem.publish(VcsCommitted(id))
        }
    }

    override fun createBranch(name: String, from: String?, checkout: Boolean) = run(false) {
        CreateBranchCommand(session, name.trim(), from, checkout) {
            val toast = if (checkout) "vcs.toast.branch_created_switched" else "vcs.toast.branch_created"
            notify(toast, listOf(name.trim()))
        }
    }

    override fun deleteBranch(name: String) = run(false) {
        DeleteBranchCommand(session, name) { notify("vcs.toast.branch_deleted", listOf(name)) }
    }

    override fun switchBranch(name: String) = run(true) {
        SwitchBranchCommand(session, name) {
            notify("vcs.toast.switched", listOf(name))
            reload()
        }
    }

    override fun discard(paths: List<String>) = run(true) {
        DiscardChangesCommand(session, paths) {
            notify("vcs.toast.discarded", listOf(paths.size))
            if (VcsStatusModel.needsReload(paths)) reload()
        }
    }

    override fun resolve(paths: List<String>, resolution: Resolution) = run(true) {
        ResolveConflictCommand(session, paths, resolution) {
            val toast = if (resolution == Resolution.MINE) "vcs.toast.kept_mine" else "vcs.toast.took_theirs"
            notify(toast, listOf(paths.size))
            if (VcsStatusModel.needsReload(paths)) reload()
        }
    }

    override fun setRemote(url: String) = guarded {
        val parsed = RemoteUrls.strip(url)
        val host = RemoteUrls.host(parsed.url)
        val secret = parsed.secret
        val moved = secret != null && host != null
        if (secret != null && host != null) {
            session.credentials.save(host, GitCredential(parsed.username ?: DEFAULT_USER, secret))
        }
        run(false) {
            SetRemoteCommand(session, parsed.url) {
                val toast = if (moved) "vcs.toast.remote_set_credentials_moved" else "vcs.toast.remote_set"
                notify(toast, listOf(parsed.url))
            }
        }
    }

    override fun pull() = run(true) {
        PullCommand(session) { outcome ->
            notify(
                when (outcome) {
                    MergeOutcome.UP_TO_DATE -> "vcs.toast.up_to_date"
                    MergeOutcome.FAST_FORWARD, MergeOutcome.MERGED -> "vcs.toast.pulled"
                    MergeOutcome.CONFLICTS -> "vcs.toast.pull_conflicts"
                },
                emptyList(),
            )
            if (outcome != MergeOutcome.UP_TO_DATE) reload()
        }
    }

    override fun merge(branch: String) {
        val current = session.state.branches?.current.orEmpty()
        run(true) {
            MergeBranchCommand(session, branch) { outcome ->
                val head = session.state.branches?.head.orEmpty().take(SHORT_ID)
                when (outcome) {
                    MergeOutcome.UP_TO_DATE -> notify("vcs.toast.merge_up_to_date", listOf(current, branch))
                    MergeOutcome.FAST_FORWARD -> notify("vcs.toast.merge_fast_forward", listOf(current, branch))
                    MergeOutcome.MERGED -> notify("vcs.toast.merged", listOf(branch, current, head))
                    MergeOutcome.CONFLICTS -> notify("vcs.toast.merge_conflicts", listOf(session.state.conflicts.size))
                }
                if (outcome != MergeOutcome.UP_TO_DATE) reload()
            }
        }
    }

    override fun abortMerge() = run(true) {
        AbortMergeCommand(session) {
            notify("vcs.toast.merge_aborted", emptyList())
            reload()
        }
    }

    override fun push() = run(false) { PushCommand(session) { notify("vcs.toast.pushed", emptyList()) } }

    override fun signIn(host: String, username: String, token: String) = guarded {
        if (token.isBlank()) {
            session.refuse(VcsException("vcs.signin.token_required"))
        } else {
            session.credentials.save(host, GitCredential(username.trim().ifEmpty { DEFAULT_USER }, token.trim()))
            val persistent = session.credentials.store.persistent
            notify(if (persistent) "vcs.toast.signed_in" else "vcs.toast.signed_in_session", listOf(host))
        }
    }

    override fun signOut(host: String) = guarded {
        session.credentials.signOut(host)
        notify("vcs.toast.signed_out", listOf(host))
    }

    @Suppress("TooGenericExceptionCaught")
    private fun guarded(action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            logger.logError("Version control action failed", e, source = "editor")
        }
    }

    private fun run(changesFiles: Boolean, command: () -> Command) = guarded {
        val refusal = VcsStatusModel.actionRefusal(changesFiles, playing(), unsavedChanges())
        if (refusal != null) session.refuse(VcsException(refusal)) else undoRedoManager.executeCommand(command())
    }

    private fun reload() {
        projectPath()?.let { EditorViews.project.open(it) }
    }
}
