package com.pafoid.skate.android

object AmStart {
    private val STATUS = Regex("""^Status: (\w+)""", RegexOption.MULTILINE)
    private val ERROR = Regex("""^Error""", RegexOption.MULTILINE)

    fun launched(output: String): Boolean {
        if (ERROR.containsMatchIn(output)) return false
        return when (STATUS.find(output)?.groupValues?.get(1)) {
            "ok", "timeout" -> true
            else -> false
        }
    }
}
