package com.pafoid.skate.editor.loading

import com.pafoid.skate.editor.events.LoadingEvent

class LoadingStep(val labelKey: String, val weight: Float = 1f) {
    init {
        require(weight > 0f) { "weight must be > 0" }
    }
}

object LoadingProgress {
    fun overall(steps: List<LoadingStep>, stepIndex: Int, stepFraction: Float = 0f): Float {
        if (steps.isEmpty()) return 1f
        if (stepIndex >= steps.size) return 1f
        val total = steps.sumOf { it.weight.toDouble() }.toFloat()
        val done = steps.take(stepIndex.coerceAtLeast(0)).sumOf { it.weight.toDouble() }.toFloat()
        val current = steps[stepIndex.coerceAtLeast(0)].weight * stepFraction.coerceIn(0f, 1f)
        return ((done + current) / total).coerceIn(0f, 1f)
    }
}

class LoadingScreenState(private val showDelayMs: Long = SHOW_DELAY_MS) {
    var titleKey: String? = null
        private set
    var detail: String = ""
        private set
    var fraction: Float = 0f
        private set
    var stepKey: String? = null
        private set
    var stepDetail: String = ""
        private set
    var cancel: (() -> Unit)? = null
        private set
    private var startedAtMs = 0L
    private var showAtOnce = false

    val isActive: Boolean get() = titleKey != null

    fun apply(event: LoadingEvent, nowMs: Long) {
        when (event) {
            is LoadingEvent.Started -> {
                titleKey = event.titleKey
                detail = event.detail
                fraction = 0f
                stepKey = null
                stepDetail = ""
                startedAtMs = nowMs
                showAtOnce = event.showAtOnce
                cancel = event.cancel
            }
            is LoadingEvent.Progressed -> if (isActive) {
                fraction = maxOf(fraction, event.fraction.coerceIn(0f, 1f))
                stepKey = event.stepKey
                stepDetail = event.stepDetail
            }
            LoadingEvent.Finished -> {
                titleKey = null
                cancel = null
            }
        }
    }

    fun isVisible(nowMs: Long): Boolean = isActive && (showAtOnce || nowMs - startedAtMs >= showDelayMs)

    fun elapsedSeconds(nowMs: Long): Float = if (isActive) (nowMs - startedAtMs) / 1000f else 0f
}

private const val SHOW_DELAY_MS = 200L
