package com.pafoid.skate.android

/**
 * The phone's state that changes a frame-rate result: a phone past thermal status 0 throttles (the Pixel 8
 * Pro reaches status 1 about 30 s into the Showcase and its fps halves), battery saver caps the clocks, and another
 * app in front takes the GPU or stops our frames, and charging heats the battery beside the SoC (a USB-charging Pixel 8
 * Pro measured 22.4 fps where a cool unplugged one held 34). [foreground] is the package of the resumed
 * activity, null when it was not read (reading it runs `dumpsys`, too costly to do every second of a measurement).
 */
data class DeviceConditions(
    val thermalStatus: Int,
    val powerSave: Boolean,
    val charging: Boolean,
    val foreground: String? = null,
)

/**
 * Whether a device fps run is comparable: thermal status 0, power save off, not charging and [ownPackage] in front. A
 * run that is not records its frame rate and the reasons ([FpsRun.invalidReasons]) instead of failing the fps check:
 * its fps is "not valid". A phone measures on wireless adb (docs/android.md), where it does not charge.
 */
class FpsPreconditions(private val ownPackage: String) {
    /** Why [conditions] make an fps run not comparable; empty when they do not. */
    fun problems(conditions: DeviceConditions): List<String> = buildList {
        if (conditions.thermalStatus != THERMAL_NONE) add("thermal status ${conditions.thermalStatus} (throttled; 0 needed)")
        if (conditions.powerSave) add("battery saver on")
        if (conditions.charging) add(CHARGING)
        when (val front = conditions.foreground) {
            null, ownPackage -> Unit
            NOTHING_RESUMED -> add("no activity in front (expected $ownPackage)")
            else -> add("$front in front instead of $ownPackage")
        }
    }

    /**
     * Waits up to [timeoutMs] for the phone to cool to thermal status 0, reading it with [read] every [pollMs], and
     * returns what is still wrong (empty: ready). Battery saver and charging do not stop by themselves: either ends the
     * wait at once.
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
            if (problems.isEmpty() || conditions.powerSave || conditions.charging || now() >= end) return problems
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

        /** The problem a charging phone has: unplug it (wireless adb) to measure. */
        const val CHARGING = "charging (unplug it: wireless adb)"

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

    /** The highest thermal status sampled (0 none .. 6 shutdown). */
    val maxThermalStatus: Int get() = maxThermal

    /** The resumed activity's package the last time it was read; null while it was not. */
    var foreground: String? = null
        private set

    fun sample(conditions: DeviceConditions) {
        samples++
        maxThermal = maxOf(maxThermal, conditions.thermalStatus)
        charging = charging || conditions.charging
        conditions.foreground?.let { foreground = it }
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
