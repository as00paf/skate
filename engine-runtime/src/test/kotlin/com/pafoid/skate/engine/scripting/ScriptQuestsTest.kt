package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestSet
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

class ScriptQuestsTest {
    private class KotlinHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("kts")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    @Test
    fun KotlinScript_DrivesQuest_AndObservesOnCompleted() {
        val events = EventSystem()
        val logger = LoggerService()
        val service = QuestService(publish = { events.publish(it) }).apply {
            define(
                QuestSet(
                    listOf(
                        QuestDefinition(
                            "stars", "q.stars", "q.stars.d",
                            objectives = listOf(
                                ObjectiveDefinition("collect", "o.collect", goal = 3),
                                ObjectiveDefinition("reach", "o.reach"),
                            ),
                        ),
                        QuestDefinition("later", "q.later", "q.later.d", requires = listOf("stars")),
                    ),
                ),
            )
        }
        val completed = ArrayList<String>()
        val seen = ArrayList<String>()
        val script = object : Script {
            var frame = 0
            override fun onCreate(ctx: ScriptContext) {
                ctx.quests.onCompleted { completed += it }
            }

            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                if (++frame != 1) return
                seen += "later=${ctx.quests.state("later")} stars=${ctx.quests.state("stars")}"
                ctx.quests.start("stars")
                ctx.quests.report("stars", "collect", 2)
                seen += "state=${ctx.quests.state("stars")} collect=${ctx.quests.progress("stars", "collect")}"
                ctx.quests.report("stars", "collect")
                ctx.quests.complete("stars", "reach")
                seen += "stars=${ctx.quests.state("stars")} later=${ctx.quests.state("later")}"
                ctx.quests.report("missing", "x")
            }
        }
        val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(quests = service),
            compileExecutor = Executor(Runnable::run),
            readBytes = { "".toByteArray() },
            hosts = ScriptHostRegistry().apply { register(KotlinHost(script)) },
        )
        val scene = Scene("Level1")
        scene.addChild(GameObject("Player").addComponent(Transform()).addComponent(ScriptComponent("Player.kts")))
        scripting.init(scene)
        scene.isRunning = true

        scripting.update(1f / 60f)
        assertEquals(emptyList(), completed, "the completion event comes before the next update")
        scripting.update(1f / 60f)

        assertEquals(
            listOf("later=locked stars=available", "state=active collect=2", "stars=completed later=available"),
            seen,
        )
        assertEquals(listOf("stars"), completed)
    }
}
