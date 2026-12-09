package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.camera.TakeControl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** INP-25 (GPL-74 §3.4): an AI writes a character's input in world axes through [InputStateComponent.driveAi]. */
class InputStateDriveAiTest {

    @Test
    fun DriveAi_WritesAWorldAxesMove_ClampedToOne() {
        val s = InputStateComponent(source = InputSource.AI)
        assertTrue(s.driveAi(3f, 4f, sprint = true, crouch = true))
        assertEquals(0.6f, s.moveDirection.x, 1e-5f)
        assertEquals(0.8f, s.moveDirection.y, 1e-5f)
        assertTrue(s.worldMove)
        assertFalse(s.digitalMove, "a stick-like move: its length picks walk or run")
        assertTrue(s.sprintPressed && s.crouchPressed)

        s.driveAi(0.2f, 0f)
        assertEquals(0.2f, s.moveDirection.length(), 1e-5f, "a short move walks")
        s.driveAi(Float.NaN, 0f)
        assertEquals(0f, s.moveDirection.length(), "NaN stands still")
    }

    @Test
    fun DriveAi_JumpEdge_IsTheFirstCallOnly() {
        val s = InputStateComponent(source = InputSource.AI)
        s.driveAi(0f, 0f, jump = true)
        assertTrue(s.jumpPressed && s.jumpHeld)
        s.driveAi(0f, 0f, jump = true)
        assertFalse(s.jumpPressed)
        assertTrue(s.jumpHeld)
        s.driveAi(0f, 0f)
        assertFalse(s.jumpHeld)
        s.driveAi(0f, 0f, jump = true)
        assertTrue(s.jumpPressed, "a new press after letting go")
    }

    @Test
    fun DriveAi_IsIgnored_WhenTheSourceIsNotAi() {
        InputSource.entries.filter { it != InputSource.AI }.forEach { source ->
            val s = InputStateComponent(source = source)
            assertFalse(s.driveAi(1f, 0f, jump = true), "$source")
            assertEquals(0f, s.moveDirection.length())
            assertFalse(s.worldMove || s.jumpHeld)
        }
    }

    @Test
    fun Reset_ClearsTheWorldAxesFlag() {
        val s = InputStateComponent(source = InputSource.AI)
        s.driveAi(0f, 1f)
        s.reset()
        assertFalse(s.worldMove)
    }

    @Test
    fun ReleasedSource_IsTheReleaseSourceDuringPlay_ThePreviousOneAtStop() {
        assertEquals(InputSource.AI, TakeControl.releasedSource(InputSource.NONE, InputSource.AI, stopping = false))
        assertEquals(InputSource.NONE, TakeControl.releasedSource(InputSource.NONE, InputSource.AI, stopping = true))
        assertEquals(InputSource.AI, TakeControl.releasedSource(InputSource.AI, InputSource.NONE, stopping = false), "None: back to what it had")
        assertEquals(InputSource.NONE, TakeControl.releasedSource(null, InputSource.NONE, stopping = false))
    }
}
