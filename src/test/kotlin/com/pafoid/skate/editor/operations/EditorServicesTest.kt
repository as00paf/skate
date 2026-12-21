package com.pafoid.skate.editor.operations

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class EditorServicesTest {
    private val calls = mutableListOf<String>()

    private inner class Service(
        val name: String,
        val failStart: Boolean = false,
        val failClose: Boolean = false,
    ) : EditorService {
        override fun start() {
            calls += "start $name"
            if (failStart) error("$name did not start")
        }

        override fun close() {
            calls += "close $name"
            if (failClose) error("$name did not close")
        }
    }

    @Test
    fun startsInOrderAndClosesInReverse() {
        val services = EditorServices(listOf(Service("a"), Service("b"), Service("c")))
        services.start()
        assertEquals(listOf("a", "b", "c"), services.running.map { (it as Service).name })
        services.close()
        assertEquals(listOf("start a", "start b", "start c", "close c", "close b", "close a"), calls)
        assertEquals(emptyList<EditorService>(), services.running)
    }

    @Test
    fun failedStart_ClosesTheStartedOnesAndRethrows() {
        val services = EditorServices(listOf(Service("a"), Service("b", failStart = true), Service("c")))
        val failure = assertThrows<IllegalStateException> { services.start() }
        assertEquals("b did not start", failure.message)
        assertEquals(listOf("start a", "start b", "close a"), calls)
        assertEquals(emptyList<EditorService>(), services.running)
    }

    @Test
    fun close_ClosesEveryServiceAndRethrowsTheFirstFailure() {
        val services =
            EditorServices(listOf(Service("a", failClose = true), Service("b", failClose = true), Service("c")))
        services.start()
        val failure = assertThrows<IllegalStateException> { services.close() }
        assertEquals("b did not close", failure.message)
        assertEquals(listOf("a did not close"), failure.suppressed.map { it.message })
        assertEquals(listOf("close c", "close b", "close a"), calls.drop(3))
    }

    @Test
    fun close_BeforeStart_DoesNothing() {
        EditorServices(listOf(Service("a"))).close()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun start_Twice_IsRefused() {
        val services = EditorServices(listOf(Service("a")))
        services.start()
        assertThrows<IllegalStateException> { services.start() }
        assertEquals(listOf("start a"), calls)
    }
}
