package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.engine.input.RumbleBackend
import com.pafoid.skate.engine.input.RumbleManager
import com.pafoid.skate.engine.input.RumblePattern
import com.pafoid.skate.engine.input.StickDeadZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InputTestingModelTest {
    @Test
    fun InputTesting_EventLog_IsBoundedPausableAndClearable() {
        val log = InputEventLog<String>(capacity = 3)
        (1..5).forEach { log.add("e$it") }
        assertEquals(listOf("e3", "e4", "e5"), log.lines)
        log.paused = true
        log.add("ignored")
        assertEquals(3, log.lines.size)
        log.clear()
        assertTrue(log.lines.isEmpty())
    }

    @Test
    fun InputTesting_ButtonChanges_ReportsPressAndRelease() {
        val changes = InputTestingModel.buttonChanges(booleanArrayOf(true, false), booleanArrayOf(false, true))
        assertEquals(listOf("A" to false, "B" to true), changes)
        assertTrue(InputTestingModel.buttonChanges(null, null).isEmpty())
    }

    @Test
    fun InputTesting_ReadStick_AppliesZoneAndFlipsY() {
        val zone = StickDeadZone(inner = 0.2f, outer = 0f)
        val inside = InputTestingModel.readStick(floatArrayOf(0.1f, 0.1f), 0, 1, zone)
        assertEquals(0f, inside.processedMagnitude)
        val up = InputTestingModel.readStick(floatArrayOf(0f, -1f), 0, 1, zone)
        assertEquals(1f, up.processed.y, 1e-4f)
    }

    @Test
    fun InputTesting_DeviceInfo_ListsAxesAndPressedButtons() {
        val info = InputTestingModel.deviceInfo(0, "Pad", floatArrayOf(0.5f), booleanArrayOf(true))
        assertTrue(info.contains("Gamepad 1: Pad"))
        assertTrue(info.contains("Left X = 0.500"))
        assertTrue(info.contains("A pressed"))
    }

    @Test
    fun RumbleTestSettings_TargetPadKeepsSelectionWhileConnected() {
        assertEquals(2, RumbleTestSettings.targetPad(2, listOf(0, 2)))
        assertEquals(0, RumbleTestSettings.targetPad(3, listOf(0, 2)))
        assertEquals(-1, RumbleTestSettings.targetPad(0, emptyList()))
    }

    @Test
    fun RumbleTestSettings_PlaySendsTheChosenEffect() {
        val sent = mutableListOf<Triple<Int, Float, Float>>()
        val backend = object : RumbleBackend {
            override val supported = true
            override fun setRumble(pad: Int, strong: Float, weak: Float) { sent.add(Triple(pad, strong, weak)) }
        }
        val manager = RumbleManager(backend)
        RumbleTestSettings(strong = 0.6f, weak = 0.3f, duration = 2f, pattern = RumblePattern.RAMP_UP).play(manager, 1)
        assertEquals(Triple(1, 0f, 0f), sent.lastOrNull() ?: Triple(1, 0f, 0f)) // ramp starts at zero
        manager.update(1f)
        val (pad, strong, weak) = sent.last()
        assertEquals(1, pad)
        assertEquals(0.3f, strong, 1e-5f)
        assertEquals(0.15f, weak, 1e-5f)
        manager.update(1f)
        assertEquals(Triple(1, 0f, 0f), sent.last())
    }
}
