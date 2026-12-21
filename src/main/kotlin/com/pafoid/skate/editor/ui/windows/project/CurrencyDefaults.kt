package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopEntry

/** A new currency, shop or shop entry, named after the first free `currency_N` / `shop_N` / `item_N`. */
internal object CurrencyDefaults {
    fun currency(existing: List<CurrencyDefinition>): CurrencyDefinition {
        val id = unique("currency", existing.map { it.id }.toSet())
        return CurrencyDefinition(id, "currency.$id")
    }

    fun shop(existing: List<ShopDefinition>): ShopDefinition {
        val id = unique("shop", existing.map { it.id }.toSet())
        return ShopDefinition(id, "shop.$id")
    }

    fun entry(shop: ShopDefinition, currencyId: String): ShopEntry =
        ShopEntry(unique("item", shop.entries.map { it.itemId }.toSet()), mapOf(currencyId to 1L))

    private fun unique(prefix: String, taken: Set<String>) =
        generateSequence(1) { it + 1 }.map { "${prefix}_$it" }.first { it !in taken }
}
