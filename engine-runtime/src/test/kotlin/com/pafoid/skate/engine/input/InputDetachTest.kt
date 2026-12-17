package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The engine's shutdown detaches the input backend, once. */
class InputDetachTest {

    @Test
    fun Detach_DetachesTheBackendOnce() {
        val backend = FakeInputBackend()
        val input = InputProvider(mockk<LoggerService>(relaxed = true), backend)
        assertFalse(input.isDetached)

        input.detach()
        input.detach()

        assertTrue(input.isDetached)
        assertEquals(1, backend.detaches)
    }

    @Test
    fun TheDefaultDetach_DoesNothing() {
        NoInputBackend.detach()
    }

    @Test
    fun EngineDestroy_DetachesItsInput() {
        val engine = Engine()
        assertFalse(engine.inputProvider.isDetached)
        engine.destroy()
        assertTrue(engine.inputProvider.isDetached)
        engine.destroy()
        assertTrue(engine.inputProvider.isDetached)
    }
}
