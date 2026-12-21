package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScriptAchievementsTest {
    private class KotlinHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("kts")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    @Test
    fun KotlinScript_ReportsAndUnlocks_AndObservesOnUnlocked() {
        val events = EventSystem()
        val logger = LoggerService()
        val service = AchievementService(publish = { events.publish(it) }).apply {
            define(
                AchievementSet(
                    listOf(
                        AchievementDefinition("first", "a.first", "a.first.d"),
                        AchievementDefinition("stars", "a.stars", "a.stars.d", goal = 3),
                    ),
                ),
            )
        }
        val unlocked = ArrayList<String>()
        val seen = ArrayList<String>()
        val script = object : Script {
            var frame = 0
            override fun onCreate(ctx: ScriptContext) {
                ctx.achievements.onUnlocked { unlocked += it }
            }

            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                if (++frame != 1) return
                ctx.achievements.unlock("first")
                ctx.achievements.report("stars", 2)
                seen += "stars=${ctx.achievements.progress("stars")} unlocked=${ctx.achievements.isUnlocked("stars")}"
                ctx.achievements.report("stars")
                seen += "first=${ctx.achievements.isUnlocked("first")} stars=${ctx.achievements.isUnlocked("stars")}"
            }
        }
        val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(achievements = service),
            compileExecutor = Executor(Runnable::run),
            readBytes = { "".toByteArray() },
            hosts = ScriptHostRegistry().apply { register(KotlinHost(script)) },
        )
        val scene = Scene("Level1")
        scene.addChild(GameObject("Player").addComponent(Transform()).addComponent(ScriptComponent("Player.kts")))
        scripting.init(scene)
        scene.isRunning = true

        scripting.update(1f / 60f)
        assertEquals(emptyList(), unlocked, "the unlock event comes before the next update")
        scripting.update(1f / 60f)

        assertEquals(listOf("stars=2 unlocked=false", "first=true stars=true"), seen)
        assertEquals(listOf("first", "stars"), unlocked)
        assertTrue(service.isUnlocked("stars"))
        assertFalse(service.isUnlocked("missing"))
    }
}
