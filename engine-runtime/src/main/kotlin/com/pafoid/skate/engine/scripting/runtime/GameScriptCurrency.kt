package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.api.ScriptCurrency
import com.pafoid.skate.engine.scripting.api.ScriptShop

/** [ScriptCurrency] over the engine's [CurrencyService]; [on] registers an event handler owned by the script. */
class GameScriptCurrency(
    private val service: CurrencyService,
    private val on: (String, (Any?) -> Unit) -> Unit,
) : ScriptCurrency {
    override fun balance(id: String): Long = service.balance(id)

    override fun add(id: String, amount: Long): Long = service.add(id, amount, "script")

    override fun spend(id: String, amount: Long): Boolean = service.spend(id, amount, "script")

    override fun canAfford(cost: Map<String, Number>): Boolean = service.canAfford(cost.mapValues { it.value.toLong() })

    override fun onChanged(handler: (currency: String, old: Long, new: Long) -> Unit) =
        on("currency.changed") { payload ->
            (payload as? Map<*, *>)?.let {
                handler(it["currency"].toString(), (it["old"] as Number).toLong(), (it["new"] as Number).toLong())
            }
        }
}

/** [ScriptShop] over the engine's [ShopService], trading with the Inventory component of [owner]. */
class GameScriptShop(
    private val service: ShopService,
    private val items: ItemDatabase,
    private val owner: GameObject,
    private val on: (String, (Any?) -> Unit) -> Unit,
    private val warn: (String) -> Unit,
) : ScriptShop {
    private val inventory
        get() = owner.getComponent<InventoryComponent>()?.inventory
            ?: run {
                warn("'${owner.name}' has no Inventory component")
                null
            }

    override fun buy(shop: String, item: String, quantity: Int): Boolean =
        inventory?.let { service.buy(shop, item, quantity, it, items) } ?: false

    override fun sell(shop: String, item: String, quantity: Int): Boolean =
        inventory?.let { service.sell(shop, item, quantity, it) } ?: false

    override fun stock(shop: String, item: String): Int = service.stockLeft(shop, item)

    override fun onPurchased(handler: (shop: String, item: String, quantity: Int) -> Unit) =
        on("shop.purchased") { payload ->
            (payload as? Map<*, *>)?.let {
                handler(it["shop"].toString(), it["itemId"].toString(), (it["quantity"] as Number).toInt())
            }
        }
}
