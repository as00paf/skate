package com.pafoid.skate.engine.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayerSlotsTest {
    private val slots = PlayerSlots()
    private val events = ArrayList<PlayerSlotEvent>().also { list -> slots.addListener { list += it } }

    @Test
    fun PlayerSlots_PadsTakeTheLowestFreeSlotInConnectOrder() {
        assertEquals(0, slots.connect(3, "A"))
        assertEquals(1, slots.connect(1, "B"))
        assertEquals(3, slots.joystick(0))
        assertEquals(1, slots.joystick(1))
        assertEquals(2, slots.connectedCount)
        assertEquals(listOf(PlayerSlotEvent(0, 3, true, "A"), PlayerSlotEvent(1, 1, true, "B")), events)
    }

    @Test
    fun PlayerSlots_UnplugLeavesTheSlotEmpty_OtherPlayersKeepTheirPad() {
        slots.connect(0); slots.connect(1)
        assertEquals(0, slots.disconnect(0))
        assertFalse(slots.isConnected(0))
        assertEquals(-1, slots.joystick(0))
        assertEquals(1, slots.joystick(1), "player 2 does not move onto player 1's seat")
        assertEquals(PlayerSlotEvent(0, 0, false, null), events.last())
        assertEquals(1, slots.primaryJoystick(), "single player falls back to the lowest seated pad")
    }

    @Test
    fun PlayerSlots_ReplugFillsTheLostSlot_AThirdPadTakesSlotTwo() {
        slots.connect(0); slots.connect(1)
        slots.disconnect(0)
        assertEquals(0, slots.connect(4))
        assertEquals(2, slots.connect(5))
        assertEquals(listOf(4, 1, 5, -1), (0 until 4).map(slots::joystick))
    }

    @Test
    fun PlayerSlots_ExtraPadsWait_AssignSeatsThem() {
        (0 until 5).forEach { slots.connect(it) }
        assertEquals(-1, slots.playerOf(4))
        assertTrue(slots.assign(1, 4))
        assertEquals(4, slots.joystick(1))
        assertTrue(slots.assign(3, 1), "the pad that lost its seat waits and can be seated again")
        assertEquals(1, slots.joystick(3))
        assertFalse(slots.assign(0, 9), "not a connected pad")
        assertFalse(slots.assign(7, 0), "no such player")
    }

    @Test
    fun PlayerSlots_AssignOfASeatedPadSwaps_SwapExchanges() {
        slots.connect(0); slots.connect(1)
        assertTrue(slots.assign(0, 1))
        assertEquals(listOf(1, 0), listOf(slots.joystick(0), slots.joystick(1)))
        assertTrue(slots.swap(0, 1))
        assertEquals(listOf(0, 1), listOf(slots.joystick(0), slots.joystick(1)))
        assertFalse(slots.swap(0, 4))
    }

    @Test
    fun PlayerSlots_RepeatedConnectAndUnknownDisconnectChangeNothing() {
        slots.connect(2)
        assertEquals(0, slots.connect(2))
        assertEquals(-1, slots.disconnect(7))
        assertEquals(1, events.size)
    }
}
