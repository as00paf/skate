package com.pafoid.skate.editor.loading

import com.pafoid.skate.editor.events.LoadingEvent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.JobSystem

enum class StepThread { BACKGROUND, MAIN }

class OperationStep(val step: LoadingStep, val thread: StepThread, val run: () -> Unit, val repeat: (() -> Float)? = null)

class LoadingOperation(val titleKey: String, val detail: String, val steps: List<OperationStep>, val showAtOnce: Boolean = false) {
    class Builder(private val titleKey: String, private val detail: String, private val showAtOnce: Boolean = false) {
        private val steps = mutableListOf<OperationStep>()

        fun background(labelKey: String, weight: Float = 1f, run: () -> Unit) = apply {
            steps += OperationStep(LoadingStep(labelKey, weight), StepThread.BACKGROUND, run)
        }

        fun main(labelKey: String, weight: Float = 1f, run: () -> Unit) = apply {
            steps += OperationStep(LoadingStep(labelKey, weight), StepThread.MAIN, run)
        }

        fun mainRepeating(labelKey: String, weight: Float = 1f, tick: () -> Float) = apply {
            steps += OperationStep(LoadingStep(labelKey, weight), StepThread.MAIN, run = {}, repeat = tick)
        }

        fun build() = LoadingOperation(titleKey, detail, steps.toList(), showAtOnce)
    }
}

interface StepExecutor {
    fun background(block: () -> Unit)
    fun main(block: () -> Unit)

    class Jobs(private val jobs: JobSystem) : StepExecutor {
        override fun background(block: () -> Unit) {
            jobs.runIO { block() }
        }

        override fun main(block: () -> Unit) {
            jobs.runOnMain { block() }
        }
    }
}

class LoadingRunner(private val events: EventSystem, private val executor: StepExecutor) {
    var isRunning = false
        private set

    fun run(operation: LoadingOperation, onDone: () -> Unit = {}, onFailed: (Throwable) -> Unit = {}): Boolean {
        if (isRunning) return false
        isRunning = true
        events.publish(LoadingEvent.Started(operation.titleKey, operation.detail, operation.showAtOnce))
        runStep(operation, 0, onDone, onFailed)
        return true
    }

    private fun runStep(operation: LoadingOperation, index: Int, onDone: () -> Unit, onFailed: (Throwable) -> Unit) {
        val steps = operation.steps
        if (index >= steps.size) {
            finish()
            onDone()
            return
        }
        val step = steps[index]
        events.publish(LoadingEvent.Progressed(LoadingProgress.overall(steps.map { it.step }, index), step.step.labelKey))
        step.repeat?.let { repeat ->
            runRepeating(operation, index, repeat, onDone, onFailed)
            return
        }
        val body = {
            val error = try {
                step.run()
                null
            } catch (t: Throwable) {
                t
            }
            executor.main {
                if (error != null) {
                    finish()
                    onFailed(error)
                } else {
                    runStep(operation, index + 1, onDone, onFailed)
                }
            }
        }
        when (step.thread) {
            StepThread.BACKGROUND -> executor.background(body)
            StepThread.MAIN -> executor.main(body)
        }
    }

    private fun runRepeating(
        operation: LoadingOperation,
        index: Int,
        repeat: () -> Float,
        onDone: () -> Unit,
        onFailed: (Throwable) -> Unit,
    ) {
        val steps = operation.steps
        val label = steps[index].step.labelKey
        lateinit var tick: () -> Unit
        tick = {
            val fraction = try {
                repeat()
            } catch (t: Throwable) {
                finish()
                onFailed(t)
                null
            }
            when {
                fraction == null -> Unit
                fraction >= 1f -> runStep(operation, index + 1, onDone, onFailed)
                else -> {
                    events.publish(LoadingEvent.Progressed(LoadingProgress.overall(steps.map { it.step }, index, fraction), label))
                    // Through a worker: the main queue can run a new task in the same frame, before the screen draws
                    executor.background { executor.main(tick) }
                }
            }
        }
        executor.main(tick)
    }

    fun track(titleKey: String, detail: String = "", onCancel: (() -> Unit)? = null): Tracker? {
        if (isRunning) return null
        isRunning = true
        events.publish(LoadingEvent.Started(titleKey, detail, cancel = onCancel))
        return Tracker()
    }

    inner class Tracker internal constructor() {
        private var open = true

        fun progress(fraction: Float, stepKey: String, stepDetail: String = "") {
            if (open) events.publish(LoadingEvent.Progressed(fraction, stepKey, stepDetail))
        }

        fun finish() {
            if (!open) return
            open = false
            this@LoadingRunner.finish()
        }
    }

    private fun finish() {
        isRunning = false
        events.publish(LoadingEvent.Finished)
    }
}
