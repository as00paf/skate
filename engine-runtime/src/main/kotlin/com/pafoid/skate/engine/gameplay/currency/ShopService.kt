package com.pafoid.skate.engine.gameplay.currency

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.events.GameplayEvent
import com.pafoid.skate.engine.gameplay.items.Inventory
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import kotlinx.serialization.Serializable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

@Serializable
data class ShopEntry(
    val itemId: String,
    val price: Cost,
    /** -1 = unlimited. */
    val stock: Int = -1,
    /** Share of [price] given back when the player sells the item; 0 = the shop does not buy it. */
    val sellBack: Double = 0.0,
)

@Serializable
data class ShopDefinition(val id: String, val nameKey: String, val entries: List<ShopEntry> = emptyList())

/** The `.shops` asset: one per game. */
@Serializable
data class ShopSet(val shops: List<ShopDefinition> = emptyList()) {
    fun validate(): List<String> {
        val problems = mutableListOf<String>()
        val seen = HashSet<String>()
        for (shop in shops) {
            if (shop.id.isBlank() || !seen.add(shop.id)) problems += "A shop has a blank or repeated id '${shop.id}'"
            val items = HashSet<String>()
            for (entry in shop.entries) {
                if (!items.add(entry.itemId)) problems += "Shop '${shop.id}' lists '${entry.itemId}' twice"
                if (entry.price.isEmpty() || entry.price.values.any { it < 0 }) {
                    problems += "Shop '${shop.id}' entry '${entry.itemId}' needs a non-negative price"
                }
                if (entry.stock < -1) {
                    problems += "Shop '${shop.id}' entry '${entry.itemId}' has a stock below -1"
                }
                if (entry.sellBack !in 0.0..1.0) {
                    problems += "Shop '${shop.id}' entry '${entry.itemId}' sellBack is outside 0..1"
                }
            }
        }
        return problems
    }

    fun encode(): String = engineJson.encodeToString(serializer(), this)

    companion object {
        const val EXTENSION = "shops"

        fun decode(text: String): ShopSet = engineJson.decodeFromString(serializer(), text)
    }
}

data class ShopPurchased(val shop: String, val itemId: String, val quantity: Int, val cost: Cost) :
    GameplayEvent("shop.purchased")

data class ShopSold(val shop: String, val itemId: String, val quantity: Int, val gain: Cost) :
    GameplayEvent("shop.sold")

/** Buys and sells between the player's wallet and an [Inventory]. Remaining stock is kept per save slot. */
class ShopService(
    private val currency: CurrencyService,
    private val publish: (Event) -> Unit = {},
    private val warn: (String) -> Unit = {},
) : SaveParticipant {
    private var shops: Map<String, ShopDefinition> = emptyMap()
    private val sold = HashMap<String, Int>()

    val all: List<ShopDefinition> get() = shops.values.toList()

    fun define(set: ShopSet) {
        val problems = set.validate()
        if (problems.isNotEmpty()) warn("Shops ignored: ${problems.joinToString("; ")}")
        shops = if (problems.isEmpty()) set.shops.associateBy { it.id } else emptyMap()
        sold.keys.retainAll { it.substringBefore(SEPARATOR) in shops }
    }

    /** -1 when unlimited. */
    fun stockLeft(shop: String, itemId: String): Int {
        val entry = entryOf(shop, itemId) ?: return 0
        return if (entry.stock < 0) -1 else (entry.stock - (sold[key(shop, itemId)] ?: 0)).coerceAtLeast(0)
    }

    /** False, with no change to wallet, stock or inventory, when stock, money or room is short. */
    fun buy(shop: String, itemId: String, quantity: Int, inventory: Inventory, items: ItemDatabase): Boolean {
        val entry = entryOf(shop, itemId)
        val def = items[itemId]
        val left = stockLeft(shop, itemId)
        val possible = entry != null && def != null && quantity >= 1 && left !in 0 until quantity &&
            inventory.room(def) >= quantity
        val cost = entry?.price?.mapValues { it.value * quantity }.orEmpty()
        val bought = possible && currency.spend(cost, "shop:$shop")
        if (bought) {
            inventory.add(def, quantity)
            sold.merge(key(shop, itemId), quantity, Int::plus)
            publish(ShopPurchased(shop, itemId, quantity, cost))
        }
        return bought
    }

    /** Pays [ShopEntry.sellBack] of the price (rounded down); returns false when the shop does not buy the item. */
    fun sell(shop: String, itemId: String, quantity: Int, inventory: Inventory): Boolean {
        val entry = entryOf(shop, itemId)
        val accepted = entry != null && entry.sellBack > 0.0 && quantity >= 1 && inventory.count(itemId) >= quantity
        if (accepted) {
            removeItems(inventory, itemId, quantity)
            val gain = entry.price.mapValues { (it.value * entry.sellBack * quantity).toLong() }
            gain.forEach { (id, amount) -> currency.add(id, amount, "shop:$shop") }
            sold[key(shop, itemId)] = ((sold[key(shop, itemId)] ?: 0) - quantity).coerceAtLeast(0)
            publish(ShopSold(shop, itemId, quantity, gain))
        }
        return accepted
    }

    private fun removeItems(inventory: Inventory, itemId: String, quantity: Int) {
        var left = quantity
        for (slot in inventory.slots.indices) {
            if (left > 0 && inventory.slots[slot]?.itemId == itemId) left -= inventory.remove(slot, left)?.count ?: 0
        }
    }

    private fun entryOf(shop: String, itemId: String): ShopEntry? {
        val entry = shops[shop]?.entries?.firstOrNull { it.itemId == itemId }
        if (entry == null) warn("Unknown shop entry '$shop/$itemId'")
        return entry
    }

    private fun key(shop: String, itemId: String) = "$shop$SEPARATOR$itemId"

    override fun write(save: SaveGame) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(sold.size)
            for ((id, count) in sold) {
                out.writeUTF(id)
                out.writeInt(count)
            }
        }
        save.put(SECTION, bytes.toByteArray())
    }

    override fun read(save: SaveGame) {
        sold.clear()
        val bytes = save[SECTION] ?: return
        try {
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                repeat(input.readInt()) {
                    val id = input.readUTF()
                    val count = input.readInt()
                    if (id.substringBefore(SEPARATOR) in shops) sold[id] = count
                }
            }
        } catch (e: IOException) {
            sold.clear()
            warn("The save's shop stock is unreadable and was not loaded: ${e.message}")
        }
    }

    companion object {
        val SECTION = SaveSections.game("shops")
        private const val SEPARATOR = '/'
    }
}
