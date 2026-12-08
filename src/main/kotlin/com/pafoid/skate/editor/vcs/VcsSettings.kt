package com.pafoid.skate.editor.vcs

import kotlinx.serialization.Serializable

/** EDT-105: how Initialize writes `.gitattributes`: Git's own detection, or LF for every text file. */
@Serializable
enum class GitLineEndings { AUTO, LF }

/**
 * EDT-105: the Git settings of Editor Settings › Version Control (EDT-60, EDT-79), saved in `editor.config`.
 *
 * - [authorName] / [authorEmail]: who new commits are by. Blank means Git's own `user.name` / `user.email`, then the
 *   OS user name.
 * - [defaultBranch]: the first branch of Initialize Repository and of new projects.
 * - [autoFetchMinutes]: fetch `origin` in the background every so many minutes, 0 = never.
 * - [lineEndings]: the `* text` rule Initialize writes in `.gitattributes` (scenes, prefabs and `.meta` are always LF).
 */
@Serializable
data class VcsSettings(
    val authorName: String = "",
    val authorEmail: String = "",
    val defaultBranch: String = DEFAULT_BRANCH,
    val autoFetchMinutes: Int = 0,
    val lineEndings: GitLineEndings = GitLineEndings.AUTO,
) {
    /** The branch Initialize creates: [defaultBranch], or `main` when it is not a valid branch name. */
    val initialBranch: String get() = defaultBranch.trim().takeIf { branchNameProblem(it) == null } ?: DEFAULT_BRANCH

    /** Trimmed text, a valid branch and an interval in range: what Save stores. */
    fun sanitized(): VcsSettings = copy(
        authorName = authorName.trim(),
        authorEmail = authorEmail.trim(),
        defaultBranch = initialBranch,
        autoFetchMinutes = autoFetchMinutes.coerceIn(0, MAX_AUTO_FETCH_MINUTES),
    )

    /**
     * The author of a new commit: each of name and email from these settings when filled, else from [configured]
     * (Git's own config), else from [osUser].
     */
    fun author(configured: VcsAuthor?, osUser: String? = System.getProperty("user.name")): VcsAuthor {
        val user = osUser?.takeIf { it.isNotBlank() } ?: "Skate"
        val name = authorName.trim().ifEmpty { configured?.name?.takeIf { it.isNotBlank() } ?: user }
        val email = authorEmail.trim().ifEmpty { configured?.email?.takeIf { it.isNotBlank() } ?: "$user@users.noreply.skate" }
        return VcsAuthor(name, email)
    }

    companion object {
        const val DEFAULT_BRANCH = "main"
        const val MAX_AUTO_FETCH_MINUTES = 120

        private val forbidden = Regex("""[\s~^:?*\[\\]|\.\.|@\{|//""")

        /** The string key saying why [name] is not a valid Git branch name (`git check-ref-format`), or null. */
        fun branchNameProblem(name: String): String? {
            val ok = name.isNotEmpty() && name != "@" && !forbidden.containsMatchIn(name) &&
                name.none { it.code < 32 || it.code == 127 } &&
                !name.startsWith("-") && !name.startsWith("/") && !name.endsWith("/") && !name.endsWith(".") &&
                name.split('/').none { it.startsWith(".") || it.endsWith(".lock") }
            return if (ok) null else "settings.editor.vcs.default_branch.invalid"
        }
    }
}
