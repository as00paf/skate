package com.pafoid.skate.engine.gameplay.currency

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.items.Inventory
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShopServiceTest {
    private val events = mutableListOf<Event>()
    private val items = ItemDatabase().also { it.register(ItemDef("potion", maxStack = 5)) }
    private val wallet = CurrencyService().also {
        it.define(CurrencySet(listOf(CurrencyDefinition("coin", "c", initial = 100))))
    }
    private val shop = ShopService(wallet, { events += it }).also {
        val entry = ShopEntry("potion", mapOf("coin" to 10L), stock = 3, sellBack = 0.5)
        it.define(ShopSet(listOf(ShopDefinition("s", "n", listOf(entry)))))
    }

    @Test
    fun Shop_BuySpendsAddsItemsAndUsesStock() {
        val inventory = Inventory(2)
        assertTrue(shop.buy("s", "potion", 2, inventory, items))
        assertEquals(80, wallet.balance("coin"))
        assertEquals(2, inventory.count("potion"))
        assertEquals(1, shop.stockLeft("s", "potion"))
        assertFalse(shop.buy("s", "potion", 2, inventory, items))
        assertTrue(events.any { it is ShopPurchased })
    }

    @Test
    fun Shop_FailedBuyChangesNothing() {
        val full = Inventory(0)
        assertFalse(shop.buy("s", "potion", 1, full, items))
        wallet.set("coin", 5)
        assertFalse(shop.buy("s", "potion", 1, Inventory(2), items))
        assertEquals(5, wallet.balance("coin"))
        assertEquals(3, shop.stockLeft("s", "potion"))
    }

    @Test
    fun Shop_SellPaysShareOfPriceAndRestoresStock() {
        val inventory = Inventory(2)
        shop.buy("s", "potion", 2, inventory, items)
        assertTrue(shop.sell("s", "potion", 2, inventory))
        assertEquals(90, wallet.balance("coin"))
        assertEquals(0, inventory.count("potion"))
        assertEquals(3, shop.stockLeft("s", "potion"))
        assertFalse(shop.sell("s", "potion", 1, inventory))
    }

    @Test
    fun Shop_StockSurvivesSaveRoundTrip() {
        shop.buy("s", "potion", 2, Inventory(2), items)
        val save = SaveGame().also(shop::write)
        shop.read(SaveGame())
        assertEquals(3, shop.stockLeft("s", "potion"))
        shop.read(save)
        assertEquals(1, shop.stockLeft("s", "potion"))
    }
}
