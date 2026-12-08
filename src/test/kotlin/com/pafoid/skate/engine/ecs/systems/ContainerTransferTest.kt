package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.ContainerOpened
import com.pafoid.skate.engine.events.InventoryFull
import com.pafoid.skate.engine.events.InventoryRefused
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.events.ItemAdded
import com.pafoid.skate.engine.events.ItemRemoved
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.items.Inventory
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-64: F on a chest opens it, and items move between the chest's inventory and the player's, both ways. */
class ContainerTransferTest {
    private val events = EventSystem()
    private val items = ItemDatabase().apply {
        register(ItemDef("coin", maxStack = 10))
        register(ItemDef("board", maxDurability = 50))
        register(ItemDef("hat"))
    }
    private val player = GameObject("Player").addComponent(Transform()).addComponent(PlayerController())
        .addComponent(InventoryComponent(3).apply { inventory.put(ItemStack("board", 1, durability = 12)) })
    private val chest = GameObject("Chest").addComponent(Transform(Vector3f(0f, 0f, 1f)))
        .addComponent(InteractableComponent(actionId = Interaction.OPEN, promptKey = "prompt.open"))
        .addComponent(InventoryComponent(4).apply {
            inventory.put(ItemStack("coin", 7))
            inventory.put(ItemStack("hat", 1))
        })
    private val scene = Scene("s").also {
        it.isRunning = true
        it.addChild(player)
        it.addChild(chest)
    }
    private val inventorySystem = InventorySystem(events, items).also { it.init(scene) }
    private val bag get() = player.getComponent<InventoryComponent>()!!.inventory
    private val box get() = chest.getComponent<InventoryComponent>()!!.inventory

    @Test
    fun OpeningAChest_ThenMovingAnItemEachWay_UpdatesBothInventories() {
        val opened = mutableListOf<ContainerOpened>()
        events.subscribe<ContainerOpened> { opened += it }
        var pressF = false
        val interaction = InteractionSystem(events, pressed = { pressF }).also { it.init(scene) }
        TransformSystem().also { it.init(scene) }.update(0f)
        interaction.update(0f)
        assertTrue(opened.isEmpty(), "not without F")
        pressF = true
        interaction.update(0f)
        val open = opened.single()
        assertSame(player, open.opener)
        assertSame(chest, open.container)

        // Take: the coins go from the chest to the player.
        events.publish(InventoryRequest.Transfer(chest, slot = 0, to = player))
        assertEquals(0, box.count("coin"))
        assertEquals(7, bag.count("coin"))

        // Put: the board goes from the player to the chest, its wear kept.
        val board = bag.slots.indexOfFirst { it?.itemId == "board" }
        events.publish(InventoryRequest.Transfer(player, board, to = chest))
        assertNull(bag.slots[board])
        assertEquals(ItemStack("board", 1, 12), box.slots.first { it?.itemId == "board" })
        assertEquals(1, box.count("hat"), "the rest of the chest is untouched")
    }

    @Test
    fun ATransfer_PublishesWhatMoved_AndKeepsWhatDoesNotFit() {
        val removed = mutableListOf<ItemRemoved>()
        val added = mutableListOf<ItemAdded>()
        val full = mutableListOf<InventoryFull>()
        events.subscribe<ItemRemoved> { removed += it }
        events.subscribe<ItemAdded> { added += it }
        events.subscribe<InventoryFull> { full += it }

        events.publish(InventoryRequest.Transfer(chest, 0, player, count = 3))
        assertEquals(4, box.count("coin"))
        assertEquals(3, bag.count("coin"))
        assertEquals(listOf(ItemRemoved(chest, ItemStack("coin", 3))), removed)
        assertEquals(listOf(ItemAdded(player, "coin", 3)), added)

        // The player's last free slot takes the hat; then the coins can only top up its 9 coins to 10 (the stack limit).
        events.publish(InventoryRequest.Transfer(chest, 1, player))
        bag.slots.first { it?.itemId == "coin" }!!.count = 9
        events.publish(InventoryRequest.Transfer(chest, 0, player))
        assertEquals(10, bag.count("coin"))
        assertEquals(3, box.count("coin"), "what does not fit stays in the chest")
        assertEquals(InventoryFull(player, "coin", 3), full.single())
    }

    @Test
    fun BadTransfers_AreRefused() {
        val refused = mutableListOf<String>()
        events.subscribe<InventoryRefused> { refused += it.reason }
        events.publish(InventoryRequest.Transfer(chest, 3, player))
        events.publish(InventoryRequest.Transfer(chest, 0, GameObject("Rock")))
        assertEquals(listOf(InventoryRefusals.EMPTY_SLOT, InventoryRefusals.NO_INVENTORY), refused)
        assertEquals(7, box.count("coin"))
    }

    @Test
    fun Inventory_TransferTo_MergesStacks_AndAnItemWithWearNeedsAnEmptySlot() {
        val from = Inventory(2).apply { put(ItemStack("coin", 6)); put(ItemStack("board", 1, 5)) }
        val to = Inventory(1).apply { put(ItemStack("coin", 8)) }
        assertEquals(2, from.transferTo(0, 6, to, items), "up to the stack limit")
        assertEquals(4, from.slots[0]!!.count)
        assertEquals(0, from.transferTo(1, 1, to, items), "no empty slot for the board")
        assertEquals(0, from.transferTo(0, 1, from, items), "not into itself")
        assertEquals(1, from.transferTo(1, 1, Inventory(1), items))
        assertNull(from.slots[1])
    }
}
