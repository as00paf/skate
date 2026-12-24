package com.pafoid.skate.editor.ui.windows.rendergraph

import com.pafoid.skate.engine.render.graph.PassTimings
import com.pafoid.skate.engine.render.graph.RenderGraphInfo
import kotlin.math.exp

class PassTimingStats {
    var size = 0
        private set
    private var gpuMs = FloatArray(0)
    private var cpuMs = FloatArray(0)
    private var gpuHistory = Array(0) { FloatArray(HISTORY) }
    private var cpuHistory = Array(0) { FloatArray(HISTORY) }

    var historyOffset = 0
        private set
    var historyCount = 0
        private set

    var frameGpuMs = -1f
        private set
    var frameCpuMs = 0f
        private set

    fun update(info: RenderGraphInfo, timings: PassTimings, dtSeconds: Float) {
        val n = info.passes.size
        if (n != size) reset(n)
        val a = (1f - exp(-dtSeconds / SMOOTHING_SECONDS)).coerceIn(0f, 1f)
        for (i in 0 until minOf(n, timings.size)) {
            gpuMs[i] = smooth(gpuMs[i], timings.gpuNs[i], a)
            cpuMs[i] = smooth(cpuMs[i], timings.cpuNs[i], a)
            gpuHistory[i][historyOffset] = toMs(timings.gpuNs[i]).coerceAtLeast(0f)
            cpuHistory[i][historyOffset] = toMs(timings.cpuNs[i]).coerceAtLeast(0f)
        }
        historyOffset = (historyOffset + 1) % HISTORY
        historyCount = minOf(historyCount + 1, HISTORY)
        frameGpuMs = if (timings.frameGpuNs < 0) -1f else smoothValue(frameGpuMs, toMs(timings.frameGpuNs), a)
        frameCpuMs = smoothValue(frameCpuMs, toMs(timings.frameCpuNs), a)
    }

    fun reset(passCount: Int) {
        size = passCount
        gpuMs = FloatArray(passCount) { -1f }
        cpuMs = FloatArray(passCount) { -1f }
        gpuHistory = Array(passCount) { FloatArray(HISTORY) }
        cpuHistory = Array(passCount) { FloatArray(HISTORY) }
        historyOffset = 0
        historyCount = 0
        frameGpuMs = -1f
        frameCpuMs = 0f
    }

    fun gpuMs(i: Int): Float = gpuMs.getOrElse(i) { -1f }
    fun cpuMs(i: Int): Float = cpuMs.getOrElse(i) { -1f }

    fun gpuHistory(i: Int): FloatArray = gpuHistory[i]
    fun cpuHistory(i: Int): FloatArray = cpuHistory[i]

    fun average(history: FloatArray): Float =
        if (historyCount == 0) 0f else samples(history).sum() / historyCount

    fun max(history: FloatArray): Float = samples(history).maxOrNull() ?: 0f

    private fun samples(history: FloatArray): List<Float> =
        if (historyCount < HISTORY) history.take(historyCount) else history.toList()

    fun share(info: RenderGraphInfo, i: Int): Float {
        val pass = info.passes.getOrNull(i) ?: return -1f
        if (!pass.enabled || pass.onDemand) return -1f
        val useGpu = frameGpuMs > 0f && gpuMs(i) >= 0f
        val value = if (useGpu) gpuMs(i) else cpuMs(i)
        val total = if (useGpu) frameGpuMs else frameCpuMs
        return if (value < 0f || total <= 0f) -1f else (value / total).coerceIn(0f, 1f)
    }

    private fun smooth(current: Float, ns: Long, a: Float): Float =
        if (ns < 0) -1f else smoothValue(current, toMs(ns), a)

    private fun smoothValue(current: Float, target: Float, a: Float): Float =
        if (current < 0f) target else current + (target - current) * a

    enum class BudgetLevel { LOW, MEDIUM, HIGH }

    companion object {
        const val HISTORY = 120
        const val SMOOTHING_SECONDS = 0.5f / 3f
        const val FRAME_BUDGET_MS = 1000f / 60f

        fun toMs(ns: Long): Float = ns / 1_000_000f

        fun budgetLevel(ms: Float, budgetMs: Float = FRAME_BUDGET_MS): BudgetLevel = when {
            ms > budgetMs * 0.5f -> BudgetLevel.HIGH
            ms > budgetMs * 0.25f -> BudgetLevel.MEDIUM
            else -> BudgetLevel.LOW
        }

        fun format(ms: Float): String = if (ms < 0f) DASH else "%.2f ms".format(ms)

        const val DASH = "—"
    }
}
