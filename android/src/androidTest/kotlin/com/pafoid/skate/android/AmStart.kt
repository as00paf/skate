package com.pafoid.skate.android

/**
 * Reads the output of `am start -W`. `Status: timeout` only means the activity did not report its first frame within
 * the activity manager's wait, which a cold emulator often misses while it compiles and loads the APK: the launch
 * still went through, so callers check the process and its log instead. A refused launch prints an `Error` line.
 */
object AmStart {
    private val STATUS = Regex("""^Status: (\w+)""", RegexOption.MULTILINE)
    private val ERROR = Regex("""^Error""", RegexOption.MULTILINE)

    /** Whether the launch went through: status `ok`, or `timeout`, and no error line. */
    fun launched(output: String): Boolean {
        if (ERROR.containsMatchIn(output)) return false
        return when (STATUS.find(output)?.groupValues?.get(1)) {
            "ok", "timeout" -> true
            else -> false
        }
    }
}
