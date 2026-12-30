package com.pafoid.skate.editor.commands.vcs

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.editor.vcs.MergeOutcome
import com.pafoid.skate.editor.vcs.Resolution
import com.pafoid.skate.editor.vcs.VcsException
import com.pafoid.skate.editor.vcs.VcsService
import com.pafoid.skate.editor.vcs.VcsSession

abstract class VcsCommand(
    private val session: VcsSession,
    private val onSuccess: () -> Unit = {},
    private val quiet: Boolean = false,
) : Command {
    override val opKind: OpKind get() = OpKind.FILE

    var started = false
        private set

    protected abstract fun action(vcs: VcsService)

    protected open fun succeeded() = onSuccess()

    override fun execute() {
        started = if (quiet) session.runQuietly(::action, ::succeeded) else session.run(::action, ::succeeded)
        if (!started && !quiet) session.refuse(VcsException("vcs.error.busy"))
    }

    override fun undo() = Unit
}

class InitRepositoryCommand(
    private val session: VcsSession,
    private val firstMessage: String,
    onSuccess: () -> Unit = {},
) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.init(session.author(), firstMessage)
    override fun getTargetName(): String? = null
}

class CommitChangesCommand(
    session: VcsSession,
    private val message: String,
    private val paths: List<String>,
    onSuccess: (CommitChangesCommand) -> Unit = {},
) : VcsCommand(session) {
    private val author = session.author()

    @Volatile
    var commitId: String? = null
        private set

    private val done = onSuccess

    override fun action(vcs: VcsService) {
        commitId = vcs.commit(message, paths, author)
    }

    override fun succeeded() = done(this)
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
    override fun getTargetName(): String = name
}

class SwitchBranchCommand(session: VcsSession, private val name: String, onSuccess: () -> Unit) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.checkout(name)
    override fun getTargetName(): String = name
}

class DeleteBranchCommand(session: VcsSession, private val name: String, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.deleteBranch(name)
    override fun getTargetName(): String = name
}

class DiscardChangesCommand(session: VcsSession, private val paths: List<String>, onSuccess: () -> Unit) : VcsCommand(session, onSuccess), DropsRedo {
    override fun action(vcs: VcsService) = vcs.discard(paths)
    override fun getTargetName(): String = paths.joinToString()
}

class ResolveConflictCommand(
    session: VcsSession,
    private val paths: List<String>,
    private val resolution: Resolution,
    onSuccess: () -> Unit,
) : VcsCommand(session, onSuccess), DropsRedo {
    override fun action(vcs: VcsService) = paths.forEach { vcs.resolve(it, resolution) }
    override val labelKey: String
        get() = if (resolution == Resolution.MINE) "command.ResolveConflictCommand.mine" else "command.ResolveConflictCommand.theirs"
    override fun getTargetName(): String = paths.joinToString()
}

class SetRemoteCommand(session: VcsSession, private val url: String, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.setRemote(url)
    override fun getTargetName(): String? = url
}

class FetchCommand(private val session: VcsSession, quiet: Boolean = false, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess, quiet) {
    override fun action(vcs: VcsService) = vcs.fetch(session.credentialFor(vcs))
    override fun getTargetName(): String? = null
}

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
    override fun getTargetName(): String? = null
}

class PushCommand(private val session: VcsSession, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.push(session.credentialFor(vcs))
    override fun getTargetName(): String? = null
}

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
    override fun getTargetName(): String = branch
}

class AbortMergeCommand(session: VcsSession, onSuccess: () -> Unit = {}) : VcsCommand(session, onSuccess) {
    override fun action(vcs: VcsService) = vcs.abortMerge()
    override fun getTargetName(): String? = null
}
