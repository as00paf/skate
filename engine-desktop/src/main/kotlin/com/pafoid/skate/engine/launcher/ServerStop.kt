package com.pafoid.skate.engine.launcher

import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * When a dedicated server stops: `stop`, `quit` or `exit` typed on its input, or a termination signal. [requested]
 * turns true; [finished] lets a signal wait (up to [WAIT_SECONDS]) until the server has shut down cleanly.
 */
class ServerStop(val requested: AtomicBoolean = AtomicBoolean(false)) {
    private val done = CountDownLatch(1)

    fun listen(input: InputStream = System.`in`) {
        Runtime.getRuntime().addShutdownHook(
            Thread {
                requested.set(true)
                done.await(WAIT_SECONDS, TimeUnit.SECONDS)
            },
        )
        Thread {
            input.bufferedReader().useLines { lines ->
                if (lines.any { it.trim().lowercase() in STOP_WORDS }) requested.set(true)
            }
        }.apply { isDaemon = true }.start()
    }

    fun finished() = done.countDown()

    companion object {
        const val WAIT_SECONDS = 10L
        val STOP_WORDS = setOf("stop", "quit", "exit")
    }
}
