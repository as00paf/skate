package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition

internal object CurrencyDefaults {
    fun currency(existing: List<CurrencyDefinition>): CurrencyDefinition {
        val id = unique("currency", existing.map { it.id }.toSet())
        return CurrencyDefinition(id, "currency.$id")
    }

    fun shop(existing: List<ShopDefinition>): ShopDefinition {
        val id = unique("shop", existing.map { it.id }.toSet())
        return ShopDefinition(id, "shop.$id")
    }

    private fun unique(prefix: String, taken: Set<String>) =
        generateSequence(1) { it + 1 }.map { "${prefix}_$it" }.first { it !in taken }
}
