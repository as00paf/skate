package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopEntry
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.gameplay.weapons.WeaponHit
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import org.joml.Vector3f
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScriptEconomyHostsTest {
    private val events = EventSystem()
    private val logger = LoggerService()
    private val currency = CurrencyService(publish = { events.publish(it) }).apply {
        define(CurrencySet(listOf(CurrencyDefinition("coin", "c", initial = 20, max = 5_000_000_000))))
    }
    private val shops = ShopService(currency, publish = { events.publish(it) }).apply {
        val potion = ShopEntry("potion", mapOf("coin" to 10L), stock = 3, sellBack = 0.5)
        val ammo = ShopEntry("9mm", mapOf("coin" to 1L))
        define(ShopSet(listOf(ShopDefinition("s", "n", listOf(potion, ammo)))))
    }
    private val achievements = AchievementService(publish = { events.publish(it) }).apply {
        val first = AchievementDefinition("first", "a.first", "a.first.d")
        define(AchievementSet(listOf(first, AchievementDefinition("stars", "a.stars", "a.stars.d", goal = 3))))
    }
    private val weapons = WeaponLibrary().apply {
        val pistol = WeaponDefinition("pistol", magazineSize = 8, ammoType = "9mm")
        define(WeaponSet(listOf(pistol, WeaponDefinition("knife", magazineSize = 1))))
    }
    private val items = ItemDatabase().apply {
        register(ItemDef("potion", maxStack = 5))
        register(ItemDef("9mm", maxStack = 100))
    }
    private val holder = WeaponHolderComponent()
    private val player = GameObject("Player").addComponent(Transform()).addComponent(holder)
        .addComponent(InventoryComponent(capacity = 4))
    private val rival = GameObject("Rival").addComponent(Transform()).addComponent(WeaponHolderComponent())

    private fun start(host: ScriptHost, path: String, source: String): ScriptingSystem {
        val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(
                achievements = achievements, currency = currency, shops = shops, items = items, weapons = weapons,
                publish = { events.publish(it) },
            ),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val scene = Scene("Level1")
        scene.addChild(player.addComponent(ScriptComponent(path)))
        scene.addChild(rival)
        scripting.init(scene)
        scene.isRunning = true
        return scripting
    }

    private fun said() = logger.logs.map { it.message.substringAfter("] ") }

    private fun checkSameResults(host: ScriptHost, path: String, source: String) {
        val scripting = start(host, path, source)
        scripting.update(DT)
        assertTrue(holder.firePressed && holder.fireHeld && holder.reloadRequested, said().toString())
        assertEquals(1, holder.switchTo)

        events.publish(WeaponFired(rival, "pistol", Vector3f(), Vector3f()))
        events.publish(WeaponFired(player, "pistol", Vector3f(), Vector3f()))
        events.publish(WeaponHit(player, "pistol", rival, Vector3f(), 12.5f))
        events.publish(WeaponHit(rival, "pistol", player, Vector3f(), 5f))
        scripting.update(DT)
        assertFalse(holder.fireHeld, "releaseFire lets go of the trigger")
        holder.requestFire(hold = true)
        scripting.update(DT)
        assertFalse(holder.fireHeld, "fire() is one trigger press")

        val said = said()
        assertEquals(EXPECTED, said.filter { it.startsWith("T ") }, said.toString())
        assertTrue(said.any { "Unknown weapon 'nope'" in it }, said.toString())
    }

    @Test
    fun Kotlin_Economy_GivesTheSharedResults() = checkSameResults(KotlinScriptHost(), "p.kts", KOTLIN)

    @Test
    fun Lua_Economy_GivesTheSharedResults() = checkSameResults(LuaScriptHost(), "p.lua", LUA)

    @Test
    fun TypeScript_Economy_GivesTheSharedResults() = typeScript { checkSameResults(it, "p.ts", TYPESCRIPT) }

    @Test
    fun Lua_FractionalAmounts_DropTheFraction() {
        start(
            LuaScriptHost(), "p.lua",
            "function onCreate(ctx)\n  ctx.currency.add('coin', 2.9)\n" +
                "  ctx.log.info('T ' .. tostring(ctx.currency.canAfford({ coin = 22.9 })))\nend",
        ).update(DT)
        assertEquals(22L, currency.balance("coin"), said().toString())
        assertTrue("T true" in said(), said().toString())
    }

    @Test
    fun TypeScript_FractionalAmounts_DropTheFraction() = typeScript {
        start(
            it, "p.ts",
            "export function onCreate(ctx: any) {\n  ctx.currency.add('coin', 2.9);\n" +
                "  ctx.log.info('T ' + ctx.currency.canAfford({ coin: 22.9 }));\n}",
        ).update(DT)
        assertEquals(22L, currency.balance("coin"), said().toString())
        assertTrue("T true" in said(), said().toString())
    }

    @Test
    fun TypeScript_MissingAmount_ReportsTheLine() = typeScript {
        start(it, "p.ts", "export function onCreate(ctx: any) {\n  ctx.currency.add('coin');\n}").update(DT)
        assertEquals(20L, currency.balance("coin"))
        assertTrue(said().any { line -> "p.ts:2" in line }, said().toString())
    }

    private fun typeScript(check: (ScriptHost) -> Unit) {
        val host = TypeScriptHost()
        try {
            check(host)
        } finally {
            host.close()
        }
    }

    private companion object {
        const val DT = 1f / 60f

        val EXPECTED = listOf(
            "T balance=20 missing=0",
            "T add=5 capped=4999999975 spend=true short=false",
            "T afford=true both=false",
            "T buy=true two=true out=false none=false",
            "T stock=0 sell=true more=false stock=1 free=-1 balance=15",
            "T stars=2 unlocked=false",
            "T first=true stars=true missing=false",
            "T active=[] owned=0 has=false",
            "T give=true again=false knife=true unknown=false",
            "T active=pistol first=pistol owned=2 has=true",
            "T ammo=8/30 knife=1/-1",
            "T switch=true missing=false",
            "T changed coin 20 25",
            "T changed coin 25 5000000000",
            "T changed coin 5000000000 40",
            "T changed coin 40 30",
            "T purchased s potion 1",
            "T changed coin 30 10",
            "T purchased s potion 2",
            "T changed coin 10 15",
            "T unlocked first",
            "T unlocked stars",
            "T fired pistol",
            "T hit pistol Rival 12.5",
        )

        val KOTLIN = """
            var frame = 0
            onCreate { ctx ->
                ctx.currency.onChanged { id, old, new -> ctx.log.info("T changed " + id + " " + old + " " + new) }
                ctx.shop.onPurchased { shop, item, quantity -> ctx.log.info("T purchased " + shop + " " + item + " " + quantity) }
                ctx.achievements.onUnlocked { id -> ctx.log.info("T unlocked " + id) }
                ctx.weapons.onFired { weapon -> ctx.log.info("T fired " + weapon) }
                ctx.weapons.onHit { weapon, target, damage -> ctx.log.info("T hit " + weapon + " " + target.name + " " + damage) }
            }
            onUpdate { ctx, _ ->
                frame++
                if (frame == 1) {
                    val c = ctx.currency
                    ctx.log.info("T balance=" + c.balance("coin") + " missing=" + c.balance("gem"))
                    ctx.log.info("T add=" + c.add("coin", 5) + " capped=" + c.add("coin", 9_000_000_000) + " spend=" + c.spend("coin", 4_999_999_960) + " short=" + c.spend("coin", 41))
                    ctx.log.info("T afford=" + c.canAfford(mapOf("coin" to 40)) + " both=" + c.canAfford(mapOf("coin" to 40, "gem" to 1)))
                    val s = ctx.shop
                    ctx.log.info("T buy=" + s.buy("s", "potion") + " two=" + s.buy("s", "potion", 2) + " out=" + s.buy("s", "potion") + " none=" + s.buy("s", "sword"))
                    ctx.log.info("T stock=" + s.stock("s", "potion") + " sell=" + s.sell("s", "potion") + " more=" + s.sell("s", "potion", 3) + " stock=" + s.stock("s", "potion") + " free=" + s.stock("s", "9mm") + " balance=" + c.balance("coin"))
                    val a = ctx.achievements
                    a.unlock("first")
                    a.report("stars", 2)
                    ctx.log.info("T stars=" + a.progress("stars") + " unlocked=" + a.isUnlocked("stars"))
                    a.report("stars")
                    a.report("missing")
                    ctx.log.info("T first=" + a.isUnlocked("first") + " stars=" + a.isUnlocked("stars") + " missing=" + a.isUnlocked("missing"))
                    val w = ctx.weapons
                    ctx.log.info("T active=[" + w.active + "] owned=" + w.owned.size + " has=" + w.has("pistol"))
                    ctx.log.info("T give=" + w.give("pistol", 30) + " again=" + w.give("pistol") + " knife=" + w.give("knife") + " unknown=" + w.give("nope"))
                    ctx.log.info("T active=" + w.active + " first=" + w.owned[0] + " owned=" + w.owned.size + " has=" + w.has("knife"))
                    ctx.log.info("T ammo=" + w.ammo().magazine + "/" + w.ammo().reserve + " knife=" + w.ammo("knife").magazine + "/" + w.ammo("knife").reserve)
                    ctx.log.info("T switch=" + w.switchTo("knife") + " missing=" + w.switchTo("nope"))
                    w.fire(true)
                    w.reload()
                }
                if (frame == 2) ctx.weapons.releaseFire()
                if (frame == 3) ctx.weapons.fire()
            }
        """.trimIndent()

        val LUA = """
            local frame, b = 0, tostring
            function onCreate(ctx)
              ctx.currency.onChanged(function(id, old, new) ctx.log.info("T changed " .. id .. " " .. old .. " " .. new) end)
              ctx.shop.onPurchased(function(shop, item, quantity) ctx.log.info("T purchased " .. shop .. " " .. item .. " " .. quantity) end)
              ctx.achievements.onUnlocked(function(id) ctx.log.info("T unlocked " .. id) end)
              ctx.weapons.onFired(function(weapon) ctx.log.info("T fired " .. weapon) end)
              ctx.weapons.onHit(function(weapon, target, damage) ctx.log.info("T hit " .. weapon .. " " .. target.name .. " " .. damage) end)
            end
            function onUpdate(ctx, dt)
              frame = frame + 1
              if frame == 1 then
                local c = ctx.currency
                ctx.log.info("T balance=" .. c.balance("coin") .. " missing=" .. c.balance("gem"))
                ctx.log.info("T add=" .. c.add("coin", 5) .. " capped=" .. c.add("coin", 9000000000) .. " spend=" .. b(c.spend("coin", 4999999960)) .. " short=" .. b(c.spend("coin", 41)))
                ctx.log.info("T afford=" .. b(c.canAfford({ coin = 40 })) .. " both=" .. b(c.canAfford({ coin = 40, gem = 1 })))
                local s = ctx.shop
                ctx.log.info("T buy=" .. b(s.buy("s", "potion")) .. " two=" .. b(s.buy("s", "potion", 2)) .. " out=" .. b(s.buy("s", "potion")) .. " none=" .. b(s.buy("s", "sword")))
                ctx.log.info("T stock=" .. s.stock("s", "potion") .. " sell=" .. b(s.sell("s", "potion")) .. " more=" .. b(s.sell("s", "potion", 3)) .. " stock=" .. s.stock("s", "potion") .. " free=" .. s.stock("s", "9mm") .. " balance=" .. c.balance("coin"))
                local a = ctx.achievements
                a.unlock("first")
                a.report("stars", 2)
                ctx.log.info("T stars=" .. a.progress("stars") .. " unlocked=" .. b(a.isUnlocked("stars")))
                a.report("stars")
                a.report("missing")
                ctx.log.info("T first=" .. b(a.isUnlocked("first")) .. " stars=" .. b(a.isUnlocked("stars")) .. " missing=" .. b(a.isUnlocked("missing")))
                local w = ctx.weapons
                ctx.log.info("T active=[" .. w.active .. "] owned=" .. #w.owned .. " has=" .. b(w.has("pistol")))
                ctx.log.info("T give=" .. b(w.give("pistol", 30)) .. " again=" .. b(w.give("pistol")) .. " knife=" .. b(w.give("knife")) .. " unknown=" .. b(w.give("nope")))
                ctx.log.info("T active=" .. w.active .. " first=" .. w.owned[1] .. " owned=" .. #w.owned .. " has=" .. b(w.has("knife")))
                ctx.log.info("T ammo=" .. w.ammo().magazine .. "/" .. w.ammo().reserve .. " knife=" .. w.ammo("knife").magazine .. "/" .. w.ammo("knife").reserve)
                ctx.log.info("T switch=" .. b(w.switchTo("knife")) .. " missing=" .. b(w.switchTo("nope")))
                w.fire(true)
                w.reload()
              end
              if frame == 2 then ctx.weapons.releaseFire() end
              if frame == 3 then ctx.weapons.fire() end
            end
        """.trimIndent()

        val TYPESCRIPT = """
            let frame = 0;
            export function onCreate(ctx: any) {
              ctx.currency.onChanged((id: string, old: number, now: number) => ctx.log.info("T changed " + id + " " + old + " " + now));
              ctx.shop.onPurchased((shop: string, item: string, quantity: number) => ctx.log.info("T purchased " + shop + " " + item + " " + quantity));
              ctx.achievements.onUnlocked((id: string) => ctx.log.info("T unlocked " + id));
              ctx.weapons.onFired((weapon: string) => ctx.log.info("T fired " + weapon));
              ctx.weapons.onHit((weapon: string, target: any, damage: number) => ctx.log.info("T hit " + weapon + " " + target.name + " " + damage));
            }
            export function onUpdate(ctx: any, dt: number) {
              frame++;
              if (frame === 1) {
                const c = ctx.currency;
                ctx.log.info("T balance=" + c.balance("coin") + " missing=" + c.balance("gem"));
                ctx.log.info("T add=" + c.add("coin", 5) + " capped=" + c.add("coin", 9000000000) + " spend=" + c.spend("coin", 4999999960) + " short=" + c.spend("coin", 41));
                ctx.log.info("T afford=" + c.canAfford({ coin: 40 }) + " both=" + c.canAfford({ coin: 40, gem: 1 }));
                const s = ctx.shop;
                ctx.log.info("T buy=" + s.buy("s", "potion") + " two=" + s.buy("s", "potion", 2) + " out=" + s.buy("s", "potion") + " none=" + s.buy("s", "sword"));
                ctx.log.info("T stock=" + s.stock("s", "potion") + " sell=" + s.sell("s", "potion") + " more=" + s.sell("s", "potion", 3) + " stock=" + s.stock("s", "potion") + " free=" + s.stock("s", "9mm") + " balance=" + c.balance("coin"));
                const a = ctx.achievements;
                a.unlock("first");
                a.report("stars", 2);
                ctx.log.info("T stars=" + a.progress("stars") + " unlocked=" + a.isUnlocked("stars"));
                a.report("stars");
                a.report("missing");
                ctx.log.info("T first=" + a.isUnlocked("first") + " stars=" + a.isUnlocked("stars") + " missing=" + a.isUnlocked("missing"));
                const w = ctx.weapons;
                ctx.log.info("T active=[" + w.active + "] owned=" + w.owned.length + " has=" + w.has("pistol"));
                ctx.log.info("T give=" + w.give("pistol", 30) + " again=" + w.give("pistol") + " knife=" + w.give("knife") + " unknown=" + w.give("nope"));
                ctx.log.info("T active=" + w.active + " first=" + w.owned[0] + " owned=" + w.owned.length + " has=" + w.has("knife"));
                ctx.log.info("T ammo=" + w.ammo().magazine + "/" + w.ammo().reserve + " knife=" + w.ammo("knife").magazine + "/" + w.ammo("knife").reserve);
                ctx.log.info("T switch=" + w.switchTo("knife") + " missing=" + w.switchTo("nope"));
                w.fire(true);
                w.reload();
              }
              if (frame === 2) ctx.weapons.releaseFire();
              if (frame === 3) ctx.weapons.fire();
            }
        """.trimIndent()
    }
}
