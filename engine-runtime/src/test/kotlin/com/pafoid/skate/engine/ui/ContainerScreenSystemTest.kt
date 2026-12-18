package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InteractionSystem
import com.pafoid.skate.engine.ecs.systems.InventorySystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.ContainerOpened
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/** The container screen opens on ContainerOpened, moves items both ways and closes out of range. */
class ContainerScreenSystemTest {

    private val events = EventSystem()
    private val items = ItemDatabase().apply {
        register(ItemDef("coin", nameKey = "item.coin", maxStack = 10))
        register(ItemDef("board", nameKey = "item.board", maxDurability = 50))
        register(ItemDef("hat", nameKey = "item.hat"))
    }
    private val player = GameObject("Player").addComponent(Transform()).addComponent(PlayerController())
        .addComponent(InventoryComponent(3).apply { inventory.put(ItemStack("board", 1, durability = 12)) })
    private val chest = GameObject("Chest").addComponent(Transform(Vector3f(0f, 0f, 1f)))
        .addComponent(InteractableComponent(actionId = Interaction.OPEN, promptKey = "prompt.open", radius = 1.5f))
        .addComponent(InventoryComponent(4).apply {
            inventory.put(ItemStack("coin", 7))
            inventory.put(ItemStack("hat", 1))
        })
    private val scene = playingLevel(UiKind.CONTAINER_SCREEN).apply {
        addChild(player)
        addChild(chest)
    }
    private val inventorySystem = InventorySystem(events, items).also { it.init(scene) }
    private var pressF = false
    private val interaction = InteractionSystem(events, pressed = { pressF }, controlled = { true }).also { it.init(scene) }
    private val transforms = TransformSystem().also { it.init(scene) }
    private val contexts = InputContextStack.withDefaults()
    private val system = ContainerScreenSystem(events, items, inputContexts = { contexts }).also { it.init(scene) }

    private val screenSize = UiScreenSize(1920, 1080)
    private val layout = UiLayoutSystem(screen = { screenSize })
    private val input = UiInputSystem { UiInputFrame() }
    private val transfers = mutableListOf<InventoryRequest.Transfer>()

    init {
        events.subscribe<InventoryRequest.Transfer> { transfers += it }
    }

    private val bag get() = player.getComponent<InventoryComponent>()!!.inventory
    private val box get() = chest.getComponent<InventoryComponent>()!!.inventory

    /** One game frame: transforms, interaction (F when [f]), then the screen, its layout and the UI input [ui]. */
    private fun frame(ui: UiInputFrame = UiInputFrame(), f: Boolean = false) {
        pressF = f
        transforms.update(0f)
        interaction.update(0f)
        system.update(0f)
        layout.layoutCanvas(system.screen!!, screenSize)
        input.process(listOf(system.screen!!), ui)
    }

    /** Presses F at the chest; the screen shows on the next frame. */
    private fun openChest() {
        frame(f = true)
        frame()
    }

    private fun slot(side: ContainerSide, i: Int) = ContainerScreen.find(system.screen!!, side.prefix + i)!!
    private fun label(side: ContainerSide, i: Int) = slot(side, i).getComponent<UIButtonComponent>()!!.labelKey
    private fun text(name: String) = ContainerScreen.find(system.screen!!, name)!!.getComponent<UITextComponent>()!!

    private fun clickOn(go: GameObject) {
        val r = go.getComponent<UIElementComponent>()!!.rect
        val x = r.x + r.w / 2
        val y = r.y + r.h / 2
        frame(UiInputFrame(x, y))
        frame(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
        frame(UiInputFrame(x, y, pointerReleased = true))
    }

    private fun focused() = UiTree.elements(system.screen!!).firstOrNull { it.go.uId == input.focusedId }?.go?.name

    @Test
    fun opensOnContainerOpened_OneFrameLater_ShowingBothInventories() {
        val opened = mutableListOf<ContainerOpened>()
        events.subscribe<ContainerOpened> { opened += it }
        frame(f = true)
        assertEquals(1, opened.size, "F at the chest publishes ContainerOpened")
        assertFalse(system.isOpen, "not in the frame of the press: it would also confirm the first slot")
        frame()
        assertTrue(system.isOpen)
        assertSame(player, system.opener)
        assertSame(chest, system.container)
        assertSame(scene, system.screen!!.parent, "the scene's own screen")

        assertEquals("item.board", label(ContainerSide.OWN, 0))
        assertEquals("", label(ContainerSide.OWN, 1))
        assertEquals("item.coin", label(ContainerSide.STORED, 0))
        assertEquals("item.hat", label(ContainerSide.STORED, 1))
        assertEquals(3, ContainerScreen.find(system.screen!!, ContainerScreen.gridName(ContainerSide.OWN))!!.children.size)
        assertEquals(4, ContainerScreen.find(system.screen!!, ContainerScreen.gridName(ContainerSide.STORED))!!.children.size)
        val count = ContainerScreen.find(slot(ContainerSide.STORED, 0), InventoryScreen.COUNT)!!.getComponent<UITextComponent>()!!
        assertEquals("inventory.count", count.key)
        assertEquals(listOf("7"), count.args)
    }

    @Test
    fun theMouseMovesAnItemEachWay_WithTransferRequests() {
        openChest()
        clickOn(slot(ContainerSide.STORED, 0))
        assertEquals(listOf(InventoryRequest.Transfer(chest, 0, player)), transfers)
        assertEquals(7, bag.count("coin"))
        assertEquals(0, box.count("coin"))
        frame()
        assertEquals("", label(ContainerSide.STORED, 0), "redrawn from the components")
        assertEquals("item.coin", label(ContainerSide.OWN, 1))

        clickOn(slot(ContainerSide.OWN, 0))
        assertEquals(InventoryRequest.Transfer(player, 0, chest), transfers.last())
        assertEquals(ItemStack("board", 1, 12), box.slots.first { it?.itemId == "board" }, "wear kept")
        assertNull(bag.slots[0])
    }

    @Test
    fun theGamepadMovesAnItemEachWay() {
        openChest()
        assertEquals(ContainerSide.OWN.prefix + 0, focused(), "focus starts on the first slot of the player's side")
        frame(UiInputFrame(confirm = true))
        assertEquals(InventoryRequest.Transfer(player, 0, chest), transfers.single())
        assertEquals(1, box.count("board"))

        // Right goes along the player's 3 slots, then crosses to the container's side.
        val visited = (1..4).map {
            frame(UiInputFrame(navigate = setOf(UiDirection.RIGHT)))
            focused()
        }
        val own = ContainerSide.OWN.prefix
        val stored = ContainerSide.STORED.prefix
        assertEquals(listOf(own + 1, own + 2, stored + 0, stored + 1), visited)
        frame(UiInputFrame(confirm = true))
        assertEquals(InventoryRequest.Transfer(chest, 1, player), transfers.last())
        assertEquals(1, bag.count("hat"))
    }

    @Test
    fun closesWhenThePlayerLeavesTheRadius() {
        openChest()
        player.getComponent<Transform>()!!.translation.set(0f, 0f, -0.4f)
        frame()
        assertTrue(system.isOpen, "1.4 m away: still in reach")
        player.getComponent<Transform>()!!.translation.set(0f, 0f, -1f)
        frame()
        assertFalse(system.isOpen, "2 m away: out of the 1.5 m radius")
        assertNull(system.opener)
        assertNull(contexts.entries().firstOrNull { it.owner == "container-screen" })
    }

    @Test
    fun closesWhenTheContainerIsDestroyed_OrOnCancel_OrClose() {
        openChest()
        frame(UiInputFrame(cancel = true))
        assertFalse(system.isOpen)

        openChest()
        clickOn(ContainerScreen.find(system.screen!!, ContainerScreen.CLOSE)!!)
        assertFalse(system.isOpen)

        openChest()
        chest.destroy()
        frame()
        assertFalse(system.isOpen)
    }

    @Test
    fun theGameKeepsRunning_AndOnlyUiBoundInputIsTaken() {
        openChest()
        val entry = contexts.entries().single { it.owner == "container-screen" }
        assertEquals(InputContext.UI, entry.context)
        assertEquals(ContextBlocking.CONSUME_BOUND, entry.blocking)
    }

    @Test
    fun aFullSide_ShowsOnTheStatusLine() {
        // Fill the chest so the board cannot go in.
        box.put(ItemStack("board", 1, 3))
        box.put(ItemStack("hat", 1))
        openChest()
        clickOn(slot(ContainerSide.OWN, 0))
        assertEquals("inventory.container.full", text(ContainerScreen.STATUS).key)
        assertEquals(1, bag.count("board"), "nothing moved")

        // The player's bag is full too (3 slots), so the coins cannot come in.
        bag.put(ItemStack("hat", 1))
        bag.put(ItemStack("hat", 1))
        frame()
        clickOn(slot(ContainerSide.STORED, 0))
        assertEquals("inventory.refused.inventory_full", text(ContainerScreen.STATUS).key)
    }

    @Test
    fun hoveringASlot_ShowsItsNameAndCount() {
        openChest()
        val r = slot(ContainerSide.STORED, 0).getComponent<UIElementComponent>()!!.rect
        frame(UiInputFrame(r.x + r.w / 2, r.y + r.h / 2))
        frame(UiInputFrame(r.x + r.w / 2, r.y + r.h / 2))
        assertEquals("inventory.details.stack", text(ContainerScreen.DETAILS).key)
        assertEquals(listOf("item.coin", "7"), text(ContainerScreen.DETAILS).args)
    }

    @Test
    fun notWhileTheSceneIsStopped() {
        scene.isRunning = false
        events.publish(ContainerOpened(player, chest))
        system.update(0f)
        system.update(0f)
        assertFalse(system.isOpen)
        assertSame(scene, system.screen!!.parent, "the scene keeps its own screen")
    }

    @Test
    fun everyKeyHasAnEnglishAndFrenchString() {
        val tables = listOf("hud.properties", "hud_fr.properties").map { name ->
            Properties().apply { File("assets/Data/strings/game/$name").reader(Charsets.UTF_8).use(::load) }
        }
        val keys = listOf("inventory.container.title", "inventory.container.yours", "inventory.container.contents",
            "inventory.container.full", "inventory.close", "prompt.open", "inventory.refused.inventory_full", "inventory.details.stack")
        for (key in keys) tables.forEach { assertNotNull(it.getProperty(key), key) }
    }
}
