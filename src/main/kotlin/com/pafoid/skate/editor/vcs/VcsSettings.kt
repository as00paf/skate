package com.pafoid.skate.editor.vcs

import kotlinx.serialization.Serializable

@Serializable
enum class GitLineEndings { AUTO, LF }

@Serializable
data class VcsSettings(
    val authorName: String = "",
    val authorEmail: String = "",
    val defaultBranch: String = DEFAULT_BRANCH,
    val autoFetchMinutes: Int = 0,
    val lineEndings: GitLineEndings = GitLineEndings.AUTO,
) {
    val initialBranch: String get() = defaultBranch.trim().takeIf { branchNameProblem(it) == null } ?: DEFAULT_BRANCH

    fun sanitized(): VcsSettings = copy(
        authorName = authorName.trim(),
        authorEmail = authorEmail.trim(),
        defaultBranch = initialBranch,
        autoFetchMinutes = autoFetchMinutes.coerceIn(0, MAX_AUTO_FETCH_MINUTES),
    )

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

        fun branchNameProblem(name: String): String? {
            val ok = name.isNotEmpty() && name != "@" && !forbidden.containsMatchIn(name) &&
                name.none { it.code < 32 || it.code == 127 } &&
                !name.startsWith("-") && !name.startsWith("/") && !name.endsWith("/") && !name.endsWith(".") &&
                name.split('/').none { it.startsWith(".") || it.endsWith(".lock") }
            return if (ok) null else "settings.editor.vcs.default_branch.invalid"
        }
    }
}
