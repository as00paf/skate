package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.events.AttackResolved
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.events.GameplayEvent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.events.InventoryRefused
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.events.ItemAdded
import com.pafoid.skate.engine.events.ItemEquipped
import com.pafoid.skate.engine.events.TrickCompleted
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.GameplayEventBindings
import com.pafoid.skate.engine.scripting.runtime.NoFacadeEnv
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import java.io.File
import java.lang.reflect.Modifier
import java.util.concurrent.Executor
import java.util.jar.JarFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class GameplayEventBindingsTest {

    /** Every concrete `GameplayEvent` subclass compiled into the engine (the module that declares `GameplayEvent`). */
    private fun engineGameplayEvents(): Set<Class<*>> {
        val base = GameplayEvent::class.java
        val root = File(base.protectionDomain.codeSource.location.toURI())
        val prefix = "com/pafoid/skate/"
        val names = if (root.isDirectory) {
            root.walk().filter { it.isFile && it.name.endsWith(".class") }
                .map { it.relativeTo(root).invariantSeparatorsPath }.filter { it.startsWith(prefix) }.toList()
        } else {
            JarFile(root).use { jar -> jar.entries().asSequence().map { it.name }.filter { it.startsWith(prefix) && it.endsWith(".class") }.toList() }
        }
        return names.asSequence()
            .map { it.removeSuffix(".class").replace('/', '.') }
            .mapNotNull { runCatching { Class.forName(it, false, base.classLoader) }.getOrNull() }
            .filter { base.isAssignableFrom(it) && it != base && !Modifier.isAbstract(it.modifiers) && !it.isInterface }
            .toSet()
    }

    @Test
    fun EveryGameplayEventSubclass_HasAScriptBinding() {
        val events = engineGameplayEvents()
        assertTrue(TrickCompleted::class.java in events && InventoryRequest.Add::class.java in events, "the scan finds the events: $events")

        val bound = GameplayEventBindings.types.map { it.java }.toSet()
        val missing = (events - bound).map { it.name }.sorted()
        assertEquals(emptyList(), missing, "add a row to GameplayEventBindings for each")
        assertEquals(GameplayEventBindings.types.size, bound.size, "one row per type")
    }

    @Test
    fun Payloads_HoldScriptTypesOnly_AndCopyVectors() {
        val owner = GameObject("Hero")
        val point = Vector3f(1f, 2f, 3f)
        val hit = GameplayEventBindings.scriptEventOf(HitEvent(null, owner, 5f, point = point), NoFacadeEnv).orFail()
        assertEquals("gameplay.hit", hit.first)
        val payload = hit.second as Map<*, *>
        assertEquals("Hero", (payload["target"] as ScriptEntity).name)
        assertEquals(null, payload["attacker"])
        assertEquals(point, payload["point"])
        assertNotSame(point, payload["point"], "a copy: a script cannot move the engine's vector")

        val swordEquipped = ItemEquipped(owner, "hand", ItemStack("sword", 1, durability = 3))
        val equipped = GameplayEventBindings.scriptEventOf(swordEquipped, NoFacadeEnv).orFail()
        assertEquals(mapOf("itemId" to "sword", "count" to 1), (equipped.second as Map<*, *>)["stack"])

        val unknownItem = InventoryRefused(InventoryRequest.Add(owner, "gem", 2), "unknown_item")
        val refused = GameplayEventBindings.scriptEventOf(unknownItem, NoFacadeEnv).orFail()
        val request = (refused.second as Map<*, *>)["request"] as Map<*, *>
        assertEquals("inventory.request.add", request["event"])
        assertEquals("gem", request["itemId"])

        val attack = AttackRequest(owner, AttackKind.MELEE, Vector3f(), Vector3f(0f, 0f, 1f), 10f)
        val hitOwner = AttackResolved(attack, listOf(owner))
        val resolved = GameplayEventBindings.scriptEventOf(hitOwner, NoFacadeEnv).orFail().second as Map<*, *>
        assertEquals("MELEE", (resolved["request"] as Map<*, *>)["kind"])
        assertEquals(listOf("Hero"), (resolved["targets"] as List<*>).map { (it as ScriptEntity).name })

        val shot = WeaponImpact(owner, "pistol", null, point, Vector3f(0f, 1f, 0f), "metal")
        val impact = GameplayEventBindings.scriptEventOf(shot, NoFacadeEnv).orFail()
        assertEquals("weapon.impact", impact.first)
        val impactPayload = impact.second as Map<*, *>
        val impactFields = listOf("weaponId", "target", "point", "surface")
        assertEquals(listOf("pistol", null, point, "metal"), impactFields.map(impactPayload::get))

        val blast = Exploded(owner, null, point, Vector3f(0f, 1f, 0f), "wood", 4f)
        val exploded = GameplayEventBindings.scriptEventOf(blast, NoFacadeEnv).orFail()
        assertEquals("gameplay.exploded", exploded.first)
        val blastPayload = exploded.second as Map<*, *>
        assertEquals("Hero", (blastPayload["source"] as ScriptEntity).name)
        val blastFields = listOf("attacker", "point", "surface", "radius")
        assertEquals(listOf(null, point, "wood", 4f), blastFields.map(blastPayload::get))

        assertEquals(null, GameplayEventBindings.scriptEventOf(object : GameplayEvent("game.custom") {}, NoFacadeEnv))
    }

    private class Host(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    private class Play(hosts: ScriptHostRegistry, path: String, source: String = "") {
        val events = EventSystem()
        val logger = LoggerService()
        val errors = ArrayList<ScriptErrorEvent>()
        val scene = Scene("play")
        val hero: GameObject = GameObject("Hero").addComponent(Transform())
        private val scripting = ScriptingSystem(
            logger, events, compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null }, hosts = hosts,
        )

        init {
            events.subscribe<ScriptErrorEvent> { errors += it }
            scene.addChild(hero)
            scene.addChild(GameObject("HUD").addComponent(Transform()).addComponent(ScriptComponent(path)))
            scripting.init(scene)
            scene.isRunning = true
            frame()
        }

        fun frame() = scripting.update(1f / 60f)
        fun said(): List<String> = logger.logs.map { it.message.substringAfter("] ") }
    }

    @Test
    fun KotlinScripts_ReceiveTrickCompleted_AndInventoryEvents_FromTheEventSystem() {
        val heard = ArrayList<String>()
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) {
                ctx.events.on("trick.completed") { e -> (e as Map<*, *>).let { heard += "trick ${it["trickName"]} ${it["score"]} ${it["style"]}" } }
                ctx.events.on("inventory.added") { e ->
                    (e as Map<*, *>).let { heard += "added ${(it["owner"] as ScriptEntity).name} ${it["itemId"]} x${it["count"]}" }
                }
            }
        }
        val play = Play(ScriptHostRegistry().apply { register(Host(script)) }, "Hud.fake")

        play.events.publish(TrickCompleted("kickflip", 250, 1.5f))
        play.events.publish(ItemAdded(play.hero, "coin", 3))
        assertEquals(emptyList(), heard, "delivered at the next update")
        play.frame()

        assertEquals(listOf("trick kickflip 250 1.5", "added Hero coin x3"), heard)
        assertEquals(emptyList(), play.errors)
    }

    @Test
    fun LuaScripts_ReadPayloadFields_AsTables() {
        val lua = """
            function onCreate(ctx)
              ctx.events.on("trick.completed", function(e) ctx.log.info("trick " .. e.trickName .. " " .. e.score) end)
              ctx.events.on("inventory.equipped", function(e)
                ctx.log.info("equipped " .. e.owner.name .. " " .. e.slotId .. " " .. e.stack.itemId .. " x" .. e.stack.count)
              end)
              ctx.events.on("gameplay.hit", function(e) ctx.log.info("hit " .. e.target.name .. " at " .. e.point.y) end)
            end
        """.trimIndent()
        val play = Play(ScriptHostRegistry().apply { register(LuaScriptHost()) }, "Hud.lua", lua)

        play.events.publish(TrickCompleted("ollie", 100, 1f))
        play.events.publish(ItemEquipped(play.hero, "hand", ItemStack("sword", 1)))
        play.events.publish(HitEvent(null, play.hero, 5f, point = Vector3f(0f, 2f, 0f)))
        play.frame()

        assertEquals(emptyList(), play.errors.map { it.error })
        val said = play.said()
        listOf("trick ollie 100", "equipped Hero hand sword x1", "hit Hero at 2").forEach { assertTrue(it in said, "\"$it\" in $said") }
    }
}
