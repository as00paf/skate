package com.pafoid.skate.engine.physics3d.jolt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** PHY-42: Jolt's process-wide initialisation is idempotent, resumes after a failure, and is safe from many threads. */
class JoltBootstrapTest {

    /** Counts each native step; [newFactory] behaves like Jolt's (false while a factory exists). */
    private class FakeSteps(var failTypesOnce: Boolean = false) : JoltBootstrap.Steps {
        val calls = mutableMapOf<String, Int>()
        private var factory = false

        private fun count(step: String) = synchronized(calls) { calls.merge(step, 1, Int::plus) }

        override fun installCallbacks() { count("callbacks") }

        override fun newFactory(): Boolean {
            count("factory")
            if (factory) return false
            factory = true
            return true
        }

        override fun registerTypes() {
            count("types")
            if (failTypesOnce) {
                failTypesOnce = false
                error("types failed")
            }
        }

        override fun startCleaner() { count("cleaner") }
    }

    @Test
    fun JoltBootstrap_CalledTwice_RunsEachStepOnce() {
        val steps = FakeSteps()
        val bootstrap = JoltBootstrap(steps)
        var loads = 0

        assertTrue(bootstrap.ensureLoaded { loads++; null })
        assertTrue(bootstrap.ensureLoaded { loads++; null })

        assertEquals(1, loads)
        assertEquals(mapOf("callbacks" to 1, "factory" to 1, "types" to 1, "cleaner" to 1), steps.calls)
        assertNull(bootstrap.failure)
    }

    @Test
    fun JoltBootstrap_NativeRefusedThenLoaded_RecoversAndKeepsTheReason() {
        val bootstrap = JoltBootstrap(FakeSteps())

        assertFalse(bootstrap.ensureLoaded { "UnsatisfiedLinkError: An Application Control policy has blocked this file" })
        assertTrue(bootstrap.failure!!.contains("Application Control policy has blocked this file"), bootstrap.failure)

        assertTrue(bootstrap.ensureLoaded { null })
        assertNull(bootstrap.failure)
    }

    @Test
    fun JoltBootstrap_FailureAfterTheFactory_RetryDoesNotCreateASecondFactory() {
        // Before PHY-42 a retry called newFactory() again, which returns false while the first factory exists:
        // one early failure made Jolt unavailable for the rest of the JVM
        val steps = FakeSteps(failTypesOnce = true)
        val bootstrap = JoltBootstrap(steps)

        assertFalse(bootstrap.ensureLoaded { null })
        assertTrue(bootstrap.ensureLoaded { null }, bootstrap.failure)

        assertEquals(1, steps.calls["factory"])
        assertEquals(2, steps.calls["types"])
    }

    @Test
    fun JoltBootstrap_ManyThreadsAtOnce_InitialiseOnce() {
        val steps = FakeSteps()
        val bootstrap = JoltBootstrap(steps)
        val threads = 16
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)
        try {
            val results = (1..threads).map { pool.submit<Boolean> { start.await(); bootstrap.ensureLoaded { null } } }
            start.countDown()

            assertTrue(results.all { it.get(10, TimeUnit.SECONDS) })
            assertEquals(1, steps.calls["factory"])
            assertEquals(1, steps.calls["cleaner"])
        } finally {
            pool.shutdownNow()
        }
    }
}
