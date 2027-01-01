package com.pafoid.skate.engine.core

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

class JobSystem(
    private val maxMainThreadTasksPerUpdate: Int = DEFAULT_MAX_MAIN_THREAD_TASKS_PER_UPDATE,
    private val logger: LoggerService = LoggerService()
) {
    init {
        require(maxMainThreadTasksPerUpdate > 0) {
            "maxMainThreadTasksPerUpdate must be > 0"
        }
    }

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        logger.logError("JobSystem error", throwable)
    }

    private val mainThreadTasks = ConcurrentLinkedQueue<Runnable>()
    private val mainThreadId: Long = Thread.currentThread().id

    val mainDispatcher: CoroutineDispatcher = object : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            mainThreadTasks.add(block)
        }
    }

    fun isMainThread(): Boolean = Thread.currentThread().id == mainThreadId

    private val job = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Default + job + exceptionHandler + CoroutineName("SkateAsync"))

    fun update() {
        repeat(maxMainThreadTasksPerUpdate) {
            val task = mainThreadTasks.poll() ?: return
            try {
                task.run()
            } catch (e: Exception) {
                logger.logError("Main-thread task failed", e)
            }
        }
    }

    fun runAsync(block: suspend CoroutineScope.() -> Unit): Job {
        return scope.launch(block = block)
    }

    fun runOnMain(block: suspend CoroutineScope.() -> Unit): Job {
        return scope.launch(mainDispatcher, block = block)
    }

    fun runIO(block: suspend CoroutineScope.() -> Unit): Job {
        return scope.launch(Dispatchers.IO, block = block)
    }

    /**
     * Runs [action] for each of [items] on the calling thread and on up to [helpers] workers, and returns when all are
     * done. Workers that are busy only make it slower, so it is safe to call from one. [action] must not throw.
     */
    fun <T> forEachParallel(items: Collection<T>, helpers: Int = DEFAULT_HELPERS, action: (T) -> Unit) {
        val all = items.toList()
        val next = AtomicInteger()
        val left = CountDownLatch(all.size)
        fun work() {
            while (true) {
                val item = all.getOrElse(next.getAndIncrement()) { return }
                try {
                    action(item)
                } finally {
                    left.countDown()
                }
            }
        }
        repeat(minOf(helpers, all.size - 1)) { runAsync { work() } }
        work()
        left.await()
    }

    fun destroy() {
        job.cancel()
    }

    companion object {
        /** One thread for each other core. */
        val DEFAULT_HELPERS = Runtime.getRuntime().availableProcessors() - 1
    }
}

private const val DEFAULT_MAX_MAIN_THREAD_TASKS_PER_UPDATE = 256
