package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.combat.DamageMath
import com.pafoid.skate.engine.gameplay.combat.DamageTypes
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.items.ItemStack
import imgui.ImGui

private const val HEALTH = "component.HealthComponent"
private const val INVENTORY = "component.InventoryComponent"
private const val EQUIPMENT = "component.EquipmentComponent"

/**
 * Edits of the health, inventory and equipment maps and lists (GPL-42), free of ImGui so they are tested. They change
 * the component in place; the inspector's edit tracker turns each change into one undo step.
 */
object ItemComponentEdits {
    private val RESISTANCE = 0f..DamageMath.MAX_RESISTANCE

    fun setResistance(health: HealthComponent, type: String, value: Float) {
        health.resistances[type] = value.coerceIn(RESISTANCE)
    }

    /** Adds [type] at 0; unchanged when it is blank or already there. */
    fun addResistance(health: HealthComponent, type: String) {
        if (type.isNotBlank() && type !in health.resistances) health.resistances[type] = 0f
    }

    fun removeResistance(health: HealthComponent, type: String) {
        health.resistances.remove(type)
    }

    /** The damage types of [types] the component has no resistance to yet, for Add Resistance. */
    fun missingResistances(health: HealthComponent, types: List<String>): List<String> = types.filter { it !in health.resistances }

    /** Puts one [itemId] in slot [index] (its full durability), or empties it (null); an unknown item is refused. */
    fun setSlot(inventory: InventoryComponent, index: Int, itemId: String?, items: ItemDatabase): Boolean {
        if (index !in 0 until inventory.capacity) return false
        inventory.inventory // sized to the capacity
        val slots = inventory.slots
        if (itemId == null) {
            slots[index] = null
            return true
        }
        val def = items[itemId] ?: return false
        slots[index] = ItemStack(def.id, 1, def.maxDurability)
        return true
    }

    /** The count of slot [index], from 1 to the item's stack limit (1 for an item the database doesn't know). */
    fun setCount(inventory: InventoryComponent, index: Int, count: Int, items: ItemDatabase) {
        val stack = inventory.slots.getOrNull(index) ?: return
        stack.count = count.coerceIn(1, stackLimit(stack.itemId, items))
    }

    /** The durability of slot [index], from 0 to the item's maximum; ignored for items that never wear out. */
    fun setDurability(inventory: InventoryComponent, index: Int, durability: Int, items: ItemDatabase) {
        val stack = inventory.slots.getOrNull(index) ?: return
        val max = items[stack.itemId]?.maxDurability ?: stack.durability ?: return
        stack.durability = durability.coerceIn(0, max)
    }

    fun stackLimit(itemId: String, items: ItemDatabase): Int = items[itemId]?.stackLimit ?: 1

    /** Items that can be worn in [slot]. */
    fun equipChoices(slot: String, items: ItemDatabase): List<ItemDef> = items.all.filter { it.equip?.slot == slot }

    /** Wears [itemId] in [slot] (one of it, full durability), or takes the slot's item off (null). */
    fun equip(equipment: EquipmentComponent, slot: String, itemId: String?, items: ItemDatabase) {
        if (itemId == null) {
            equipment.equipped.remove(slot)
            return
        }
        val def = items[itemId] ?: return
        equipment.equipped[slot] = ItemStack(def.id, 1, def.maxDurability)
    }

    /** The slots to show: the character's (its skeleton config's), then any other slot something is worn in. */
    fun equipSlots(character: GameObject?, equipment: EquipmentComponent): List<String> {
        val offered = character?.let { runCatching { SkeletonConfigs.configOf(it).slotIds }.getOrNull() }.orEmpty()
        return (offered + equipment.equipped.keys).distinct()
    }
}

/**
 * The items the pickers offer (GPL-42): the registered item sets and the project's `Assets/Items/`, read again when a
 * picker opens so new and edited item files show up.
 */
internal object InspectorItems {
    private var db = ItemDatabase()
    private var loaded = false

    fun get(engine: Engine): ItemDatabase {
        if (!loaded) refresh(engine)
        return db
    }

    fun refresh(engine: Engine): ItemDatabase {
        // Without a readable project (a fresh editor) the engine's item sets still load.
        db = ItemDatabase().also { d -> runCatching { ItemSets.load(d, engine.assetsManager.paths.projectRoot) }.onFailure { ItemSets.load(d, null) } }
        loaded = true
        return db
    }
}

/** Health inspector (GPL-42): the generic rows, then the resistances by damage type with Add Resistance. */
fun HealthComponent.imgui(engine: Engine) {
    reflectedImgui(engine, skip = setOf("resistances"))
    val strings = engine.stringManager
    val health = this
    listHeader(strings, "$HEALTH.resistances", resistances.size)
    var removed: String? = null
    resistances.entries.toList().forEachIndexed { i, (type, value) ->
        ImGui.pushID("health.resistance.$i")
        MImGui.row(type, "health.resistance.$type", labelExtra = { Tooltips.showIfPresent(strings, "$HEALTH.resistances.value.tooltip") }) {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() - MImGui.buttonWidth("-") - ImGui.getStyle().itemSpacingX)
            val v = floatArrayOf(value)
            if (ImGui.sliderFloat("##value", v, 0f, DamageMath.MAX_RESISTANCE, "%.2f")) ItemComponentEdits.setResistance(health, type, v[0])
            Tooltips.showIfPresent(strings, "$HEALTH.resistances.value.tooltip")
            ImGui.sameLine()
            if (strings.tipped(ImGui.button("-##remove"), "inspector.list.remove")) removed = type
        }
        ImGui.popID()
    }
    removed?.let { ItemComponentEdits.removeResistance(health, it) }
    ImGui.setNextItemWidth(-1f)
    if (ImGui.beginCombo("##health.resistance.add", strings.getString("$HEALTH.resistances.add"))) {
        val types = ItemComponentEdits.missingResistances(health, DamageTypes.ids(engine.assetsManager.paths.projectRoot))
        if (types.isEmpty()) ImGui.textDisabled(strings.getString("$HEALTH.resistances.none"))
        types.forEach { type -> if (ImGui.selectable("$type##add_$type")) ItemComponentEdits.addResistance(health, type) }
        ImGui.endCombo()
    }
    Tooltips.showIfPresent(strings, "$HEALTH.resistances.add.tooltip")
}

/** Inventory inspector (GPL-42): capacity, then one row per slot with an item picker, its count and durability. */
fun InventoryComponent.imgui(engine: Engine) {
    reflectedImgui(engine, skip = setOf("slots"))
    val strings = engine.stringManager
    val inventory = this
    listHeader(strings, "$INVENTORY.slots", slots.count { it != null })
    val items = InspectorItems.get(engine)
    for (i in 0 until capacity) {
        val stack = slots.getOrNull(i)
        ImGui.pushID("inventory.slot.$i")
        MImGui.row(strings.getString("$INVENTORY.slots.slot", (i + 1).toString()), "inventory.slot.$i",
            labelExtra = { Tooltips.showIfPresent(strings, "$INVENTORY.slots.item.tooltip") }) {
            itemCombo(engine, strings, stack?.itemId, "$INVENTORY.slots.empty", { InspectorItems.refresh(engine).all.toList() }) { id ->
                ItemComponentEdits.setSlot(inventory, i, id, InspectorItems.get(engine))
            }
            Tooltips.showIfPresent(strings, "$INVENTORY.slots.item.tooltip")
        }
        if (stack != null) {
            val limit = ItemComponentEdits.stackLimit(stack.itemId, items)
            if (limit > 1) inspectorRow(strings, "inventory.count.$i", "$INVENTORY.slots.count") {
                val v = intArrayOf(stack.count)
                ImGui.setNextItemWidth(-1f)
                if (MImGui.dragIntRanged("##count", v, 0.1f, FieldRange(1.0, limit.toDouble(), 0.0))) ItemComponentEdits.setCount(inventory, i, v[0], items)
            }
            val max = items[stack.itemId]?.maxDurability ?: stack.durability
            if (max != null) inspectorRow(strings, "inventory.durability.$i", "$INVENTORY.slots.durability") {
                val v = intArrayOf(stack.durability ?: max)
                ImGui.setNextItemWidth(-1f)
                if (MImGui.dragIntRanged("##durability", v, 0.2f, FieldRange(0.0, max.toDouble(), 0.0))) ItemComponentEdits.setDurability(inventory, i, v[0], items)
            }
        }
        ImGui.popID()
    }
}

/** Equipment inspector (GPL-42): one row per slot of the character, each with the items that can be worn there. */
fun EquipmentComponent.imgui(engine: Engine) {
    reflectedImgui(engine, skip = setOf("equipped"))
    val strings = engine.stringManager
    val equipment = this
    listHeader(strings, "$EQUIPMENT.equipped", equipped.size)
    ItemComponentEdits.equipSlots(gameObject, this).forEach { slot ->
        ImGui.pushID("equipment.slot.$slot")
        MImGui.row(slot, "equipment.slot.$slot", labelExtra = { Tooltips.showIfPresent(strings, "$EQUIPMENT.equipped.item.tooltip") }) {
            itemCombo(engine, strings, equipped[slot]?.itemId, "$EQUIPMENT.equipped.empty",
                { ItemComponentEdits.equipChoices(slot, InspectorItems.refresh(engine)) }) { id ->
                ItemComponentEdits.equip(equipment, slot, id, InspectorItems.get(engine))
            }
            Tooltips.showIfPresent(strings, "$EQUIPMENT.equipped.item.tooltip")
        }
        ImGui.popID()
    }
    wrappedHint(strings.getString("$EQUIPMENT.equipped.hint"))
}

/** A title with the entry count and its tooltip; it wraps in a narrow dock. */
private fun listHeader(strings: StringManager, key: String, count: Int) {
    ImGui.spacing()
    ImGui.pushTextWrapPos(0f)
    ImGui.textUnformatted("${strings.getString(key)} ($count)")
    ImGui.popTextWrapPos()
    Tooltips.showIfPresent(strings, key + Tooltips.SUFFIX)
    ImGui.separator()
}

/**
 * An item picker: [current] (or the [emptyKey] text), the [choices] listed when it opens (read then), and an entry
 * that empties it. A missing item stays shown, marked, so it can be replaced.
 */
private fun itemCombo(
    engine: Engine, strings: StringManager, current: String?, emptyKey: String,
    choices: () -> List<ItemDef>, pick: (String?) -> Unit,
) {
    val empty = strings.getString(emptyKey)
    val known = current == null || InspectorItems.get(engine)[current] != null
    val preview = when {
        current == null -> empty
        known -> current
        else -> strings.getString("inspector.item.missing", current)
    }
    ImGui.setNextItemWidth(-1f)
    if (ImGui.beginCombo("##item", preview)) {
        if (ImGui.selectable("$empty##none", current == null)) pick(null)
        choices().forEach { def -> if (ImGui.selectable("${def.id}##${def.id}", def.id == current)) pick(def.id) }
        ImGui.endCombo()
    }
}
