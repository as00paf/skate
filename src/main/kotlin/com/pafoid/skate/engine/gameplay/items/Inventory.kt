package com.pafoid.skate.engine.gameplay.items

/** Works on the [slots] list it is given, so an `InventoryComponent` can keep the serialized list. */
class Inventory(val slots: MutableList<ItemStack?>) {

    constructor(capacity: Int) : this(MutableList(capacity.coerceAtLeast(0)) { null })

    val capacity: Int get() = slots.size

    fun count(itemId: String): Int = slots.sumOf { if (it?.itemId == itemId) it.count else 0 }

    fun contains(itemId: String): Boolean = slots.any { it?.itemId == itemId }

    /** Free space in partial stacks plus empty slots. */
    fun room(def: ItemDef): Int = slots.sumOf { s ->
        when {
            s == null -> def.stackLimit
            s.itemId == def.id -> (def.stackLimit - s.count).coerceAtLeast(0)
            else -> 0
        }
    }

    /** Tops up partial stacks first, then empty slots. Returns the overflow; new stacks start at full durability. */
    fun add(def: ItemDef, count: Int): Int {
        var left = count.coerceAtLeast(0)
        for (s in slots) {
            if (left == 0) break
            if (s == null || s.itemId != def.id) continue
            val moved = minOf(left, def.stackLimit - s.count).coerceAtLeast(0)
            s.count += moved
            left -= moved
        }
        for (i in slots.indices) {
            if (left == 0) break
            if (slots[i] != null) continue
            val moved = minOf(left, def.stackLimit)
            slots[i] = ItemStack(def.id, moved, def.maxDurability)
            left -= moved
        }
        return left
    }

    /** Durability kept; false when no slot is empty. */
    fun put(stack: ItemStack): Boolean {
        val free = slots.indexOfFirst { it == null }
        if (free < 0) return false
        slots[free] = stack
        return true
    }

    /** Null for an empty or invalid slot. */
    fun remove(slot: Int, count: Int): ItemStack? {
        val s = slots.getOrNull(slot) ?: return null
        if (count <= 0) return null
        if (count >= s.count) {
            slots[slot] = null
            return s
        }
        s.count -= count
        return s.copy(count = count)
    }

    /** Merges a stack of the same item up to [ItemDef.maxStack], otherwise swaps. Unknown items only swap. */
    fun move(from: Int, to: Int, db: ItemDatabase) {
        if (from == to || from !in slots.indices || to !in slots.indices) return
        val a = slots[from] ?: return
        val b = slots[to]
        val def = db[a.itemId]
        if (b != null && def != null && b.itemId == a.itemId && a.durability == null && b.durability == null) {
            val moved = minOf(a.count, def.stackLimit - b.count).coerceAtLeast(0)
            b.count += moved
            a.count -= moved
            if (a.count == 0) slots[from] = null
            return
        }
        slots[from] = b
        slots[to] = a
    }

    /**
     * Returns how many moved. An item with durability, or one [db] does not know, keeps its durability and needs an
     * empty slot.
     */
    fun transferTo(slot: Int, count: Int, target: Inventory, db: ItemDatabase): Int {
        val s = slots.getOrNull(slot) ?: return 0
        val wanted = minOf(count, s.count)
        if (wanted <= 0 || target === this) return 0
        val def = db[s.itemId]
        val moved = if (def == null || s.durability != null) {
            if (target.put(s.copy(count = wanted))) wanted else 0
        } else {
            wanted - target.add(def, wanted)
        }
        if (moved > 0) remove(slot, moved)
        return moved
    }

    /** True when it broke and was removed. Items without [ItemDef.maxDurability] never wear. */
    fun wear(slot: Int, amount: Int, db: ItemDatabase): Boolean {
        val s = slots.getOrNull(slot) ?: return false
        if (db[s.itemId]?.maxDurability == null) return false
        val left = (s.durability ?: 0) - amount
        if (left > 0) {
            s.durability = left
            return false
        }
        slots[slot] = null
        return true
    }
}
