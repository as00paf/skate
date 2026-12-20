package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopEntry
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

class ScriptCurrencyShopTest {
    private class KotlinHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("kts")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    @Test
    fun KotlinScript_SpendsAndBuys_AndObservesOnChanged() {
        val events = EventSystem()
        val currency = CurrencyService(publish = { events.publish(it) }).apply {
            define(CurrencySet(listOf(CurrencyDefinition("coin", "c", initial = 20))))
        }
        val shops = ShopService(currency, publish = { events.publish(it) }).apply {
            val entry = ShopEntry("potion", mapOf("coin" to 10L), stock = 2)
            define(ShopSet(listOf(ShopDefinition("s", "n", listOf(entry)))))
        }
        val items = ItemDatabase().also { it.register(ItemDef("potion", maxStack = 5)) }
        val changes = ArrayList<String>()
        val purchases = ArrayList<String>()
        val seen = ArrayList<String>()
        val script = object : Script {
            var frame = 0
            override fun onCreate(ctx: ScriptContext) {
                ctx.currency.onChanged { id, old, new -> changes += "$id $old->$new" }
                ctx.shop.onPurchased { shop, item, quantity -> purchases += "$shop $item x$quantity" }
            }

            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                if (++frame != 1) return
                seen += "balance=${ctx.currency.balance("coin")} afford=${ctx.currency.canAfford(mapOf("coin" to 30L))}"
                seen += "add=${ctx.currency.add("coin", 5)} spend=${ctx.currency.spend("coin", 100)}"
                seen += "buy=${ctx.shop.buy("s", "potion")} stock=${ctx.shop.stock("s", "potion")}"
                seen += "balance=${ctx.currency.balance("coin")} unknown=${ctx.currency.balance("gem")}"
            }
        }
        val scripting = ScriptingSystem(
            LoggerService(), events,
            services = ScriptServices(currency = currency, shops = shops, items = items),
            compileExecutor = Executor(Runnable::run),
            readBytes = { "".toByteArray() },
            hosts = ScriptHostRegistry().apply { register(KotlinHost(script)) },
        )
        val scene = Scene("Level1")
        scene.addChild(
            GameObject("Player").addComponent(Transform()).addComponent(InventoryComponent(capacity = 4))
                .addComponent(ScriptComponent("Player.kts")),
        )
        scripting.init(scene)
        scene.isRunning = true

        scripting.update(1f / 60f)
        scripting.update(1f / 60f)

        assertEquals(
            listOf("balance=20 afford=false", "add=5 spend=false", "buy=true stock=1", "balance=15 unknown=0"),
            seen,
        )
        assertEquals(listOf("coin 20->25", "coin 25->15"), changes)
        assertEquals(listOf("s potion x1"), purchases)
    }
}
