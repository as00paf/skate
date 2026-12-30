package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.currency.Cost

internal object ShopPrice {
    private const val EXAMPLE_CURRENCY = "coins"

    fun format(price: Cost): String = price.entries.joinToString(", ") { "${it.key}=${it.value}" }

    fun parse(text: String): Cost? {
        val price = LinkedHashMap<String, Long>()
        for (part in text.split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
            val sides = part.split('=', limit = 2).map { it.trim() }
            val amount = sides.getOrNull(1)?.toLongOrNull()?.takeIf { it >= 0 }
            if (amount == null || sides[0].isEmpty() || price.put(sides[0], amount) != null) return null
        }
        return price.takeIf { it.isNotEmpty() }
    }

    fun problem(strings: StringManager, text: String, before: Cost, currencies: IdChoices): String? {
        val price = parse(text)
        if (price == null) {
            val example = currencies.ids.firstOrNull() ?: EXAMPLE_CURRENCY
            return strings.getString("shops.price.unreadable", text, example)
        }
        return (price.keys - before.keys).firstNotNullOfOrNull { currencies.problem(strings, it) }
    }

    fun picked(price: Cost, currency: String, known: Collection<String>): Cost {
        val (kept, unknown) = price.entries.partition { it.key in known }
        val rest = kept.associate { it.key to it.value }
        return if (currency in rest) rest - currency else rest + (currency to (unknown.firstOrNull()?.value ?: 1L))
    }
}
