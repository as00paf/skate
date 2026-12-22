package com.pafoid.skate.engine.utils

import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.opentest4j.AssertionFailedError

class FreshJvmAllocationTest {

    @Test
    fun FreshJvmAllocation_CountsAKnownAllocation() {
        val allocated = allocatedBytesInFreshJvm(KnownAllocationProbe::class.java)

        assertTrue(allocated in KNOWN_BYTES until KNOWN_BYTES + 4096, "counted $allocated bytes")
    }

    @Test
    fun FreshJvmAllocation_FailsAProbeOverItsLimit() {
        assertThrows(AssertionFailedError::class.java) {
            assertAllocatesLessThanInFreshJvm(KNOWN_BYTES, KnownAllocationProbe::class.java)
        }
    }
}

object KnownAllocationProbe {
    private var kept = ByteArray(0)

    @JvmStatic
    fun main(args: Array<String>) {
        val allocated = allocatedBytes { kept = ByteArray(KNOWN_BYTES.toInt()) }
        check(kept.isNotEmpty())
        println(allocated)
    }
}

private const val KNOWN_BYTES = 100_000L
