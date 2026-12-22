package com.pafoid.skate.engine.environment

/**
 * Rendering and buoyancy read the same clock, so what floats is what you see. In Play `time = ticks × fixedDt`,
 * identical on every machine; in edit mode it advances only while [animateInEditor] is on; paused, it freezes (no
 * catch-up).
 */
class EnvironmentClock {
    /** 0 in edit mode. */
    var ticks = 0L
        private set

    var animationTime = 0f
        private set

    var fixedDt = 0f
        private set

    /** While a replay plays: the recorded [renderTime] shown instead of the live one; NaN otherwise. */
    var replayTime = Float.NaN

    private var wasRunning = false
    private var frozen = false

    /** The system manager's interpolation factor, 0..1. */
    var stepAlpha: () -> Float = { 0f }

    fun step(fixedDt: Float, running: Boolean, animateInEditor: Boolean) {
        this.fixedDt = fixedDt
        if (running != wasRunning) {
            // Every Play run replays the same waves
            ticks = 0
            animationTime = 0f
            wasRunning = running
        }
        frozen = !running && !animateInEditor
        when {
            running -> { ticks++; animationTime = ticks * fixedDt }
            frozen -> animationTime = 0f
            else -> animationTime += fixedDt
        }
    }

    /** The last step plus the interpolated part of the next. */
    fun renderTime(): Float = when {
        !replayTime.isNaN() -> replayTime
        frozen || fixedDt == 0f -> animationTime
        else -> animationTime + stepAlpha().coerceIn(0f, 1f) * fixedDt
    }

    fun reset() {
        ticks = 0
        animationTime = 0f
        wasRunning = false
        frozen = false
    }
}
