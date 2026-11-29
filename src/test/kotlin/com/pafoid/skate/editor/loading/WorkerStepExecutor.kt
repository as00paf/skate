package com.pafoid.skate.editor.loading

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

/**
 * Runs background steps on a real worker thread named [WORKER] and main-thread work on the test thread, one frame
 * per [frame] (work queued during a frame runs in the next one). Call [shutdown] when done.
 */
class WorkerStepExecutor : StepExecutor {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, WORKER) }
    private val backgroundQueue = ConcurrentLinkedQueue<() -> Unit>()
    private val mainQueue = ConcurrentLinkedQueue<() -> Unit>()
    var frames = 0
        private set

    override fun background(block: () -> Unit) { backgroundQueue.add(block) }
    override fun main(block: () -> Unit) { mainQueue.add(block) }

    fun frame() {
        while (true) worker.submit(backgroundQueue.poll() ?: break).get()
        repeat(mainQueue.size) { mainQueue.poll()?.invoke() }
        frames++
    }

    fun runAll(maxFrames: Int = 1000) {
        while ((backgroundQueue.isNotEmpty() || mainQueue.isNotEmpty()) && frames < maxFrames) frame()
    }

    fun shutdown() { worker.shutdownNow() }

    companion object {
        const val WORKER = "loading-worker"
    }
}
