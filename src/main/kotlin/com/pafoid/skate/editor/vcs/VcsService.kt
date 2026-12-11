package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.vcs.auth.GitCredential
import java.io.File

enum class ChangeKind { ADDED, MODIFIED, DELETED, UNTRACKED, CONFLICTING }

/** One changed file; [path] is relative to the project root, with `/` separators. */
data class FileChange(val path: String, val kind: ChangeKind)

data class VcsAuthor(val name: String, val email: String)

data class VcsCommit(
    val id: String,
    val message: String,
    val author: String,
    val timeMs: Long,
    val files: List<String>,
    /** Parent commit ids, first parent first (the Git log graph). */
    val parents: List<String> = emptyList(),
) {
    val shortId: String get() = id.take(7)
}

/** The local branches. [current] is null when HEAD is detached; [head] is then the checked-out commit id. */
data class VcsBranches(
    val current: String?,
    val local: List<String>,
    val tips: Map<String, String> = emptyMap(),
    val head: String? = null,
    val tracking: VcsTracking? = null,
) {
    val detached: Boolean get() = current == null && head != null
}

/** A remote, stored without credentials. */
data class VcsRemote(val name: String, val url: String)

data class VcsTracking(val remoteBranch: String, val ahead: Int, val behind: Int)

/** What a pull or a merge did. [CONFLICTS] leaves a merge in progress for the Conflicts dialog. */
enum class MergeOutcome { UP_TO_DATE, FAST_FORWARD, MERGED, CONFLICTS }

/** What merging [branch] into the current branch would do, worked out without touching the index or the files. */
data class MergePreview(
    val branch: String,
    val incoming: Int,
    val files: List<String>,
    val conflicts: List<String>,
    val fastForward: Boolean,
) {
    val upToDate: Boolean get() = incoming == 0
}

data class VcsMerge(val theirs: String, val message: String)

data class DiffLine(val kind: Kind, val text: String) {
    enum class Kind { HUNK, CONTEXT, ADDED, REMOVED }
}

sealed class FileDiff {
    abstract val path: String

    data class Text(override val path: String, val lines: List<DiffLine>) : FileDiff()

    /** A binary file: only its size before and after (null when it did not exist). */
    data class Binary(override val path: String, val oldSize: Long?, val newSize: Long?) : FileDiff()
}

enum class Resolution { MINE, THEIRS }

class VcsException(val messageKey: String, vararg val args: Any, cause: Throwable? = null) :
    Exception("$messageKey ${args.joinToString()}", cause)

/** Local Git operations on one project folder. Every call blocks, so callers run them off the frame ([VcsSession]). */
interface VcsService {
    fun isRepository(): Boolean

    fun init(author: VcsAuthor, firstMessage: String)

    /** Changed, untracked and conflicted files, in path order. Ignored files are left out. */
    fun status(): List<FileChange>

    fun diff(path: String): FileDiff

    /** The file as changed by [commitId] against that commit's first parent. */
    fun diffInCommit(commitId: String, path: String): FileDiff

    fun commit(message: String, paths: List<String>, author: VcsAuthor): String

    fun log(limit: Int, allBranches: Boolean = false): List<VcsCommit>

    fun branches(): VcsBranches

    fun createBranch(name: String, from: String? = null, checkout: Boolean = true)

    /** Switches to [name]; refused while tracked files have uncommitted changes. */
    fun checkout(name: String)

    /** Deletes [name]; refused for the current branch or a branch that is not merged. */
    fun deleteBranch(name: String)

    /** Puts [paths] back to the last commit; files that were never committed are deleted. */
    fun discard(paths: List<String>)

    fun resolve(path: String, resolution: Resolution)

    /** A conflicted file: our version (index stage 2) against theirs (stage 3), for a preview before resolving. */
    fun conflictDiff(path: String): FileDiff

    fun configuredAuthor(): VcsAuthor?

    fun remotes(): List<VcsRemote>

    /** Adds [name] or changes its URL. Refused when [url] holds credentials (strip them first, `RemoteUrls`). */
    fun setRemote(url: String, name: String = ORIGIN)

    /** Downloads the remote's commits; the working tree is not touched. */
    fun fetch(credential: GitCredential?)

    /** Fetch, then merge the current branch's remote branch (no rebase). */
    fun pull(credential: GitCredential?, author: VcsAuthor): MergeOutcome

    fun mergePreview(branch: String): MergePreview

    /** Merges [branch] into the current branch (fast-forward when possible; a clean merge commits with [author]). */
    fun merge(branch: String, author: VcsAuthor): MergeOutcome

    /** Puts the branch, the index and the files back to before the merge in progress; refused when none is. */
    fun abortMerge()

    fun mergeInProgress(): VcsMerge?

    /** Pushes the current branch and sets its upstream on the first push. */
    fun push(credential: GitCredential?)

    companion object {
        const val ORIGIN = "origin"
    }
}

fun interface VcsCloner {
    fun clone(url: String, into: File, credential: GitCredential?)
}
