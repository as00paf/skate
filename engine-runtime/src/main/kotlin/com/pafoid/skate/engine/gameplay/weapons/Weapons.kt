package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.items.Inventory
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext

/** The game's weapons; a game host gives it a [WeaponSet]. */
class WeaponLibrary(private val warn: (String) -> Unit = {}) {
    private var definitions: Map<String, WeaponDefinition> = emptyMap()

    val all: List<WeaponDefinition> get() = definitions.values.toList()

    operator fun get(id: String): WeaponDefinition? = definitions[id]

    /** An invalid set is ignored whole, with a warning, as the other game data sets are. */
    fun define(set: WeaponSet, ammoKnown: ((String) -> Boolean)? = null) {
        val problems = set.validate(ammoKnown)
        if (problems.isNotEmpty()) warn("Weapons ignored: ${problems.joinToString("; ")}")
        definitions = if (problems.isEmpty()) set.weapons.associateBy { it.id } else emptyMap()
    }
}

object Weapons {
    const val PRESET = "weapons"
    const val FIRE = "weapon.fire"
    const val AIM = "weapon.aim"
    const val RELOAD = "weapon.reload"
    const val NEXT = "weapon.next"
    const val PREVIOUS = "weapon.prev"

    private const val LEFT_MOUSE = 0
    private const val RIGHT_MOUSE = 1
    private const val RIGHT_BRACKET = ']'.code
    private const val LEFT_BRACKET = '['.code
    private const val FIRST_SLOT_KEY = '1'.code

    fun bindDefaults(map: ActionMap) {
        val defaults = listOf(
            FIRE to ActionBinding.MouseButton(LEFT_MOUSE),
            AIM to ActionBinding.MouseButton(RIGHT_MOUSE),
            RELOAD to ActionBinding.Key('R'.code),
            NEXT to ActionBinding.Key(RIGHT_BRACKET),
            PREVIOUS to ActionBinding.Key(LEFT_BRACKET),
        ) + WeaponSlot.entries.map { it.action to ActionBinding.Key(FIRST_SLOT_KEY + it.ordinal) }
        for ((id, binding) in defaults) {
            if (map.definition(id) == null) {
                map.define(ActionDefinition(id, InputContext.GAMEPLAY, "Weapons", defaults = listOf(binding)))
            }
        }
    }

    fun register() = ActionPresets.register(PRESET, ::bindDefaults)
}

/** Reserve ammo is an item in the holder's [Inventory]; these keep that rule in one place. */
object Ammo {
    /** A weapon with no ammo item never runs out. */
    fun reserve(inventory: Inventory?, ammoType: String): Int =
        if (ammoType.isBlank()) Int.MAX_VALUE else inventory?.count(ammoType) ?: 0

    /** Takes up to [count] of [ammoType] across stacks; returns how many were taken. */
    @Suppress("LoopWithTooManyJumpStatements") // skips empty and foreign slots
    fun take(inventory: Inventory, ammoType: String, count: Int): Int {
        var left = count
        for (slot in inventory.slots.indices) {
            if (left <= 0) break
            val stack = inventory.slots[slot] ?: continue
            if (stack.itemId != ammoType) continue
            left -= inventory.remove(slot, left)?.count ?: 0
        }
        return count - left
    }
}
