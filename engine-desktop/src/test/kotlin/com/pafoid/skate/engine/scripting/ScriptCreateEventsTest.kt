package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

/** An event emitted in `onCreate` reaches the scripts created after the emitter. */
class ScriptCreateEventsTest {

    private class Host(val scripts: Map<String, Script>) : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = scripts.getValue(source.path)
        })
    }

    private val scene = Scene("events")
    private val errors = ArrayList<ScriptError>()
    private val log = ArrayList<String>()

    private fun runtime(
        vararg scripts: Pair<String, Script>,
        executor: Executor = Executor(Runnable::run),
    ) = ScriptRuntime(
        ScriptHostRegistry().apply { register(Host(scripts.toMap())) },
        sceneRoot = { scene },
        onError = { errors += it },
        readSource = { "" },
        compileExecutor = executor,
    )

    private fun scripted(path: String): ScriptComponent {
        val component = ScriptComponent(path)
        scene.addChild(GameObject(path).addComponent(Transform()).addComponent(component))
        return component
    }

    /** Emits `level.ready` in `onCreate`, and logs when its own first update runs. */
    private val emitter = object : Script {
        override fun onCreate(ctx: ScriptContext) {
            log += "emitter.create"
            ctx.events.emit("level.ready", "bunny-hill")
        }
    }

    /** Created after the emitter: listens in `onCreate`. */
    private val listener = object : Script {
        override fun onCreate(ctx: ScriptContext) {
            log += "listener.create"
            ctx.events.on("level.ready") { log += "listener.got:$it" }
        }

        override fun onUpdate(ctx: ScriptContext, dt: Float) {
            log += "listener.update"
        }
    }

    @Test
    fun AnEventEmittedInOnCreate_ReachesAScriptCreatedLaterInTheSameFrame_BeforeItsFirstUpdate() {
        val runtime = runtime("a.fake" to emitter, "b.fake" to listener)
        val components = listOf(scripted("a.fake"), scripted("b.fake"))

        runtime.update(components, 1f / 60f)
        runtime.update(components, 1f / 60f)

        assertEquals(emptyList(), errors)
        val created = listOf("emitter.create", "listener.create", "listener.got:bunny-hill")
        assertEquals(created + "listener.update" + "listener.update", log)
    }

    @Test
    fun AnEventEmittedInOnCreate_WaitsForAScriptStillCompiling() {
        val pending = ArrayList<Runnable>()
        val runtime = runtime("a.fake" to emitter, "b.fake" to listener, executor = { pending += it })
        val components = listOf(scripted("a.fake"), scripted("b.fake"))

        runtime.update(components, 1f / 60f)
        pending.removeAt(0).run() // the emitter compiles first; the listener's compile is still running
        runtime.update(components, 1f / 60f)
        assertEquals(listOf("emitter.create"), log)

        pending.removeAt(0).run()
        runtime.update(components, 1f / 60f)

        assertEquals(emptyList(), errors)
        assertEquals(listOf("emitter.create", "listener.create", "listener.got:bunny-hill", "listener.update"), log)
    }

    @Test
    fun AnEventEmittedOutsideOnCreate_IsSentAtOnce() {
        val sender = object : Script {
            override fun onCreate(ctx: ScriptContext) {
                ctx.events.on("ping") { log += "got:$it" }
            }

            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                ctx.events.emit("ping", 1)
                log += "after.emit"
            }
        }
        val runtime = runtime("s.fake" to sender)
        val components = listOf(scripted("s.fake"))

        runtime.update(components, 1f / 60f)

        assertEquals(listOf("got:1", "after.emit"), log)
    }
}
