package com.pafoid.skate.engine.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GUI-18: pick-and-place rules of the inventory screen, without UI or ECS. */
class InventoryScreenModelTest {

    private val model = InventoryScreenModel()

    /** Slots 0 (a hat, worn on HEAD) and 1 (a coin) are filled, slot 2 is empty; HEAD is worn, EYES is empty. */
    private val filled = setOf<InventoryTarget>(InventoryTarget.Slot(0), InventoryTarget.Slot(1), InventoryTarget.Equip("HEAD"))
    private val equipSlots = mapOf(0 to "HEAD")

    private fun click(t: InventoryTarget) = model.click(t, { it in filled }, { equipSlots[it] })

    private val slot0 = InventoryTarget.Slot(0)
    private val slot1 = InventoryTarget.Slot(1)
    private val slot2 = InventoryTarget.Slot(2)
    private val head = InventoryTarget.Equip("HEAD")
    private val eyes = InventoryTarget.Equip("EYES")

    @Test
    fun clickOnAnEmptySlot_HoldsNothing() {
        assertEquals(InventoryClick.None, click(slot2))
        assertNull(model.held)
    }

    @Test
    fun secondClick_OnAnotherSlot_Moves() {
        assertEquals(InventoryClick.Pick(slot1), click(slot1))
        assertEquals(slot1, model.held)
        assertEquals(InventoryClick.Move(1, 2), click(slot2))
        assertNull(model.held)
    }

    @Test
    fun secondClick_OnTheSameSlot_PutsItBack() {
        click(slot0)
        assertEquals(InventoryClick.Drop, click(slot0))
        assertNull(model.held)
    }

    @Test
    fun itemOntoItsEquipSlot_Equips() {
        click(slot0)
        assertEquals(InventoryClick.Equip(0), click(head))
        assertNull(model.held)
    }

    @Test
    fun itemOntoAnotherEquipSlot_IsRefused_AndStaysHeld() {
        click(slot0)
        assertEquals(InventoryClick.Refuse(InventoryScreenModel.WRONG_SLOT), click(eyes))
        assertEquals(slot0, model.held)
        model.cancel()
        click(slot1)
        assertEquals(InventoryClick.Refuse(InventoryScreenModel.NOT_EQUIPPABLE), click(head))
        assertEquals(slot1, model.held)
    }

    @Test
    fun wornItemOntoASlot_Unequips_IntoThatSlotOnlyWhenEmpty() {
        click(head)
        assertEquals(InventoryClick.Unequip("HEAD", 2), click(slot2))
        click(head)
        assertEquals(InventoryClick.Unequip("HEAD", null), click(slot1))
    }

    @Test
    fun wornItemOntoAnotherEquipSlot_HoldsThatOneInstead() {
        click(head)
        assertEquals(InventoryClick.None, click(eyes), "EYES is empty: let go")
        assertNull(model.held)
    }

    @Test
    fun cancel_LetsGoOfTheHeldItem() {
        assertFalse(model.cancel())
        click(slot1)
        assertTrue(model.cancel())
        assertNull(model.held)
    }
}
