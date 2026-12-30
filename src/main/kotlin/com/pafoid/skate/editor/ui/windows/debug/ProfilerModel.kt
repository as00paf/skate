package com.pafoid.skate.editor.ui.windows.debug

data class ProfilerFigures(
    val frameTimeMs: Float = 0f,
    val fps: Float = 0f,
    val physicsMs: Float = 0f,
    val drawCalls: Int = 0,
    val usedMemoryMb: Long = 0,
    val totalMemoryMb: Long = 0,
    val replayMb: Float = 0f,
)

data class ThreadReading(val id: Long, val name: String, val state: String, val cpuNanos: Long)

data class ThreadUsage(val name: String, val state: String, val percent: Float)

class ProfilerModel(
    private val readFigures: () -> ProfilerFigures,
    private val readThreads: () -> List<ThreadReading>,
) {
    val history = PerformanceHistory()

    var figures = ProfilerFigures()
        private set

    var threads: List<ThreadUsage> = emptyList()
        private set

    var frozen = false
        private set

    private var baseline: Map<Long, Long>? = null
    private var baselineTime = 0L

    fun freeze() {
        frozen = true
    }

    fun unfreeze() {
        frozen = false
        baseline = null
    }

    fun sample(nowNanos: Long) {
        if (frozen) return
        figures = readFigures().also(history::add)
        sampleThreads(nowNanos)
    }

    private fun sampleThreads(nowNanos: Long) {
        val previous = baseline
        val elapsed = nowNanos - baselineTime
        if (previous != null && elapsed <= THREAD_INTERVAL_NANOS) return

        val readings = readThreads()
        if (previous != null) {
            threads = readings.map { reading ->
                val cpuDelta = reading.cpuNanos - (previous[reading.id] ?: reading.cpuNanos)
                ThreadUsage(reading.name, reading.state, cpuDelta.toFloat() / elapsed * 100f)
            }
        }
        baseline = readings.associate { it.id to it.cpuNanos }
        baselineTime = nowNanos
    }

    private companion object {
        const val THREAD_INTERVAL_NANOS = 500_000_000L
    }
}

class PerformanceHistory(private val maxSize: Int = 200) {
    val frameTimes = FloatArray(maxSize)
    val fpsValues = FloatArray(maxSize)
    val physicsStepTimes = FloatArray(maxSize)
    val memoryUsage = FloatArray(maxSize)

    var currentIndex = 0
        private set
    var currentSize = 0
        private set

    val lastIndex get() = (currentIndex + maxSize - 1) % maxSize

    fun add(figures: ProfilerFigures) {
        frameTimes[currentIndex] = figures.frameTimeMs
        fpsValues[currentIndex] = figures.fps
        physicsStepTimes[currentIndex] = figures.physicsMs
        memoryUsage[currentIndex] = figures.usedMemoryMb.toFloat()

        currentIndex = (currentIndex + 1) % maxSize
        if (currentSize < maxSize) currentSize++
    }

    fun reset() {
        listOf(frameTimes, fpsValues, physicsStepTimes, memoryUsage).forEach { it.fill(0f) }
        currentIndex = 0
        currentSize = 0
    }
}
