package com.pafoid.skate.android

import android.content.pm.ApplicationInfo
import android.os.BatteryManager
import android.os.PowerManager
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.android.game.MobileGraphics
import com.pafoid.skate.android.host.AdpfFrameHint
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.graph.PassTimings
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.shadow.ShadowSettings

/**
 * Records a running game's frame rate: frame times taken on the frame thread after each present, the render passes'
 * times, and a sampling profile of the frame thread. [frame] runs on the frame thread every frame; [measure] on the
 * test thread logs `<label> fps`, `<label> update` and `<label> profile` lines, the device record (docs/android.md).
 */
class FrameRateProbe(private val label: String) {
    /** [invalidReasons]: why the run is not comparable ([FpsPreconditions]); empty when it is. */
    class Result(val fps: Double, val gles32: Boolean, val invalidReasons: List<String>) {
        val valid: Boolean get() = invalidReasons.isEmpty()
    }

    private val times = LongArray(MAX_FRAMES)
    @Volatile private var frames = 0
    @Volatile private var recording = false
    @Volatile private var size = ""
    @Volatile private var backend = ""
    @Volatile private var gles32 = false
    @Volatile private var frameThread: Thread? = null
    private val timings = PassTimings()
    private val cpuSum = HashMap<String, Long>()
    private val gpuSum = HashMap<String, Long>()
    private var timed = 0
    private var updateSum = 0L

    /**
     * Lets go of the frame thread once the game has closed: ART keeps a finished thread's runnable, and the player's
     * reaches the host, its game loop and the whole engine.
     */
    fun release() {
        frameThread = null
    }

    fun frame(frame: EngineGame.Frame) {
        if (frameThread == null) {
            frameThread = Thread.currentThread()
            size = "${frame.width}x${frame.height}"
            backend = "${frame.device.caps.backend} (${frame.device.caps.version})"
            gles32 = (GlesVersion.parse(frame.device.caps.version) ?: GlesVersion.MINIMUM) >= GlesVersion.FULL
        }
        if (!recording || frames >= MAX_FRAMES) return
        times[frames] = System.nanoTime()
        sumTimings(frame)
        frames++
    }

    /**
     * Waits [warmupMs] (terrain streaming and shader warm-up settle), records frames for [measureMs], then samples the
     * frame thread's stack for [PROFILE_MS]. The phone's state is sampled at the measurement's ends (with the app in
     * front) and every second of it (thermal status, battery saver): a run it makes not comparable reports why.
     */
    fun measure(warmupMs: Long = WARMUP_MS, measureMs: Long = MEASURE_MS): Result {
        check(frameThread != null) { "no frame yet" }
        Thread.sleep(warmupMs)
        val run = FpsPreconditions(DeviceState.ownPackage).run()
        run.sample(DeviceState.read(withForeground = true))
        // Frames first, then the profile: sampling suspends the frame thread to walk its stack, and that costs frames
        recording = true
        val end = System.nanoTime() + measureMs * 1_000_000L
        while (true) {
            val left = (end - System.nanoTime()) / 1_000_000L
            if (left <= 0) break
            Thread.sleep(minOf(left, STATE_SAMPLE_MS))
            run.sample(DeviceState.read())
        }
        recording = false
        run.sample(DeviceState.read(withForeground = true))
        Thread.sleep(SETTLE_MS)
        val profile = sample(PROFILE_MS)
        val count = frames.coerceAtMost(MAX_FRAMES)
        check(count >= 2) { "$label: frames were recorded ($count)" }

        val intervals = (1 until count).map { (times[it] - times[it - 1]) / 1e6 }.sorted()
        val seconds = (times[count - 1] - times[0]) / 1e9
        val fps = (count - 1) / seconds
        val p50 = intervals[intervals.size / 2]
        val p95 = intervals[(intervals.size * 95 / 100).coerceAtMost(intervals.size - 1)]
        Log.i(
            PlayerActivity.TAG,
            "%s fps: %.1f avg over %.1f s, frame p50 %.1f ms, p95 %.1f ms, %s on %s; tier %s (shadow %s, msaa %d, post %s)"
                .format(
                    label, fps, seconds, p50, p95, size, backend, MobileGraphics.TIER,
                    ShadowSettings.quality, MsaaSettings.samples, PostProcessConfig.shared.quality,
                ),
        )
        Log.i(PlayerActivity.TAG, "$label device: ${deviceState()}")
        val reasons = run.invalidReasons
        if (reasons.isEmpty()) {
            Log.i(
                PlayerActivity.TAG,
                "$label fps run valid: thermal 0, battery saver off, app in front " +
                    "(${run.samples} samples, charging ${run.charging})",
            )
        } else {
            Log.w(
                PlayerActivity.TAG,
                "$label fps run invalid: ${reasons.joinToString("; ")} (charging ${run.charging})",
            )
        }
        Log.i(
            PlayerActivity.TAG,
            "%s update %.1f ms per frame (systems + passes); passes (ms per frame): %s"
                .format(label, updateSum / 1e6 / timed.coerceAtLeast(1), passReport()),
        )
        // One line per section: logcat cuts a line at about 4 KB
        profile.lines().forEach { Log.i(PlayerActivity.TAG, "$label profile: $it") }
        return Result(fps, gles32, reasons)
    }

    /** Runs differ with the phone's temperature and power: a throttled or battery-saving run is not comparable. */
    private fun deviceState(): String {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val power = context.getSystemService(PowerManager::class.java)
        val battery = context.getSystemService(BatteryManager::class.java)
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        return "thermal status ${power.currentThermalStatus} (0 none .. 6 shutdown), headroom %.2f, power save %s, charging %s, battery %d%%, debuggable %s, frame hint session %s"
            .format(
                power.getThermalHeadroom(0), power.isPowerSaveMode, battery.isCharging,
                battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY), debuggable, AdpfFrameHint.active,
            )
    }

    /** Per-pass CPU (submit) and GPU (timer query, when the driver has one) times, summed over the run. */
    private fun sumTimings(frame: EngineGame.Frame) {
        val graph = frame.engine.renderer.renderGraph
        graph.readTimings(timings)
        val passes = graph.info().passes
        for (i in passes.indices) {
            if (i >= timings.cpuNs.size) break
            val id = passes[i].id
            if (timings.cpuNs[i] > 0) cpuSum[id] = (cpuSum[id] ?: 0L) + timings.cpuNs[i]
            if (timings.gpuNs[i] > 0) gpuSum[id] = (gpuSum[id] ?: 0L) + timings.gpuNs[i]
        }
        updateSum += frame.updateNs
        timed++
    }

    private fun passReport(): String {
        val n = timed.coerceAtLeast(1)
        return cpuSum.keys.union(gpuSum.keys).sortedByDescending { maxOf(cpuSum[it] ?: 0L, gpuSum[it] ?: 0L) }
            .joinToString {
                "%s cpu %.1f gpu %s".format(
                    it, (cpuSum[it] ?: 0L) / 1e6 / n, gpuSum[it]?.let { g -> "%.1f".format(g / 1e6 / n) } ?: "-",
                )
            }
    }

    /**
     * The share of samples each engine method is on the frame thread's stack (inclusive) and on top of it (self, any
     * package), each top frame with the nearest engine frame under it (caller:line), and the share each system has
     * (the first engine class called from `SystemManager`, inclusive).
     */
    private fun sample(ms: Long): String {
        val thread = checkNotNull(frameThread)
        val inclusive = HashMap<String, Int>()
        val self = HashMap<String, Int>()
        val selfByCaller = HashMap<String, Int>()
        val bySystem = HashMap<String, Int>()
        var samples = 0
        val end = System.nanoTime() + ms * 1_000_000L
        while (System.nanoTime() < end) {
            val stack = thread.stackTrace
            if (stack.isNotEmpty()) {
                samples++
                val top = stack[0].let { "${it.className}.${it.methodName}" }
                self.merge(top, 1, Int::plus)
                val caller = stack.asSequence().drop(1).firstOrNull { it.className.startsWith(ENGINE_PACKAGE) }
                    ?.let { "${it.className.removePrefix(ENGINE_PACKAGE)}.${it.methodName}:${it.lineNumber}" }
                selfByCaller.merge("$top <- $caller", 1, Int::plus)
                stack.asSequence().filter { it.className.startsWith(ENGINE_PACKAGE) }
                    .map { "${it.className.removePrefix(ENGINE_PACKAGE)}.${it.methodName}" }.distinct()
                    .forEach { inclusive.merge(it, 1, Int::plus) }
                systemOf(stack)?.let { bySystem.merge(it, 1, Int::plus) }
            }
            Thread.sleep(SAMPLE_MS)
        }
        fun top(counts: Map<String, Int>, n: Int) = counts.entries.sortedByDescending { it.value }.take(n)
            .joinToString { "${it.key} ${it.value * 100 / samples.coerceAtLeast(1)}%" }
        return "$samples samples; inclusive: ${top(inclusive, PROFILE_LINES)}\nself: ${top(self, PROFILE_LINES / 2)}\n" +
            "self by engine caller: ${top(selfByCaller, PROFILE_LINES / 2)}\nby system: ${top(bySystem, PROFILE_LINES / 2)}"
    }

    /** The first engine class the deepest `SystemManager` frame calls, without its nested or lambda suffix. */
    private fun systemOf(stack: Array<StackTraceElement>): String? {
        val manager = stack.indexOfFirst { it.className.endsWith(".SystemManager") }
        if (manager <= 0) return null
        for (i in manager - 1 downTo 0) {
            val name = stack[i].className
            if (name.startsWith(ENGINE_PACKAGE) && !name.contains(".SystemManager")) {
                return name.substringAfterLast('.').substringBefore('$')
            }
        }
        return null
    }

    private companion object {
        const val WARMUP_MS = 10_000L
        const val MEASURE_MS = 15_000L
        const val SETTLE_MS = 200L
        const val PROFILE_MS = 10_000L
        const val MAX_FRAMES = 4_096
        const val SAMPLE_MS = 5L
        const val STATE_SAMPLE_MS = 1_000L
        const val PROFILE_LINES = 60
        const val ENGINE_PACKAGE = "com.pafoid.skate."
    }
}
