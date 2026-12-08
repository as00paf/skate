package com.pafoid.skate.editor.commands.vcs

import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.commands.KeyedCommand
import com.pafoid.skate.editor.vcs.MergeOutcome
import com.pafoid.skate.editor.vcs.Resolution
import com.pafoid.skate.editor.vcs.VcsException
import com.pafoid.skate.editor.vcs.VcsService
import com.pafoid.skate.editor.vcs.VcsSession

/**
 * EDT-60, EDT-79: Git actions of the branch button and the VCS dialogs. Git history cannot be undone with Ctrl+Z, so
 * every one is execute-only (listed in `UndoCoverageGuardTest`). Each runs in the background through
 * [VcsSession.run]; refusals and failures go to [VcsSession.onActionFailed]. [onSuccess] runs on the main side once
 * Git is done (reload the project, show a toast).
 */
abstract class VcsCommand(
    private val session: VcsSession,
    private val onSuccess: () -> Unit = {},
    /** A background action (EDT-105 auto-fetch): failures and a busy session are dropped, not shown. */
    private val quiet: Boolean = false,
) : ExecuteOnlyCommand {
    /** False when another Git action was still running, so this one did not start. */
    var started = false
        private set

    protected abstract fun action(vcs: VcsService)

    /** Runs on the main side after a successful [action]; the default runs [onSuccess]. */
    protected open fun succeeded() = onSuccess()

    override fun execute() {
        started = if (quiet) session.runQuietly(::action, ::succeeded) else session.run(::action, ::succeeded)
        if (!started && !quiet) session.refuse(VcsException("vcs.error.busy"))
    }

    override fun undo() = Unit
}

class InitRepositoryCommand(session: VcsSession, private val firstMessage: String, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess) {
    private val author = session.author()
    override fun action(vcs: VcsService) = vcs.init(author, firstMessage)
    override fun getDisplayName(): String = "Initialize Repository"
    override fun getTargetName(): String? = null
}

class CommitChangesCommand(
    session: VcsSession,
    private val message: String,
    private val paths: List<String>,
    onSuccess: (CommitChangesCommand) -> Unit = {},
) : VcsCommand(session) {
    private val author = session.author()

    /** The new commit's id, once Git is done. */
    @Volatile
    var commitId: String? = null
        private set

    private val done = onSuccess

    override fun action(vcs: VcsService) {
        commitId = vcs.commit(message, paths, author)
    }

    override fun succeeded() = done(this)
    override fun getDisplayName(): String = "Commit"
    override fun getTargetName(): String = message.lineSequence().first()
}

class CreateBranchCommand(
    session: VcsSession,
    private val name: String,
    private val from: String? = null,
    private val checkout: Boolean = true,
    onSuccess: () -> Unit = {},
) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.createBranch(name, from, checkout)
    override fun getDisplayName(): String = "New Branch"
    override fun getTargetName(): String = name
}

class SwitchBranchCommand(session: VcsSession, private val name: String, onSuccess: () -> Unit) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.checkout(name)
    override fun getDisplayName(): String = "Switch Branch"
    override fun getTargetName(): String = name
}

class DeleteBranchCommand(session: VcsSession, private val name: String, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.deleteBranch(name)
    override fun getDisplayName(): String = "Delete Branch"
    override fun getTargetName(): String = name
}

class DiscardChangesCommand(session: VcsSession, private val paths: List<String>, onSuccess: () -> Unit) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.discard(paths)
    override fun getDisplayName(): String = "Discard Changes"
    override fun getTargetName(): String = paths.joinToString()
}

class ResolveConflictCommand(
    session: VcsSession,
    private val paths: List<String>,
    private val resolution: Resolution,
    onSuccess: () -> Unit,
) : VcsCommand(session, onSuccess), KeyedCommand {
    override fun action(vcs: VcsService) = paths.forEach { vcs.resolve(it, resolution) }
    override val displayNameKey: String
        get() = if (resolution == Resolution.MINE) "command.ResolveConflictCommand.mine" else "command.ResolveConflictCommand.theirs"
    override fun getDisplayName(): String = if (resolution == Resolution.MINE) "Keep Mine" else "Take Theirs"
    override fun getTargetName(): String = paths.joinToString()
}

/** EDT-60 phase 2: sets `origin` to [url] (already stripped of credentials). */
class SetRemoteCommand(session: VcsSession, private val url: String, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.setRemote(url)
    override fun getDisplayName(): String = "Set Remote"
    override fun getTargetName(): String? = url
}

/** [quiet]: the automatic fetch of Version Control's interval (EDT-105), which never shows an error. */
class FetchCommand(private val session: VcsSession, quiet: Boolean = false, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess, quiet) {
    override fun action(vcs: VcsService) = vcs.fetch(session.credentialFor(vcs))
    override fun getDisplayName(): String = "Fetch"
    override fun getTargetName(): String? = null
}

/** Fetch and merge (no rebase); [onSuccess] gets what the pull did, on the main side. */
class PullCommand(
    private val session: VcsSession,
    private val onPulled: (MergeOutcome) -> Unit = {},
) : VcsCommand(session) {
    private val author = session.author()

    @Volatile
    var outcome: MergeOutcome? = null
        private set

    override fun action(vcs: VcsService) {
        outcome = vcs.pull(session.credentialFor(vcs), author)
    }

    override fun succeeded() = onPulled(outcome ?: MergeOutcome.UP_TO_DATE)
    override fun getDisplayName(): String = "Pull"
    override fun getTargetName(): String? = null
}

class PushCommand(private val session: VcsSession, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.push(session.credentialFor(vcs))
    override fun getDisplayName(): String = "Push"
    override fun getTargetName(): String? = null
}

/** EDT-83: merges [branch] into the current branch; [onMerged] gets what the merge did, on the main side. */
class MergeBranchCommand(
    private val session: VcsSession,
    private val branch: String,
    private val onMerged: (MergeOutcome) -> Unit = {},
) : VcsCommand(session) {
    private val author = session.author()

    @Volatile
    var outcome: MergeOutcome? = null
        private set

    override fun action(vcs: VcsService) {
        outcome = vcs.merge(branch, author)
    }

    override fun succeeded() = onMerged(outcome ?: MergeOutcome.UP_TO_DATE)
    override fun getDisplayName(): String = "Merge"
    override fun getTargetName(): String = branch
}

/** EDT-83: puts the branch, the index and the files back to before the merge in progress. */
class AbortMergeCommand(session: VcsSession, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.abortMerge()
    override fun getDisplayName(): String = "Abort Merge"
    override fun getTargetName(): String? = null
}
