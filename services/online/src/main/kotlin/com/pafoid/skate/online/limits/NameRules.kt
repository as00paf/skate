package com.pafoid.skate.online.limits

/** Result of [NameRules.check]: the cleaned name, or why it is refused (shown to the player). */
sealed interface NameCheck {
    data class Ok(val name: String) : NameCheck

    data class Invalid(val reason: String) : NameCheck
}

/**
 * Display names: 3 to 16 characters (letters, digits, space, `_ - .`), trimmed, inner spaces collapsed, and not
 * containing a blocked word. Blocked words are matched without case, separators or common digit substitutions,
 * so `B.a-d W0rd` matches `badword`.
 */
class NameRules(blocked: Collection<String>) {
    private val blocked = blocked.map(::fold).filter { it.isNotEmpty() }

    fun check(raw: String): NameCheck {
        val name = raw.trim().replace(SPACES, " ")
        return when {
            name.length < MIN || name.length > MAX -> NameCheck.Invalid("A name has $MIN to $MAX characters.")
            name.any { !it.isLetterOrDigit() && it !in ALLOWED } ->
                NameCheck.Invalid("A name has only letters, digits, spaces and _ - .")
            fold(name).let { f -> blocked.any { it in f } } -> NameCheck.Invalid("This name is not allowed.")
            else -> NameCheck.Ok(name)
        }
    }

    companion object {
        const val MIN = 3
        const val MAX = 16
        private const val ALLOWED = " _-."
        private val SPACES = Regex("\\s+")
        private val LEET = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't', '8' to 'b')

        /** Lower case, digits read as letters, everything but letters dropped. */
        fun fold(s: String): String =
            s.lowercase().map { LEET[it] ?: it }.filter { it.isLetter() }.joinToString("")

        /** The blocklist file in the service's resources: one word per line, `#` starts a comment. */
        fun fromResource(path: String = "/names-blocklist.txt"): NameRules {
            val text = NameRules::class.java.getResourceAsStream(path)?.use { it.readBytes().decodeToString() } ?: ""
            return NameRules(text.lines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() })
        }
    }
}
