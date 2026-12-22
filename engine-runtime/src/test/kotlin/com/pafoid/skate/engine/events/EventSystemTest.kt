package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

private class Ping : Event("test.ping")

class EventSystemTest {

    private lateinit var eventSystem: EventSystem

    @BeforeEach
    fun setup() {
        eventSystem = EventSystem()
    }

    @Test
    fun `EventSystem initializes correctly`() {
        assertNotNull(eventSystem, "EventSystem should be created")
    }

    @Test
    fun `EventSystem destroy clears all listeners`() {
        var received = false
        eventSystem.subscribe<Landing> { received = true }

        eventSystem.destroy()

        eventSystem.publish(Landing(org.joml.Vector3f(0f, 0f, 0f), 10f))
        assertFalse(received, "No listeners should remain after destroy")
    }

    @Test
    fun `subscribe receives typed events`() {
        var receivedVelocity: org.joml.Vector3f? = null
        eventSystem.subscribe<Landing> { event ->
            receivedVelocity = event.velocity
        }

        val testVelocity = org.joml.Vector3f(1f, 2f, 3f)
        eventSystem.publish(Landing(testVelocity, 10f))

        assertNotNull(receivedVelocity, "Should receive typed event data")
        assertEquals(testVelocity.x, receivedVelocity.orFail().x, 0.01f)
        assertEquals(testVelocity.y, receivedVelocity.orFail().y, 0.01f)
        assertEquals(testVelocity.z, receivedVelocity.orFail().z, 0.01f)
    }

    @Test
    fun `subscribe receives multiple events of same type`() {
        val receivedCount = intArrayOf(0)
        eventSystem.subscribe<Ping> { receivedCount[0]++ }

        eventSystem.publish(Ping())
        eventSystem.publish(Ping())
        eventSystem.publish(Ping())

        assertEquals(3, receivedCount[0], "Should receive all events")
    }

    @Test
    fun `clearAllListeners removes all subscriptions`() {
        var receivedA = false
        var receivedB = false

        eventSystem.subscribe<Landing> { receivedA = true }
        eventSystem.subscribe<Ping> { receivedB = true }

        eventSystem.clearAllListeners()
        eventSystem.publish(Landing(org.joml.Vector3f(0f, 0f, 0f), 10f))
        eventSystem.publish(Ping())

        assertFalse(receivedA, "Cleared listener A should not receive events")
        assertFalse(receivedB, "Cleared listener B should not receive events")
    }

    @Test
    fun `listener exception does not prevent other listeners from executing`() {
        var firstExecuted = false
        var thirdExecuted = false

        eventSystem.subscribe<Landing> { firstExecuted = true }
        eventSystem.subscribe<Landing> { throw RuntimeException("Test exception") }
        eventSystem.subscribe<Landing> { thirdExecuted = true }

        eventSystem.publish(Landing(org.joml.Vector3f(0f, 0f, 0f), 10f))

        assertTrue(firstExecuted, "First listener should execute")
        assertTrue(thirdExecuted, "Third listener should execute despite exception in second")
    }

    @Test
    fun `event data is correctly passed to listeners`() {
        val testVelocity = org.joml.Vector3f(1f, 2f, 3f)
        val testForce = 50f
        var receivedForce: Float? = null

        eventSystem.subscribe<Landing> { event ->
            receivedForce = event.impactForce
        }

        eventSystem.publish(Landing(testVelocity, testForce))

        assertEquals(testForce, receivedForce.orFail(), 0.01f, "Event data should be passed correctly")
    }
}
