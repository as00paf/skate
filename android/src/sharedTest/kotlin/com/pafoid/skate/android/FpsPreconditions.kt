package com.pafoid.skate.android

data class DeviceConditions(
    val thermalStatus: Int,
    val powerSave: Boolean,
    val charging: Boolean,
    val foreground: String? = null,
    val pinned: List<String> = emptyList(),
)

class FpsPreconditions(private val ownPackage: String) {
    fun problems(conditions: DeviceConditions): List<String> = buildList {
        if (conditions.thermalStatus != THERMAL_NONE) add("thermal status ${conditions.thermalStatus} (throttled; 0 needed)")
        if (conditions.powerSave) add("battery saver on")
        if (conditions.charging) add(CHARGING)
        when (val front = conditions.foreground) {
            null, ownPackage -> Unit
            NOTHING_RESUMED -> add("no activity in front (expected $ownPackage)")
            else -> add("$front in front instead of $ownPackage")
        }
        conditions.pinned.forEach { add("$it in picture-in-picture over $ownPackage") }
    }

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

    fun run() = FpsRun(this)

    companion object {
        const val THERMAL_NONE = 0
        const val COOL_DOWN_MS = 180_000L
        const val POLL_MS = 5_000L

        const val NOTHING_RESUMED = ""

        const val CHARGING = "charging (unplug it: wireless adb)"

        private val RESUMED = listOf(
            Regex("""topResumedActivity=ActivityRecord\{\S+ \S+ ([\w.]+)/"""),
            Regex("""ResumedActivity: ActivityRecord\{\S+ \S+ ([\w.]+)/"""),
        )

        private val PINNED_TASK = Regex("""\bTask\{[^}]*\bA=\d+:([\w.]+)[^}]*\bmode=pinned\b""")

        fun pinnedPackages(dumpsys: String): List<String> =
            PINNED_TASK.findAll(dumpsys).map { it.groupValues[1] }.distinct().toList()

        fun foregroundPackage(dumpsys: String): String =
            RESUMED.firstNotNullOfOrNull { it.find(dumpsys)?.groupValues?.get(1) } ?: NOTHING_RESUMED
    }
}

class FpsRun internal constructor(private val preconditions: FpsPreconditions) {
    private val reasons = LinkedHashSet<String>()
    private var maxThermal = 0
    var samples = 0
        private set
    var charging = false
        private set

    val maxThermalStatus: Int get() = maxThermal

    var foreground: String? = null
        private set

    fun sample(conditions: DeviceConditions) {
        samples++
        maxThermal = maxOf(maxThermal, conditions.thermalStatus)
        charging = charging || conditions.charging
        conditions.foreground?.let { foreground = it }
        reasons += preconditions.problems(conditions).map { if (it.startsWith("thermal")) THERMAL_REASON else it }
    }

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
