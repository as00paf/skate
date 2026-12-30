package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopEntry
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CurrencyUiTest {
    private val events = EventSystem()
    private val currency = CurrencyService(publish = { events.publish(it) }).also {
        it.define(CurrencySet(listOf(CurrencyDefinition("coin", "coin.name", initial = 150, decimals = 2))))
    }
    private val shops = ShopService(currency, publish = { events.publish(it) }).also {
        val entries = listOf(
            ShopEntry("cap", mapOf("coin" to 100L), stock = 1),
            ShopEntry("hat", mapOf("coin" to 5L)),
        )
        it.define(ShopSet(listOf(ShopDefinition("s", "s.name", entries))))
    }

    @Test
    fun CurrencyRows_FormatsMinorUnitsAndStock() {
        assertEquals("-1.05", CurrencyRows.amount(-105, 2))
        val rows = CurrencyRows.shop("s", shops, currency, ItemDatabase()) {
            if (it == CurrencyRows.PRICE_PART_KEY) "%s %s" else it
        }
        assertEquals(listOf(CurrencyRows.SHOP_ROW_LIMITED_KEY, CurrencyRows.SHOP_ROW_KEY), rows.map { it.key })
        assertEquals(listOf("@cap", "1.00 coin.name", "1"), rows[0].args)
    }

    @Test
    fun CurrencyUiSystem_ShowsBalanceDeltaAndUpdatesShopRows() {
        val system = CurrencyUiSystem(events, currency, shops, ItemDatabase(), deltaSeconds = 1f)
        val scene = Scene("Level")
        val hud = CurrencyWidget.create(currency)
        scene.addChild(hud)
        system.init(scene)
        val list = hud.children.first().requireComponent<UIListComponent>()
        assertEquals(CurrencyRows.ROW_KEY, list.shownItems.single().key)

        currency.add("coin", 50)
        assertEquals(listOf("@coin.name", "2.00", "+0.50"), list.shownItems.single().args)
        system.update(1.5f)
        assertEquals(CurrencyRows.ROW_KEY, list.shownItems.single().key)
        assertEquals("2.00", list.shownItems.single().args[1])
    }

    @Test
    fun ShopRows_FollowItemsLoadedAfterTheSceneStarted_AndTheLanguage() {
        val items = ItemDatabase()
        var language = "en"
        val text = { key: String -> if (key == CurrencyRows.PRICE_PART_KEY) "%s %s" else "$key.$language" }
        val system = CurrencyUiSystem(events, currency, shops, items, text)
        system.textRevision = { if (language == "en") 1 else 2 }
        val scene = Scene("Level")
        val shop = ShopWidget.create("s")
        scene.addChild(shop)
        system.init(scene)
        items.register(ItemDef("hat", nameKey = "item.hat"))
        val list = shop.requireComponent<UIListComponent>()

        system.update(0.1f)
        assertEquals(listOf("@item.hat", "0.05 coin.name.en"), list.shownItems[1].args)

        language = "fr"
        system.update(0.1f)
        assertEquals(listOf("@item.hat", "0.05 coin.name.fr"), list.shownItems[1].args)
    }

    @Test
    fun ShopRows_AreNotWrittenIntoTheSavedItems_NorIsTheSelectionWhileEditing() {
        val scene = Scene("Level")
        val shop = ShopWidget.create("s")
        val list = checkNotNull(shop.getComponent<UIListComponent>())
        list.selectedIndex = 5
        scene.addChild(shop)

        CurrencyUiSystem(events, currency, shops, ItemDatabase()).init(scene)

        assertEquals(2, list.shownItems.size)
        assertEquals(emptyList<UiListItem>(), list.items)
        assertEquals(5, list.selectedIndex)
    }
}
