package com.pafoid.skate.android

/**
 * The phone's state that changes a frame-rate result: a phone past thermal status 0 throttles (the Pixel 8
 * Pro reaches status 1 about 30 s into the Showcase and its fps halves), battery saver caps the clocks, and another
 * app in front takes the GPU or stops our frames. [foreground] is the package of the resumed activity, null when it
 * was not read (reading it runs `dumpsys`, too costly to do every second of a measurement). [charging] does not make
 * a run invalid, but it changes results: it is recorded beside them.
 */
data class DeviceConditions(
    val thermalStatus: Int,
    val powerSave: Boolean,
    val charging: Boolean,
    val foreground: String? = null,
)

/**
 * Whether a device fps run is comparable: thermal status 0, power save off and [ownPackage] in front. A run that is
 * not records its frame rate and the reasons ([FpsRun.invalidReasons]) instead of failing the fps check.
 */
class FpsPreconditions(private val ownPackage: String) {
    /** Why [conditions] make an fps run not comparable; empty when they do not. */
    fun problems(conditions: DeviceConditions): List<String> = buildList {
        if (conditions.thermalStatus != THERMAL_NONE) add("thermal status ${conditions.thermalStatus} (throttled; 0 needed)")
        if (conditions.powerSave) add("battery saver on")
        when (val front = conditions.foreground) {
            null, ownPackage -> Unit
            NOTHING_RESUMED -> add("no activity in front (expected $ownPackage)")
            else -> add("$front in front instead of $ownPackage")
        }
    }

    /**
     * Waits up to [timeoutMs] for the phone to cool to thermal status 0, reading it with [read] every [pollMs], and
     * returns what is still wrong (empty: ready). Battery saver does not turn itself off: it ends the wait at once.
     * [now] and [sleep] are the clock, replaced in tests.
     */
    fun awaitReady(
        read: () -> DeviceConditions,
        timeoutMs: Long = COOL_DOWN_MS,
        pollMs: Long = POLL_MS,
        now: () -> Long = System::currentTimeMillis,
        sleep: (Long) -> Unit = Thread::sleep,
    ): List<String> {
        val end = now() + timeoutMs
        while (true) {
            val conditions = read()
            val problems = problems(conditions)
            if (problems.isEmpty() || conditions.powerSave || now() >= end) return problems
            sleep(pollMs)
        }
    }

    /** A new measurement's record of the conditions sampled during it. */
    fun run() = FpsRun(this)

    companion object {
        /** `PowerManager.THERMAL_STATUS_NONE`. */
        const val THERMAL_NONE = 0
        const val COOL_DOWN_MS = 180_000L
        const val POLL_MS = 5_000L

        /** [DeviceConditions.foreground] when it was read and no resumed activity was found. */
        const val NOTHING_RESUMED = ""

        private val RESUMED = listOf(
            Regex("""topResumedActivity=ActivityRecord\{\S+ \S+ ([\w.]+)/"""),
            Regex("""ResumedActivity: ActivityRecord\{\S+ \S+ ([\w.]+)/"""),
        )

        /**
         * The resumed activity's package in `dumpsys activity activities` output: `topResumedActivity=` (Android 10
         * and later), else `ResumedActivity:` / `mResumedActivity:`; [NOTHING_RESUMED] when no activity is resumed (or
         * the output has a format this does not know, which must not pass for our app in front).
         */
        fun foregroundPackage(dumpsys: String): String =
            RESUMED.firstNotNullOfOrNull { it.find(dumpsys)?.groupValues?.get(1) } ?: NOTHING_RESUMED
    }
}

/** The conditions sampled during one measurement; the run is valid when none of them had a problem. */
class FpsRun internal constructor(private val preconditions: FpsPreconditions) {
    private val reasons = LinkedHashSet<String>()
    private var maxThermal = 0
    var samples = 0
        private set
    var charging = false
        private set

    fun sample(conditions: DeviceConditions) {
        samples++
        maxThermal = maxOf(maxThermal, conditions.thermalStatus)
        charging = charging || conditions.charging
        reasons += preconditions.problems(conditions).map { if (it.startsWith("thermal")) THERMAL_REASON else it }
    }

    /** Why the run is not comparable, each reason once; empty when it is. A run nothing was sampled in is not. */
    val invalidReasons: List<String>
        get() = if (samples == 0) {
            listOf("the device state was not sampled")
        } else {
            reasons.map { if (it == THERMAL_REASON) "thermal status reached $maxThermal (throttled; 0 needed)" else it }
        }

    val valid: Boolean get() = invalidReasons.isEmpty()

    private companion object {
        const val THERMAL_REASON = "thermal"
    }
}
