package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptStatOps
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

class ScriptStatsTest {
    private class KotlinHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("kts")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    @Test
    fun KotlinScript_ReadsStats_AppliesModifiers_AndObservesOnChanged() {
        val events = EventSystem()
        val logger = LoggerService()
        val changes = ArrayList<String>()
        val seen = ArrayList<String>()
        val script = object : Script {
            var frame = 0
            override fun onCreate(ctx: ScriptContext) {
                ctx.stats.onChanged { stat, old, new -> changes += "$stat $old->$new" }
            }

            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                if (++frame != 1) return
                ctx.stats.setBase("strength", 6f)
                ctx.stats.addModifier("strength", ScriptStatOps.ADD, 2f, source = "buff")
                ctx.stats.addModifier("strength", ScriptStatOps.MULTIPLY, 2f, source = "pad", duration = 5f)
                seen += "strength=${ctx.stats.get("strength")} base=${ctx.stats.base("strength")} " +
                    "damage=${ctx.stats.get("damage")}"
                seen += "removed=${ctx.stats.removeBySource("buff")} strength=${ctx.stats.get("strength")}"
                ctx.stats.setBase("missing", 1f)
                seen += "missing=${ctx.stats.get("missing")}"
            }
        }
        val scripting = ScriptingSystem(
            logger, events,
            compileExecutor = Executor(Runnable::run),
            readBytes = { "".toByteArray() },
            hosts = ScriptHostRegistry().apply { register(KotlinHost(script)) },
        )
        val scene = Scene("Level1")
        val player = GameObject("Player").addComponent(Transform()).addComponent(ScriptComponent("Player.kts"))
        val stats = StatsComponent(mutableListOf("strength=4", "damage=strength*2"))
        player.addComponent(stats)
        stats.publisher = events::publish
        scene.addChild(player)
        scripting.init(scene)
        scene.isRunning = true

        scripting.update(1f / 60f)
        assertEquals(emptyList(), changes, "changes arrive before the next update")
        scripting.update(1f / 60f)

        assertEquals(listOf("strength=16.0 base=6.0 damage=32.0", "removed=1 strength=12.0", "missing=0.0"), seen)
        assertEquals(
            setOf("strength 4.0->6.0", "damage 8.0->12.0", "strength 6.0->8.0", "damage 12.0->16.0"),
            changes.take(4).toSet(),
        )
    }
}
