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
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.weapons.AmmoChanged
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.gameplay.weapons.WeaponHit
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import org.joml.Vector3f
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScriptWeaponsTest {
    private class KotlinHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("kts")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    @Test
    @Suppress("LongMethod") // one scenario: the script, the events it observes, then the checks
    fun KotlinScript_GivesSwitchesFiresAndReloads_AndObservesShots() {
        val events = EventSystem()
        val library = WeaponLibrary().apply {
            define(
                WeaponSet(
                    listOf(
                        WeaponDefinition("pistol", magazineSize = 8, ammoType = "9mm"),
                        WeaponDefinition("knife", magazineSize = 1),
                    ),
                ),
            )
        }
        val items = ItemDatabase().also { it.register(ItemDef("9mm", maxStack = 100)) }
        val published = ArrayList<Any>()
        val fired = ArrayList<String>()
        val hits = ArrayList<String>()
        val seen = ArrayList<String>()
        lateinit var player: GameObject
        val other = GameObject("Other").addComponent(Transform()).addComponent(WeaponHolderComponent())
        val script = object : Script {
            var frame = 0
            override fun onCreate(ctx: ScriptContext) {
                ctx.weapons.onFired { fired += it }
                ctx.weapons.onHit { weapon, target, damage -> hits += "$weapon ${target.name} $damage" }
            }

            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                if (++frame != 1) return
                val w = ctx.weapons
                seen += "give=${w.give("pistol", 30)} more=${w.give("pistol", 30)} " +
                    "none=${w.give("pistol")} unknown=${w.give("nope")}"
                seen += "owned=${w.owned} active=${w.active} ammo=${w.ammo().magazine}/${w.ammo().reserve}"
                seen += "give=${w.give("knife")} switch=${w.switchTo("knife")} missing=${w.switchTo("nope")}"
                seen += "knife=${w.ammo("knife").magazine}/${w.ammo("knife").reserve}"
                w.fire(hold = true)
                w.reload()
            }
        }
        val scripting = ScriptingSystem(
            LoggerService(), events,
            services = ScriptServices(
                items = items, weapons = library,
                publish = { published += it; events.publish(it) },
            ),
            compileExecutor = Executor(Runnable::run),
            readBytes = { "".toByteArray() },
            hosts = ScriptHostRegistry().apply { register(KotlinHost(script)) },
        )
        val scene = Scene("Level1")
        player = GameObject("Player").addComponent(Transform()).addComponent(WeaponHolderComponent())
            .addComponent(InventoryComponent(capacity = 4)).addComponent(ScriptComponent("Player.kts"))
        scene.addChild(player)
        scene.addChild(other)
        scripting.init(scene)
        scene.isRunning = true

        scripting.update(1f / 60f)
        events.publish(WeaponFired(other, "pistol", Vector3f(), Vector3f()))
        events.publish(WeaponFired(player, "pistol", Vector3f(), Vector3f()))
        events.publish(WeaponHit(player, "pistol", other, Vector3f(), 12f))
        events.publish(WeaponHit(other, "pistol", player, Vector3f(), 5f))
        scripting.update(1f / 60f)

        assertEquals(
            listOf(
                "give=true more=true none=false unknown=false",
                "owned=[pistol] active=pistol ammo=8/60",
                "give=true switch=true missing=false",
                "knife=1/-1",
            ),
            seen,
        )
        val holder = player.requireComponent<WeaponHolderComponent>()
        assertEquals(listOf("pistol", "knife"), holder.weapons)
        assertTrue(holder.firePressed && holder.fireHeld && holder.reloadRequested)
        assertEquals(1, holder.switchTo)
        assertTrue(published.any { it is AmmoChanged && it.weaponId == "pistol" && it.reserve == 60 })
        assertEquals(listOf("pistol"), fired)
        assertEquals(listOf("pistol Other 12.0"), hits)
    }

    @Test
    fun KotlinScript_WithoutHolder_ReturnsFalse() {
        val library = WeaponLibrary().apply { define(WeaponSet(listOf(WeaponDefinition("pistol")))) }
        val seen = ArrayList<String>()
        val script = object : Script {
            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                val w = ctx.weapons
                seen += "give=${w.give("pistol")} owned=${w.owned} switch=${w.switchTo("x")}"
            }
        }
        val scripting = ScriptingSystem(
            LoggerService(), EventSystem(),
            services = ScriptServices(weapons = library),
            compileExecutor = Executor(Runnable::run),
            readBytes = { "".toByteArray() },
            hosts = ScriptHostRegistry().apply { register(KotlinHost(script)) },
        )
        val scene = Scene("Level1")
        scene.addChild(GameObject("Player").addComponent(Transform()).addComponent(ScriptComponent("Player.kts")))
        scripting.init(scene)
        scene.isRunning = true

        scripting.update(1f / 60f)

        assertEquals(listOf("give=false owned=[] switch=false"), seen)
    }
}
