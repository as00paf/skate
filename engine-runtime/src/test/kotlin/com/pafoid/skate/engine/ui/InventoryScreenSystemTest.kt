package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.systems.InventoryRefusals
import com.pafoid.skate.engine.ecs.systems.InventorySystem
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfig
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/** The inventory screen moves and equips items with mouse and gamepad, only through inventory requests. */
class InventoryScreenSystemTest {

    private val events = EventSystem()
    private val items = ItemDatabase().apply {
        register(ItemDef("hat", nameKey = "item.hat", equip = EquipDef("HEAD")))
        register(ItemDef("cap", nameKey = "item.cap", equip = EquipDef("HEAD")))
        register(ItemDef("coin", nameKey = "item.coin", maxStack = 10))
        register(ItemDef("board", nameKey = "item.board", maxDurability = 10))
    }
    private val inventorySystem = InventorySystem(events, items, slotsOf = { setOf("HEAD", "EYES") })
    private val requests = mutableListOf<InventoryRequest>()
    private var frozen = false
    private var openPressed = false

    private val player = GameObject("Player").apply {
        addComponent(PlayerController())
        addComponent(InventoryComponent(capacity = 8).apply {
            inventory.put(ItemStack("cap", 1))
            inventory.put(ItemStack("coin", 3))
            inventory.put(ItemStack("board", 1, durability = 4))
        })
        addComponent(EquipmentComponent(linkedMapOf("HEAD" to ItemStack("hat", 1))))
    }
    private val scene = playingLevel(UiKind.INVENTORY_SCREEN).apply { addChild(player) }
    private val system = InventoryScreenSystem(
        events, items,
        slotsOf = inventorySystem.slotsOf,
        openPressed = { openPressed },
        setFrozen = { frozen = it },
    ).also { it.init(scene) }

    private val screenSize = UiScreenSize(1920, 1080)
    private val layout = UiLayoutSystem(screen = { screenSize })
    private val input = UiInputSystem { UiInputFrame() }

    init {
        events.subscribe<InventoryRequest.Move> { requests += it }
        events.subscribe<InventoryRequest.Equip> { requests += it }
        events.subscribe<InventoryRequest.Unequip> { requests += it }
    }

    private val inventory get() = player.getComponent<InventoryComponent>()!!.inventory
    private val equipped get() = player.getComponent<EquipmentComponent>()!!.equipped

    private fun open() {
        openPressed = true
        system.update(0f)
        openPressed = false
        frame(UiInputFrame())
    }

    /** One UI frame: the screen syncs, layout runs, then the input. */
    private fun frame(f: UiInputFrame) {
        system.update(0f)
        layout.layoutCanvas(system.screen!!, screenSize)
        input.process(listOf(system.screen!!), f)
    }

    private fun button(name: String) = InventoryScreen.find(system.screen!!, name)!!

    private fun clickOn(name: String) {
        val r = button(name).getComponent<UIElementComponent>()!!.rect
        val x = r.x + r.w / 2
        val y = r.y + r.h / 2
        frame(UiInputFrame(x, y))
        frame(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
        frame(UiInputFrame(x, y, pointerReleased = true))
    }

    private fun label(name: String) = button(name).getComponent<UIButtonComponent>()!!.labelKey

    private fun nav(d: UiDirection) = frame(UiInputFrame(navigate = setOf(d)))
    private fun confirm() = frame(UiInputFrame(confirm = true))
    private fun focused() = UiTree.elements(system.screen!!).firstOrNull { it.go.uId == input.focusedId }?.go?.name

    @Test
    fun actionOpens_FreezesTheGame_AndShowsTheOwnersItems() {
        assertFalse(system.isOpen)
        open()

        assertTrue(system.isOpen)
        assertTrue(frozen)
        assertEquals(player, system.owner)
        assertEquals(listOf("HEAD", "EYES"), system.equipSlots(player))
        assertEquals("item.hat", label(InventoryScreen.EQUIP_PREFIX + "HEAD"))
        assertEquals("inventory.slot.EYES", label(InventoryScreen.EQUIP_PREFIX + "EYES"))
        assertEquals("item.cap", label(InventoryScreen.SLOT_PREFIX + 0))
        assertEquals("", label(InventoryScreen.SLOT_PREFIX + 7))
        val count = InventoryScreen.find(button(InventoryScreen.SLOT_PREFIX + 1), InventoryScreen.COUNT)!!
        assertEquals(listOf("3"), count.getComponent<UITextComponent>()!!.args)
        val wear = InventoryScreen.find(button(InventoryScreen.SLOT_PREFIX + 2), InventoryScreen.WEAR)!!
        assertEquals(0.4f, wear.getComponent<UIProgressBarComponent>()!!.value, 1e-6f)
    }

    @Test
    fun mouse_MovesAnItem_ThroughAMoveRequest() {
        open()
        clickOn(InventoryScreen.SLOT_PREFIX + 1)
        assertEquals(InventoryTarget.Slot(1), system.held)
        assertEquals(InventoryScreen.HELD_COLOR, button(InventoryScreen.SLOT_PREFIX + 1).getComponent<UIButtonComponent>()!!.normalColor)

        clickOn(InventoryScreen.SLOT_PREFIX + 5)

        assertEquals(listOf<InventoryRequest>(InventoryRequest.Move(player, 1, 5)), requests)
        assertNull(inventory.slots[1])
        assertEquals("coin", inventory.slots[5]?.itemId)
        assertEquals("item.coin", label(InventoryScreen.SLOT_PREFIX + 5))
    }

    @Test
    fun mouse_EquipsAndUnequips() {
        open()
        clickOn(InventoryScreen.SLOT_PREFIX + 0)
        clickOn(InventoryScreen.EQUIP_PREFIX + "HEAD")

        assertEquals("cap", equipped["HEAD"]?.itemId)
        assertEquals("hat", inventory.slots[0]?.itemId, "the hat worn before goes back where the cap was")
        assertEquals("item.cap", label(InventoryScreen.EQUIP_PREFIX + "HEAD"))

        clickOn(InventoryScreen.EQUIP_PREFIX + "HEAD")
        clickOn(InventoryScreen.SLOT_PREFIX + 6)

        assertNull(equipped["HEAD"])
        assertEquals("cap", inventory.slots[6]?.itemId, "unequipped into the slot it was dropped on")
        assertEquals(listOf(
            InventoryRequest.Equip(player, 0),
            InventoryRequest.Unequip(player, "HEAD"),
            InventoryRequest.Move(player, 3, 6),
        ), requests)
    }

    @Test
    fun gamepad_NavigatesAndConfirms_ToEquipAndMove() {
        open()
        // The first focus of the modal screen is its top-left slot: the HEAD equipment slot.
        assertEquals(InventoryScreen.EQUIP_PREFIX + "HEAD", focused())
        nav(UiDirection.DOWN)
        assertEquals(InventoryScreen.SLOT_PREFIX + 0, focused())
        confirm()
        assertEquals(InventoryTarget.Slot(0), system.held)
        nav(UiDirection.UP)
        confirm()
        assertEquals("cap", equipped["HEAD"]?.itemId)

        nav(UiDirection.DOWN)
        nav(UiDirection.RIGHT)
        assertEquals(InventoryScreen.SLOT_PREFIX + 1, focused())
        confirm()
        nav(UiDirection.RIGHT)
        nav(UiDirection.RIGHT)
        nav(UiDirection.RIGHT)
        confirm()
        assertEquals("coin", inventory.slots[4]?.itemId)
        assertNull(inventory.slots[1])
    }

    @Test
    fun refusal_ShowsOnTheStatusLine_AndKeepsTheItemHeld() {
        open()
        clickOn(InventoryScreen.SLOT_PREFIX + 1)
        clickOn(InventoryScreen.EQUIP_PREFIX + "HEAD")

        assertEquals("inventory.refused.not_equippable", InventoryScreen.find(system.screen!!, InventoryScreen.STATUS)!!.getComponent<UITextComponent>()!!.key)
        assertEquals(InventoryTarget.Slot(1), system.held)
        assertTrue(requests.isEmpty(), "refused before any request")
    }

    @Test
    fun refusalEventFromTheInventorySystem_ShowsOnTheStatusLine() {
        player.getComponent<InventoryComponent>()!!.inventory.slots.indices.forEach { i ->
            if (inventory.slots[i] == null) inventory.slots[i] = ItemStack("coin", 10)
        }
        open()
        clickOn(InventoryScreen.EQUIP_PREFIX + "HEAD")
        clickOn(InventoryScreen.SLOT_PREFIX + 1)

        assertEquals("hat", equipped["HEAD"]?.itemId, "no free slot: still worn")
        assertEquals("inventory.refused.inventory_full", InventoryScreen.find(system.screen!!, InventoryScreen.STATUS)!!.getComponent<UITextComponent>()!!.key)
    }

    @Test
    fun cancel_FirstLetsGo_ThenCloses_AndUnfreezes() {
        open()
        clickOn(InventoryScreen.SLOT_PREFIX + 0)
        frame(UiInputFrame(cancel = true))
        assertNull(system.held)
        assertTrue(system.isOpen)

        frame(UiInputFrame(cancel = true))
        assertFalse(system.isOpen)
        assertFalse(frozen)
        assertNull(system.owner)
    }

    @Test
    fun closeButton_Closes() {
        open()
        clickOn(InventoryScreen.CLOSE)
        assertFalse(system.isOpen)
    }

    @Test
    fun details_ShowTheHoveredItem_WithDurability() {
        open()
        val r = button(InventoryScreen.SLOT_PREFIX + 2).getComponent<UIElementComponent>()!!.rect
        frame(UiInputFrame(r.x + 1, r.y + 1))
        frame(UiInputFrame(r.x + 2, r.y + 2))

        val details = InventoryScreen.find(system.screen!!, InventoryScreen.DETAILS)!!.getComponent<UITextComponent>()!!
        assertEquals("inventory.details", details.key)
        assertEquals("item.board", details.args[0])
        val durability = InventoryScreen.find(system.screen!!, InventoryScreen.DURABILITY)!!.getComponent<UITextComponent>()!!
        assertEquals("inventory.durability", durability.key)
        assertEquals(listOf("4", "10"), durability.args)
    }

    @Test
    fun notPlaying_DoesNotOpen_AndStoppingCloses() {
        scene.isRunning = false
        open()
        assertFalse(system.isOpen)

        scene.isRunning = true
        open()
        assertTrue(system.isOpen)
        assertSame(scene, system.screen!!.parent)
        scene.isRunning = false
        system.update(0f)
        assertFalse(system.isOpen)
        assertSame(scene, system.screen!!.parent, "the scene keeps its own screen")
    }

    @Test
    fun actionOpensOnTheNextFrame_SoItsPressDoesNotAlsoMoveTheFocus() {
        openPressed = true
        frame(UiInputFrame(navigate = setOf(UiDirection.DOWN)))
        openPressed = false
        assertFalse(system.isOpen)
        frame(UiInputFrame())
        assertTrue(system.isOpen)
        assertEquals(InventoryScreen.EQUIP_PREFIX + "HEAD", focused())
    }

    @Test
    fun bindDefaults_AddsTheGameplayAction_Once() {
        val map = ActionMap()
        InventoryScreen.bindDefaults(map)
        assertEquals(InputContext.GAMEPLAY, map.definition(InventoryScreen.ACTION)?.context)
        assertEquals(2, map.definition(InventoryScreen.ACTION)?.defaults?.size)
        InventoryScreen.bindDefaults(map)
        assertEquals(2, map.definition(InventoryScreen.ACTION)?.defaults?.size)
    }

    @Test
    fun gameStrings_DefineEveryKeyTheScreenShows_InBothLanguages() {
        val refusals = listOf(
            InventoryRefusals.UNKNOWN_ITEM, InventoryRefusals.NO_INVENTORY, InventoryRefusals.NO_EQUIPMENT, InventoryRefusals.EMPTY_SLOT,
            InventoryRefusals.NOT_EQUIPPABLE, InventoryRefusals.NO_SLOT, InventoryRefusals.INVENTORY_FULL,
            InventoryScreenModel.NOT_EQUIPPABLE, InventoryScreenModel.WRONG_SLOT,
        )
        val keys = listOf(
            "inventory.title", "inventory.equipment", "inventory.items", "inventory.close", "inventory.count", "inventory.unknown",
            "inventory.details", "inventory.details.stack", "inventory.durability",
        ) + SkeletonConfig.DEFAULT_SLOT_IDS.map { "inventory.slot.$it" } + refusals.map { "inventory.refused.$it" }
        for (table in listOf("hud.properties", "hud_fr.properties")) {
            val props = Properties().apply { File("assets/Data/strings/game/$table").reader(Charsets.UTF_8).use { load(it) } }
            assertEquals(emptyList<String>(), keys.filter { props.getProperty(it).isNullOrBlank() }, table)
        }
    }
}
