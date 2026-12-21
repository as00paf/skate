package com.pafoid.skate.engine.scripting.api

/**
 * `ctx.currency`: the player's wallet, for the currencies the game declares, kept in every save slot.
 * Nothing here throws: an undeclared currency reads 0 and ignores changes.
 */
interface ScriptCurrency {
    /** The balance of [id]. */
    fun balance(id: String): Long

    /** Adds [amount] to [id], limited by its maximum; returns the amount actually added. */
    fun add(id: String, amount: Long): Long

    /** Takes [amount] of [id]; false, with no change, when the balance is short. */
    fun spend(id: String, amount: Long): Boolean

    /** Whether the wallet holds every amount of [cost] (currency id to amount). */
    fun canAfford(cost: Map<String, Number>): Boolean

    /** Calls [handler] with the currency, its old and new balance, before a script update. Removed with the script. */
    fun onChanged(handler: (currency: String, old: Long, new: Long) -> Unit)
}

/** No currencies (tests, tools): every balance is 0. */
object NoScriptCurrency : ScriptCurrency {
    override fun balance(id: String): Long = 0
    override fun add(id: String, amount: Long): Long = 0
    override fun spend(id: String, amount: Long): Boolean = false
    override fun canAfford(cost: Map<String, Number>): Boolean = false
    override fun onChanged(handler: (currency: String, old: Long, new: Long) -> Unit) = Unit
}

/**
 * `ctx.shop`: the game's shops, declared in its shops asset, trading between the wallet and this entity's inventory.
 * Nothing here throws: an unknown shop or item, short stock, money or room just returns false.
 */
interface ScriptShop {
    /** Buys [quantity] of [item] from [shop] into this entity's inventory; false, with no change, when it cannot. */
    fun buy(shop: String, item: String, quantity: Int = 1): Boolean

    /** Sells [quantity] of [item] from this entity's inventory back to [shop]. */
    fun sell(shop: String, item: String, quantity: Int = 1): Boolean

    /** What is left of [item] in [shop]: -1 when unlimited. */
    fun stock(shop: String, item: String): Int

    /**
     * Calls [handler] with the shop, item and quantity of each purchase, before a script update.
     * Removed with the script.
     */
    fun onPurchased(handler: (shop: String, item: String, quantity: Int) -> Unit)
}

/** No shops (tests, tools): nothing can be bought. */
object NoScriptShop : ScriptShop {
    override fun buy(shop: String, item: String, quantity: Int) = false
    override fun sell(shop: String, item: String, quantity: Int) = false
    override fun stock(shop: String, item: String): Int = 0
    override fun onPurchased(handler: (shop: String, item: String, quantity: Int) -> Unit) = Unit
}
