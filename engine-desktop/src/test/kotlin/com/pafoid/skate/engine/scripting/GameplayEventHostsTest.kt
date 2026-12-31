package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.events.AiStateChanged
import com.pafoid.skate.engine.events.AiTargetSpotted
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.events.AttackResolved
import com.pafoid.skate.engine.events.BreathChanged
import com.pafoid.skate.engine.events.CharacterGroundedChanged
import com.pafoid.skate.engine.events.CharacterMoveRefused
import com.pafoid.skate.engine.events.CharacterPostureChanged
import com.pafoid.skate.engine.events.CharacterSwimChanged
import com.pafoid.skate.engine.events.CharacterTraversalChanged
import com.pafoid.skate.engine.events.ContainerOpened
import com.pafoid.skate.engine.events.DamagedEvent
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.events.GameplayEvent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.events.InteractEvent
import com.pafoid.skate.engine.events.InteractionFocusChanged
import com.pafoid.skate.engine.events.InventoryFull
import com.pafoid.skate.engine.events.InventoryRefused
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.events.ItemAdded
import com.pafoid.skate.engine.events.ItemEquipped
import com.pafoid.skate.engine.events.ItemRemoved
import com.pafoid.skate.engine.events.ItemUnequipped
import com.pafoid.skate.engine.events.MountRecalled
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.events.SwimDived
import com.pafoid.skate.engine.events.SwimSurfaced
import com.pafoid.skate.engine.events.TrickCompleted
import com.pafoid.skate.engine.gameplay.CharacterPosture
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementProgressed
import com.pafoid.skate.engine.gameplay.achievements.AchievementUnlocked
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.currency.CurrencyChanged
import com.pafoid.skate.engine.gameplay.currency.CurrencySpendFailed
import com.pafoid.skate.engine.gameplay.currency.ShopPurchased
import com.pafoid.skate.engine.gameplay.currency.ShopSold
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.quests.QuestCompleted
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestFailed
import com.pafoid.skate.engine.gameplay.quests.QuestObjectiveCompleted
import com.pafoid.skate.engine.gameplay.quests.QuestObjectiveProgressed
import com.pafoid.skate.engine.gameplay.quests.QuestStarted
import com.pafoid.skate.engine.gameplay.stats.StatChanged
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.traversal.MoveRefusalReason
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.gameplay.weapons.AmmoChanged
import com.pafoid.skate.engine.gameplay.weapons.FlashWentOff
import com.pafoid.skate.engine.gameplay.weapons.WeaponDryFire
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.gameplay.weapons.WeaponHit
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.gameplay.weapons.WeaponPickedUp
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadFinished
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadStarted
import com.pafoid.skate.engine.gameplay.weapons.WeaponSwitched
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.GameplayEventBindings
import com.pafoid.skate.engine.ui.PauseRequested
import com.pafoid.skate.engine.ui.PauseSource
import org.joml.Vector3f
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The same script in each language writes out every payload it gets: entities as `@name`, vectors as `(x,y,z)`, texts
 * in quotes, maps sorted by key without their nulls (a Lua table holds none).
 */
class GameplayEventHostsTest {

    private val hero = GameObject("Hero").addComponent(Transform())
    private val rival = GameObject("Rival").addComponent(Transform())
    private val a = Vector3f(1.5f, -2.25f, 3.5f)
    private val b = Vector3f(0.5f, 0.25f, -0.5f)
    private val stack = ItemStack("sword", 2)
    private val attack =
        AttackRequest(hero, AttackKind.MELEE, a, b, damage = 12.5f, range = 2.5f, radius = 0.75f, layerMask = 6)
    private val quest = QuestDefinition("delivery", "q.title", "q.text")

    private val samples: List<GameplayEvent> = listOf(
        InventoryRequest.Add(hero, "gem", 2),
        InventoryRequest.Remove(hero, slot = 1, count = 3),
        InventoryRequest.Move(hero, from = 1, to = 4),
        InventoryRequest.Equip(hero, slot = 2),
        InventoryRequest.Unequip(hero, "hand"),
        InventoryRequest.Transfer(hero, slot = 1, to = rival, count = 5),
        ItemAdded(hero, "gem", 3),
        ItemRemoved(hero, stack, broken = true),
        ItemEquipped(hero, "hand", stack),
        ItemUnequipped(hero, "hand", stack),
        InventoryFull(hero, "gem", overflow = 7),
        InventoryRefused(InventoryRequest.Transfer(hero, slot = 1, to = rival, count = 5), "no_slot"),
        Exploded(rival, hero, a, b, surface = "metal", radius = 4.5f),
        HitEvent(null, rival, 5.5f, "fire", a, b),
        attack,
        AttackResolved(attack, listOf(rival, hero)),
        DamagedEvent(rival, applied = 5.5f, remaining = 94.5f, origin = a),
        DiedEvent(rival, killer = hero),
        WeaponFired(hero, "pistol", a, b),
        WeaponDryFire(hero, "pistol"),
        WeaponReloadStarted(hero, "pistol", seconds = 1.5f),
        WeaponReloadFinished(hero, "pistol", magazine = 8),
        WeaponSwitched(hero, "knife", slot = 1),
        AmmoChanged(hero, "pistol", magazine = 7, reserve = 30),
        WeaponHit(hero, "pistol", rival, a, damage = 12.5f),
        WeaponImpact(hero, "pistol", rival, a, b, surface = "wood"),
        FlashWentOff(hero, a, radius = 18.5f, seconds = 4.25f),
        WeaponPickedUp(hero, "pistol", "9mm", ammo = 12),
        PauseRequested(PauseSource.BACK),
        ContainerOpened(hero, rival),
        InteractionFocusChanged(hero, rival, "prompt.open"),
        InteractEvent(hero, rival, "open"),
        TrickCompleted("kickflip", 250, style = 1.5f),
        MountRecalled(hero, rival, a, b),
        BreathChanged(hero, fraction = 0.25f, warning = true),
        SwimSurfaced(hero),
        SwimDived(hero, diveIn = true),
        CharacterTraversalChanged(hero, TraversalState.NONE, TraversalState.VAULT),
        CharacterPostureChanged(hero, CharacterPosture.STAND, CharacterPosture.CROUCH),
        CharacterSwimChanged(hero, SwimState.NONE, SwimState.TREAD),
        CharacterGroundedChanged(hero, grounded = true),
        CharacterMoveRefused(hero, TraversalState.GRAB, MoveRefusalReason.TOO_HIGH),
        NoiseEvent(a, loudness = 8.5f, source = hero),
        AiStateChanged(rival, AiState.IDLE, AiState.CHASE),
        AiTargetSpotted(rival, hero),
        AchievementProgressed("stars", value = 2, goal = 3),
        AchievementUnlocked(AchievementDefinition("stars", "a.stars", "a.stars.text")),
        StatChanged(hero, "speed", old = 1.5f, new = 2.5f),
        CurrencyChanged("coin", old = 20, new = 5_000_000_000, delta = 4_999_999_980, reason = "sale"),
        CurrencySpendFailed("coin", needed = 5_000_000_000, have = 20),
        ShopPurchased("market", "potion", quantity = 2, cost = mapOf("coin" to 5_000_000_000, "gem" to 1)),
        ShopSold("market", "potion", quantity = 1, gain = mapOf("coin" to 5)),
        QuestStarted(quest),
        QuestCompleted(quest),
        QuestFailed(quest),
        QuestObjectiveCompleted("delivery", "parcel"),
        QuestObjectiveProgressed("delivery", "parcel", value = 1, goal = 4),
    )

    private fun payloads(host: ScriptHost, path: String, script: String): List<String> {
        val names = samples.joinToString(", ") { "\"${it.eventName}\"" }
        val said = play(host, path, script.replace("NAMES", names))
        val payloads = said.filter { it.startsWith("T ") }
        assertEquals(samples.size, payloads.size, "one payload per event: $said")
        return payloads
    }

    private fun play(host: ScriptHost, path: String, source: String): List<String> {
        val events = EventSystem()
        val logger = LoggerService()
        val scripting = ScriptingSystem(
            logger, events, compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val scene = Scene("Level1")
        scene.addChild(hero)
        scene.addChild(rival)
        scene.addChild(GameObject("Listener").addComponent(Transform()).addComponent(ScriptComponent(path)))
        scripting.init(scene)
        scene.isRunning = true
        scripting.update(DT)
        samples.forEach { events.publish(it) }
        scripting.update(DT)
        return logger.logs.map { it.message.substringAfter("] ") }
    }

    private fun <T> typeScript(run: (ScriptHost) -> T): T {
        val host = TypeScriptHost()
        return try {
            run(host)
        } finally {
            host.close()
        }
    }

    @Test
    fun EveryBoundGameplayEvent_HasASample() {
        val sampled = samples.map { it::class }
        assertEquals(
            emptyList(), (GameplayEventBindings.types - sampled.toSet()).map { it.simpleName },
            "add a sample of each to this test, so its payload is compared in Kotlin, Lua and TypeScript",
        )
        assertEquals(sampled.size, sampled.toSet().size, "one sample per type")
    }

    @Test
    fun EveryBoundGameplayEvent_HasTheSamePayloadInKotlinLuaAndTypeScript() {
        val kotlin = payloads(KotlinScriptHost(), "p.kts", KOTLIN)
        assertEquals(
            "T weapon.hit {damage=12.5,holder=@Hero,point=(1.5,-2.25,3.5),target=@Rival,weaponId='pistol'}",
            kotlin.first { "weapon.hit" in it },
        )
        val lua = payloads(LuaScriptHost(), "p.lua", LUA)
        val typeScript = typeScript { payloads(it, "p.ts", TYPESCRIPT) }
        assertEquals(kotlin.joinToString("\n"), lua.joinToString("\n"), "Lua")
        assertEquals(kotlin.joinToString("\n"), typeScript.joinToString("\n"), "TypeScript")
    }

    @Test
    fun TypeScript_OwnPayload_ComesBackAsTheSameObject() {
        val source = """
            const object = { length: 2, target: { name: "own" } }, list = [1, 2];
            export function onCreate(ctx: any) {
              ctx.events.on("own.object", (e: any) => ctx.log.info("T object " + (e === object)));
              ctx.events.on("own.list", (e: any) => ctx.log.info("T list " + (e === list)));
              ctx.events.emit("own.object", object);
              ctx.events.emit("own.list", list);
            }
        """.trimIndent()
        val said = typeScript { play(it, "p.ts", source) }
        assertEquals(listOf("T object true", "T list true"), said.filter { it.startsWith("T ") }, said.toString())
    }

    private companion object {
        const val DT = 1f / 60f

        val KOTLIN = """
            fun dump(v: Any?): String = when (v) {
                is ScriptAiStateChange -> dump(mapOf("entity" to v.entity, "from" to v.from, "to" to v.to))
                is ScriptAiTargetSpotted -> dump(mapOf("entity" to v.entity, "target" to v.target))
                is ScriptEntity -> "@" + v.name
                is Vector3f -> "(" + v.x + "," + v.y + "," + v.z + ")"
                is String -> "'" + v + "'"
                is List<*> -> v.joinToString(",", "[", "]") { dump(it) }
                is Map<*, *> -> v.entries.filter { it.value != null }.sortedBy { it.key.toString() }
                    .joinToString(",", "{", "}") { it.key.toString() + "=" + dump(it.value) }
                is Number, is Boolean -> v.toString()
                else -> "not a script type: " + v
            }
            onCreate { ctx ->
                for (name in listOf(NAMES)) ctx.events.on(name) { e -> ctx.log.info("T " + name + " " + dump(e)) }
            }
        """.trimIndent()

        val LUA = """
            local function dump(v)
              if type(v) == "string" then return "'" .. v .. "'" end
              if type(v) ~= "table" then return tostring(v) end
              if v.transform then return "@" .. v.name end
              if v.x then return "(" .. v.x .. "," .. v.y .. "," .. v.z .. ")" end
              local parts = {}
              if #v > 0 then
                for i = 1, #v do parts[i] = dump(v[i]) end
                return "[" .. table.concat(parts, ",") .. "]"
              end
              local keys = {}
              for key in pairs(v) do keys[#keys + 1] = key end
              table.sort(keys)
              for i, key in ipairs(keys) do parts[i] = key .. "=" .. dump(v[key]) end
              return "{" .. table.concat(parts, ",") .. "}"
            end
            function onCreate(ctx)
              for _, name in ipairs({ NAMES }) do
                ctx.events.on(name, function(e) ctx.log.info("T " .. name .. " " .. dump(e)) end)
              end
            end
        """.trimIndent()

        val TYPESCRIPT = """
            function dump(v: any): string {
              if (typeof v === "string") return "'" + v + "'";
              if (typeof v === "number") return String(v + 0);
              if (typeof v === "boolean") return String(v);
              if (typeof v !== "object") return "not a plain value: " + typeof v;
              if (Array.isArray(v)) return "[" + v.map(dump).join(",") + "]";
              if (typeof v.x === "number") return "(" + v.x + "," + v.y + "," + v.z + ")";
              if (Object.getPrototypeOf(v) !== Object.prototype) return "not a plain object: " + v;
              if (v.transform) return "@" + v.name;
              return "{" + Object.keys(v).filter((k) => v[k] !== null).sort().map((k) => k + "=" + dump(v[k])).join(",") + "}";
            }
            export function onCreate(ctx: any) {
              for (const name of [NAMES]) ctx.events.on(name, (e: any) => ctx.log.info("T " + name + " " + dump(e)));
            }
        """.trimIndent()
    }
}
