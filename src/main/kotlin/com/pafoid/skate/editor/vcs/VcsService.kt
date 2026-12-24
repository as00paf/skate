package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.vcs.auth.GitCredential
import java.io.File

enum class ChangeKind { ADDED, MODIFIED, DELETED, UNTRACKED, CONFLICTING }

data class FileChange(val path: String, val kind: ChangeKind)

data class VcsAuthor(val name: String, val email: String)

data class VcsCommit(
    val id: String,
    val message: String,
    val author: String,
    val timeMs: Long,
    val files: List<String>,
    val parents: List<String> = emptyList(),
) {
    val shortId: String get() = id.take(7)
}

data class VcsBranches(
    val current: String?,
    val local: List<String>,
    val tips: Map<String, String> = emptyMap(),
    val head: String? = null,
    val tracking: VcsTracking? = null,
) {
    val detached: Boolean get() = current == null && head != null
}

data class VcsRemote(val name: String, val url: String)

data class VcsTracking(val remoteBranch: String, val ahead: Int, val behind: Int)

enum class MergeOutcome { UP_TO_DATE, FAST_FORWARD, MERGED, CONFLICTS }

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

    data class Binary(override val path: String, val oldSize: Long?, val newSize: Long?) : FileDiff()
}

enum class Resolution { MINE, THEIRS }

class VcsException(val messageKey: String, vararg val args: Any, cause: Throwable? = null) :
    Exception("$messageKey ${args.joinToString()}", cause)

interface VcsService {
    fun isRepository(): Boolean

    fun init(author: VcsAuthor, firstMessage: String)

    fun status(): List<FileChange>

    fun diff(path: String): FileDiff

    fun diffInCommit(commitId: String, path: String): FileDiff

    fun commit(message: String, paths: List<String>, author: VcsAuthor): String

    fun log(limit: Int, allBranches: Boolean = false): List<VcsCommit>

    fun branches(): VcsBranches

    fun createBranch(name: String, from: String? = null, checkout: Boolean = true)

    fun checkout(name: String)

    fun deleteBranch(name: String)

    fun discard(paths: List<String>)

    fun resolve(path: String, resolution: Resolution)

    fun conflictDiff(path: String): FileDiff

    fun configuredAuthor(): VcsAuthor?

    fun remotes(): List<VcsRemote>

    fun setRemote(url: String, name: String = ORIGIN)

    fun fetch(credential: GitCredential?)

    fun pull(credential: GitCredential?, author: VcsAuthor): MergeOutcome

    fun mergePreview(branch: String): MergePreview

    fun merge(branch: String, author: VcsAuthor): MergeOutcome

    fun abortMerge()

    fun mergeInProgress(): VcsMerge?

    fun push(credential: GitCredential?)

    companion object {
        const val ORIGIN = "origin"
    }
}

fun interface VcsCloner {
    fun clone(url: String, into: File, credential: GitCredential?)
}
