package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.vcs.auth.GitCredential
import java.io.File

/** How a file differs from the last commit. */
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
    /** Parent commit ids, first parent first (EDT-79: the Git log graph). */
    val parents: List<String> = emptyList(),
) {
    val shortId: String get() = id.take(7)
}

/**
 * The local branches. [current] is null when HEAD is detached; [head] is then the checked-out commit id. [tips] maps
 * each branch to the commit it points at (EDT-79: Git log labels and branch filter).
 */
data class VcsBranches(
    val current: String?,
    val local: List<String>,
    val tips: Map<String, String> = emptyMap(),
    val head: String? = null,
    /** How the current branch compares with its remote branch (EDT-60 phase 2); null without one. */
    val tracking: VcsTracking? = null,
) {
    val detached: Boolean get() = current == null && head != null
}

/** A remote, stored without credentials (EDT-60 §5). */
data class VcsRemote(val name: String, val url: String)

/** The current branch's remote branch (e.g. `origin/main`) and how many commits each side has that the other lacks. */
data class VcsTracking(val remoteBranch: String, val ahead: Int, val behind: Int)

/** What a pull or a merge did. [CONFLICTS] leaves a merge in progress for the Conflicts dialog. */
enum class MergeOutcome { UP_TO_DATE, FAST_FORWARD, MERGED, CONFLICTS }

/**
 * EDT-83: what merging [branch] into the current branch would do, worked out without touching the index or the files.
 * [incoming] commits of [branch] the current branch lacks; [files] they change since the common base; [conflicts] the
 * files that would conflict (in-memory merge); [fastForward] when the current branch has nothing of its own.
 */
data class MergePreview(
    val branch: String,
    val incoming: Int,
    val files: List<String>,
    val conflicts: List<String>,
    val fastForward: Boolean,
) {
    val upToDate: Boolean get() = incoming == 0
}

/** EDT-83: a merge in progress (conflicts to resolve, or resolved and not committed): [theirs] is what is merged in. */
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

/** Which side wins when a conflicted file is resolved as a whole (EDT-60 §7.2, human decision). */
enum class Resolution { MINE, THEIRS }

/**
 * A refused or failed Git action. [messageKey] is a string key (`vcs.error.*`) shown to the user with [args].
 */
class VcsException(val messageKey: String, vararg val args: Any, cause: Throwable? = null) :
    Exception("$messageKey ${args.joinToString()}", cause)

/**
 * EDT-60: local Git operations on one project folder. Every call blocks, so callers run them off the frame
 * ([VcsSession]). Paths are relative to the project root with `/` separators. Refusals throw [VcsException].
 */
interface VcsService {
    fun isRepository(): Boolean

    /** Creates the repository, writes `.gitignore` and `.gitattributes` (§4, §6) and makes a first commit. */
    fun init(author: VcsAuthor, firstMessage: String)

    /** Changed, untracked and conflicted files, in path order. Ignored files are left out. */
    fun status(): List<FileChange>

    /** The working-tree file against the last commit. */
    fun diff(path: String): FileDiff

    /** The file as changed by [commitId] against that commit's first parent. */
    fun diffInCommit(commitId: String, path: String): FileDiff

    /** Commits exactly [paths] (additions, edits and deletions) and returns the commit id. */
    fun commit(message: String, paths: List<String>, author: VcsAuthor): String

    /** The current branch's history, newest first; with [allBranches], the history of every local branch. */
    fun log(limit: Int, allBranches: Boolean = false): List<VcsCommit>

    fun branches(): VcsBranches

    /** Creates [name] from [from], a branch or commit id (null: the current commit); with [checkout], switches to it. */
    fun createBranch(name: String, from: String? = null, checkout: Boolean = true)

    /** Switches to [name]; refused while tracked files have uncommitted changes. */
    fun checkout(name: String)

    /** Deletes [name]; refused for the current branch or a branch that is not merged. */
    fun deleteBranch(name: String)

    /** Puts [paths] back to the last commit; files that were never committed are deleted. */
    fun discard(paths: List<String>)

    /** Resolves a conflicted file as a whole: keep our version or take theirs, then mark it resolved. */
    fun resolve(path: String, resolution: Resolution)

    /** A conflicted file: our version (index stage 2) against theirs (stage 3), for a preview before resolving. */
    fun conflictDiff(path: String): FileDiff

    /** The author from Git's own configuration, when it has one. */
    fun configuredAuthor(): VcsAuthor?

    /** The remotes, stored without credentials. */
    fun remotes(): List<VcsRemote>

    /** Adds [name] or changes its URL. Refused when [url] holds credentials (strip them first, `RemoteUrls`). */
    fun setRemote(url: String, name: String = ORIGIN)

    /** Downloads the remote's commits; the working tree is not touched. */
    fun fetch(credential: GitCredential?)

    /**
     * Fetch, then merge the current branch's remote branch (no rebase). Refused while tracked files have uncommitted
     * changes. A merge commit uses [author]. On conflicts, scenes, prefabs, `.meta` and project files are put back to
     * our version on disk (still conflicted in Git) so nothing loads conflict markers (EDT-60 §7.2).
     */
    fun pull(credential: GitCredential?, author: VcsAuthor): MergeOutcome

    /** EDT-83: what merging [branch] into the current branch would do; read-only. */
    fun mergePreview(branch: String): MergePreview

    /**
     * EDT-83: merges [branch] into the current branch (fast-forward when possible; a clean merge commits with
     * [author]). Refused while tracked files have uncommitted changes, while a merge is in progress, on a detached
     * HEAD, and when the merge would overwrite an untracked file. Conflicts are handled as in [pull].
     */
    fun merge(branch: String, author: VcsAuthor): MergeOutcome

    /** EDT-83: puts the branch, the index and the files back to before the merge in progress; refused when none is. */
    fun abortMerge()

    /** EDT-83: the merge in progress, or null. */
    fun mergeInProgress(): VcsMerge?

    /** Pushes the current branch and sets its upstream on the first push. A non-fast-forward is refused: "Pull first". */
    fun push(credential: GitCredential?)

    companion object {
        const val ORIGIN = "origin"
    }
}

/** Copies a remote repository into a new folder (EDT-60 phase 2: Clone, used by the project wizard, EDT-59). */
fun interface VcsCloner {
    fun clone(url: String, into: File, credential: GitCredential?)
}
