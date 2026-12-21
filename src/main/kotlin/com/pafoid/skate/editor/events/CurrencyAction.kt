package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopSet

/** Currencies and Shops window requests, run by CurrencyActionHandler. */
sealed class CurrencyAction(eventName: String) : Event(eventName) {
    data class Define(val set: CurrencySet) : CurrencyAction("currency.define")

    data class DefineShops(val set: ShopSet) : CurrencyAction("shop.define")

    data class Add(val currency: String, val amount: Long) : CurrencyAction("currency.add")

    data class Spend(val currency: String, val amount: Long) : CurrencyAction("currency.spend")

    data class SetBalance(val currency: String, val amount: Long) : CurrencyAction("currency.set")

    data object Reset : CurrencyAction("currency.reset")
}
