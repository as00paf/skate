package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.gameplay.combat.DamageMath
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.items.ItemStack
import imgui.ImGui
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/** GPL-42: the health resistances, inventory slots and worn items are drawn, edited with pickers, and undoable. */
class ItemComponentInspectorsTest {
    private companion object {
        const val SET = "test.gpl42"
    }

    private val items = ItemDatabase().apply {
        register(ItemDef("coin", maxStack = 99))
        register(ItemDef("board", maxDurability = 50))
        register(ItemDef("cap", equip = EquipDef("HEAD")))
        register(ItemDef("shades", equip = EquipDef("EYES")))
    }

    @Test
    fun Resistances_AreAddedOnceClampedAndRemoved() {
        val health = HealthComponent()
        ItemComponentEdits.addResistance(health, "fire")
        ItemComponentEdits.addResistance(health, "fire")
        ItemComponentEdits.addResistance(health, " ")
        assertEquals(mapOf("fire" to 0f), health.resistances)
        ItemComponentEdits.setResistance(health, "fire", 2f)
        assertEquals(DamageMath.MAX_RESISTANCE, health.resistances["fire"])
        ItemComponentEdits.setResistance(health, "fire", -1f)
        assertEquals(0f, health.resistances["fire"])
        assertEquals(listOf("physical"), ItemComponentEdits.missingResistances(health, listOf("physical", "fire")))
        ItemComponentEdits.removeResistance(health, "fire")
        assertTrue(health.resistances.isEmpty())
    }

    @Test
    fun InventorySlots_TakeKnownItems_WithCountAndDurabilityInRange() {
        val inventory = InventoryComponent(capacity = 3)
        val list = inventory.slots
        assertTrue(ItemComponentEdits.setSlot(inventory, 0, "coin", items))
        assertTrue(ItemComponentEdits.setSlot(inventory, 2, "board", items))
        assertFalse(ItemComponentEdits.setSlot(inventory, 1, "ghost", items), "unknown item")
        assertFalse(ItemComponentEdits.setSlot(inventory, 3, "coin", items), "past the capacity")
        assertEquals(listOf("coin", null, "board"), inventory.slots.map { it?.itemId })
        assertEquals(50, inventory.slots[2]!!.durability, "a new item is at full durability")
        assertSame(list, inventory.slots, "edited in place: the Inventory view keeps working")

        ItemComponentEdits.setCount(inventory, 0, 500, items)
        assertEquals(99, inventory.slots[0]!!.count)
        ItemComponentEdits.setCount(inventory, 2, 5, items)
        assertEquals(1, inventory.slots[2]!!.count, "not stackable")
        ItemComponentEdits.setDurability(inventory, 2, 80, items)
        assertEquals(50, inventory.slots[2]!!.durability)
        ItemComponentEdits.setDurability(inventory, 0, 3, items)
        assertNull(inventory.slots[0]!!.durability, "coins never wear out")

        ItemComponentEdits.setSlot(inventory, 0, null, items)
        assertNull(inventory.slots[0])
        assertEquals(listOf(null, null, "board"), inventory.slots.map { it?.itemId })
    }

    @Test
    fun Equipment_OffersOnlyItemsForTheSlot_AndShowsTheCharactersSlots() {
        assertEquals(listOf("cap"), ItemComponentEdits.equipChoices("HEAD", items).map { it.id })
        val equipment = EquipmentComponent(linkedMapOf("WINGS" to ItemStack("wings", 1)))
        ItemComponentEdits.equip(equipment, "HEAD", "cap", items)
        ItemComponentEdits.equip(equipment, "EYES", "ghost", items)
        assertEquals(setOf("WINGS", "HEAD"), equipment.equipped.keys)
        ItemComponentEdits.equip(equipment, "WINGS", null, items)
        assertEquals(setOf("HEAD"), equipment.equipped.keys)

        val character = GameObject("Hero").addComponent(equipment)
        equipment.equipped["WINGS"] = ItemStack("wings", 1)
        val slots = ItemComponentEdits.equipSlots(character, equipment)
        assertEquals(listOf("HEAD", "EYES", "NECK", "TORSO", "LEGS", "FEET", "HANDS", "WINGS"), slots, "humanoid slots, then the extra one")
    }

    @Test
    fun AnInPlaceEdit_IsOneUndoableChange() {
        val health = HealthComponent()
        val tracker = InspectorEditTracker(clock = { 0L })
        tracker.track(health) { ItemComponentEdits.addResistance(health, "fire") }
        tracker.track(health) { ItemComponentEdits.setResistance(health, "fire", 0.4f) }
        val edit = tracker.settle(anyItemActive = false).single()
        val command = EditComponentFieldsCommand(edit.component, edit.changes)
        command.undo()
        assertTrue(health.resistances.isEmpty())
        command.execute()
        assertEquals(mapOf("fire" to 0.4f), health.resistances)

        val inventory = InventoryComponent(capacity = 2)
        val list = inventory.slots
        tracker.track(inventory) { ItemComponentEdits.setSlot(inventory, 1, "board", items) }
        val undo = tracker.settle(false).single().let { EditComponentFieldsCommand(it.component, it.changes) }
        undo.undo()
        assertEquals(listOf(null, null), inventory.slots)
        assertSame(list, inventory.slots, "refilled in place")
    }

    private val requested = mutableSetOf<String>()
    private val strings = mockk<StringManager>(relaxed = true) {
        every { getString(any()) } answers { firstArg<String>().also { requested += it } }
        every { getString(any(), *anyVararg()) } answers { firstArg<String>().also { requested += it } }
        every { hasString(any()) } returns true
    }
    private val engine = mockk<Engine>(relaxed = true) {
        every { stringManager } returns strings
        every { assetsManager } returns mockk<AssetsManager>(relaxed = true) { every { paths } returns AssetPaths() }
        every { eventSystem } returns EventSystem()
    }

    // The pickers read the registered item sets: one with a stackable and a wearing item.
    private val itemDir: File = kotlin.io.path.createTempDirectory("gpl42").toFile()

    @AfterEach
    fun cleanup() {
        MImGui.strings = null
        ItemSets.unregister(SET)
        itemDir.deleteRecursively()
    }

    @Test
    fun TheInspectorsDrawEveryEntryWithoutImGuiErrors() {
        val health = HealthComponent().apply { resistances["fire"] = 0.3f; resistances["impact"] = 0.1f }
        val files = listOf(
            File(itemDir, "coin.item.json").apply { writeText("""{ "id": "t.coin", "maxStack": 99 }""") },
            File(itemDir, "board.item.json").apply { writeText("""{ "id": "t.board", "maxDurability": 50 }""") },
            File(itemDir, "cap.item.json").apply { writeText("""{ "id": "t.cap", "equip": { "slot": "HEAD" } }""") },
        )
        ItemSets.register(SET, files.map { it.absolutePath })
        InspectorItems.refresh(engine)
        val inventory = InventoryComponent(capacity = 3).apply {
            slots[0] = ItemStack("t.coin", 2)
            slots[2] = ItemStack("t.board", 1, 20)
            slots[1] = ItemStack("gone", 1, 4)
        }
        val equipment = EquipmentComponent(linkedMapOf("HEAD" to ItemStack("t.cap", 1), "WINGS" to ItemStack("gone", 1)))
        GameObject("Hero").addComponent(health).addComponent(inventory).addComponent(equipment)
        val asserts = mutableListOf<String>()
        MImGui.strings = strings
        ImGui.createContext()
        ImGui.setAssertCallback(object : ImAssertCallback() {
            override fun imAssertCallback(assertion: String, line: Int, file: String) { asserts += "$assertion ($file:$line)" }
        })
        try {
            val io = ImGui.getIO()
            io.iniFilename = null
            io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
            io.setDisplaySize(1200f, 1000f)
            io.deltaTime = 1f / 60f
            ImGuiStyleManager.invalidate()
            ImGuiStyleManager.sync("dark")
            repeat(2) {
                ImGui.newFrame()
                ImGui.begin("Properties##gpl42")
                health.imgui(engine)
                inventory.imgui(engine)
                equipment.imgui(engine)
                ImGui.end()
                ImGui.render()
            }
        } finally {
            ImGui.destroyContext()
        }
        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        val keys = listOf("component.HealthComponent.resistances", "component.HealthComponent.resistances.add",
            "component.InventoryComponent.slots", "component.InventoryComponent.slots.slot", "component.InventoryComponent.slots.count",
            "component.InventoryComponent.slots.durability", "component.EquipmentComponent.equipped", "inspector.item.missing")
        assertEquals(emptyList<String>(), keys.filterNot { it in requested }, "not drawn")
        assertEquals(2, inventory.slots[0]!!.count, "drawing changes nothing")
    }

    @Test
    fun EveryStringExistsInEnglishAndFrench() {
        fun table(name: String) = Properties().also { p -> File("src/main/resources/editor/strings/$name").reader(Charsets.UTF_8).use(p::load) }
        val en = table("components.properties")
        val fr = table("components_fr.properties")
        val keys = en.keys.map { it.toString() }.filter {
            it.startsWith("component.HealthComponent.resistances") || it.startsWith("component.InventoryComponent.slots") ||
                it.startsWith("component.EquipmentComponent.equipped") || it == "inspector.item.missing"
        }
        assertTrue(keys.size >= 16, keys.toString())
        assertEquals(emptyList<String>(), keys.filterNot { fr.containsKey(it) })
    }
}
