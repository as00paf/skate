package com.pafoid.skate.engine.gameplay.currency

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.events.GameplayEvent
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/** [delta] is what was actually applied after clamping. */
data class CurrencyChanged(val currency: String, val old: Long, val new: Long, val delta: Long, val reason: String) :
    GameplayEvent("currency.changed")

data class CurrencySpendFailed(val currency: String, val needed: Long, val have: Long) :
    GameplayEvent("currency.spendFailed")

/**
 * The player's wallet for one game's [CurrencySet], kept per save slot in the `currency` section. Spending never goes
 * under a currency's `min`, adding clamps to its `max`. Unknown ids are warned about once and ignored. One class for
 * the wallet and its save codec: splitting it would only spread the shared balances.
 */
@Suppress("TooManyFunctions")
class CurrencyService(
    private val publish: (Event) -> Unit = {},
    private val warn: (String) -> Unit = {},
) : SaveParticipant {
    private var definitions: Map<String, CurrencyDefinition> = emptyMap()
    private val balances = LinkedHashMap<String, Long>()
    private val warned = HashSet<String>()

    val all: List<CurrencyDefinition> get() = definitions.values.toList()

    fun define(set: CurrencySet) {
        val problems = set.validate()
        if (problems.isNotEmpty()) warn("Currencies ignored: ${problems.joinToString("; ")}")
        definitions = if (problems.isEmpty()) set.currencies.associateBy { it.id } else emptyMap()
        balances.keys.retainAll(definitions.keys)
        warned.clear()
        for (definition in definitions.values) {
            val kept = balances[definition.id] ?: definition.initial
            balances[definition.id] = kept.coerceIn(definition.min, definition.max)
        }
    }

    fun balance(id: String): Long = if (id in definitions) balances[id] ?: 0 else 0

    fun canAfford(cost: Cost): Boolean = cost.all { (id, amount) ->
        val definition = definitions[id]
        definition != null && amount >= 0 && balance(id) - amount >= definition.min
    }

    /** Returns the amount actually added, which is less than [amount] at the cap. */
    fun add(id: String, amount: Long, reason: String = ""): Long {
        val definition = known(id)
        if (definition == null || amount <= 0) return 0
        return change(definition, saturatedPlus(balance(id), amount), reason)
    }

    /** All or nothing: false, with no change, when the player cannot afford it. */
    fun spend(id: String, amount: Long, reason: String = ""): Boolean = spend(mapOf(id to amount), reason)

    fun spend(cost: Cost, reason: String = ""): Boolean {
        val affordable = cost.keys.all { known(it) != null } && canAfford(cost)
        if (!affordable) {
            cost.entries.firstOrNull { it.key in definitions && !canAfford(mapOf(it.key to it.value)) }
                ?.let { publish(CurrencySpendFailed(it.key, it.value, balance(it.key))) }
        } else {
            for ((id, amount) in cost) {
                if (amount > 0) change(definitions.getValue(id), balance(id) - amount, reason)
            }
        }
        return affordable
    }

    /** Sets a balance clamped to the currency's bounds; returns the new value. */
    fun set(id: String, value: Long, reason: String = ""): Long {
        val definition = known(id) ?: return 0
        change(definition, value, reason)
        return balance(id)
    }

    fun reset() {
        for (definition in definitions.values) change(definition, definition.initial, "reset")
    }

    private fun change(definition: CurrencyDefinition, target: Long, reason: String): Long {
        val old = balance(definition.id)
        val new = target.coerceIn(definition.min, definition.max)
        balances[definition.id] = new
        if (new != old) publish(CurrencyChanged(definition.id, old, new, new - old, reason))
        return new - old
    }

    private fun restore(id: String, value: Long) {
        val definition = definitions[id]?.takeIf { it.persistent } ?: return
        balances[id] = value.coerceIn(definition.min, definition.max)
    }

    private fun saturatedPlus(a: Long, b: Long): Long = if (a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b

    private fun known(id: String): CurrencyDefinition? {
        val definition = definitions[id]
        if (definition == null && warned.add(id)) warn("Unknown currency '$id'")
        return definition
    }

    override fun write(save: SaveGame) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            val persistent = balances.filterKeys { definitions[it]?.persistent == true }
            out.writeInt(persistent.size)
            for ((id, value) in persistent) {
                out.writeUTF(id)
                out.writeLong(value)
            }
        }
        save.put(SECTION, bytes.toByteArray())
    }

    /** A missing or unreadable section loads the initial balances. Ids no longer defined are dropped. */
    override fun read(save: SaveGame) {
        for (definition in definitions.values) balances[definition.id] = definition.initial
        val bytes = save[SECTION] ?: return
        try {
            val loaded = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                List(input.readInt()) { input.readUTF() to input.readLong() }
            }
            loaded.forEach { (id, value) -> restore(id, value) }
        } catch (e: IOException) {
            definitions.values.forEach { balances[it.id] = it.initial }
            warn("The save's currencies are unreadable and were not loaded: ${e.message}")
        }
    }

    companion object {
        val SECTION = SaveSections.game("currency")
    }
}
