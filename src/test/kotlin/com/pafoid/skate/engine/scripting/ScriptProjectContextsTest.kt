package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectContext
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptInput
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.ScriptInputScope
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** SCR-10: `pushContext(id)` pushes a project context (INP-11) with the priority and blocking the project sets. */
class ScriptProjectContextsTest {

    private val vehicle = ProjectContext("vehicle", "Vehicle", priority = 50, blocking = ContextBlocking.ALL)

    private fun projectContext(id: String) = vehicle.takeIf { it.id == id }

    @Test
    fun PushById_UsesTheProjectDefaults_UnknownIdGetsZeroAndConsume() {
        val stack = InputContextStack()
        val scope = ScriptInputScope(NoOpScriptInput, stack, "script:test", ::projectContext)

        val h = scope.pushContext("vehicle")
        scope.pushContext("custom")

        val entries = stack.entries().associateBy { it.context.id }
        assertEquals(50, entries.getValue("vehicle").priority)
        assertEquals(ContextBlocking.ALL, entries.getValue("vehicle").blocking)
        assertEquals("script:test", entries.getValue("vehicle").owner)
        assertEquals(0, entries.getValue("custom").priority)
        assertEquals(ContextBlocking.CONSUME_BOUND, entries.getValue("custom").blocking)
        assertTrue(scope.popContext(h))
        scope.releaseContexts()
        assertTrue(stack.entries().isEmpty())
    }

    @Test
    fun PushById_WithoutAStack_IsUnsupported() {
        assertEquals(-1, ScriptInputScope(NoOpScriptInput, null, "script:test", ::projectContext).pushContext("vehicle"))
        assertEquals(-1, NoOpScriptInput.pushContext("vehicle"))
    }

    private class FakeHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    private fun runtime(host: ScriptHost, source: String, services: ScriptServices, errors: MutableList<ScriptError>) =
        ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            services = services,
            sceneRoot = { Scene() },
            onError = { errors += it },
            readSource = { source },
        )

    private fun scripted(path: String) = ScriptComponent(path).also { GameObject("Car").addComponent(Transform()).addComponent(it) }

    /** Through the engine's own wiring: the InputSystem's stack and its loaded project actions. */
    @Test
    fun EngineServices_GiveScriptsTheInputStackAndTheProjectContexts() {
        val engine = Engine()
        val input = engine.createInputSystem()
        input.projectActions.apply(ProjectActionSet(contexts = listOf(vehicle)))
        val services = engine.scriptServices(NoOpScriptInput, NoOpScriptPhysics, inputSystem = input)
        assertSame(input.contexts, services.inputContexts)
        val handles = mutableListOf<Int>()
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) { handles += ctx.input.pushContext("vehicle") }
        }
        val errors = mutableListOf<ScriptError>()
        val component = scripted("car.fake")
        val rt = runtime(FakeHost(script), "src", services, errors)

        rt.update(listOf(component), 0.1f)

        assertEquals(emptyList(), errors)
        assertTrue(handles.single() > 0)
        val entry = input.contexts.entries().single { it.context.id == "vehicle" }
        assertEquals(50, entry.priority)
        assertEquals(ContextBlocking.ALL, entry.blocking)
        rt.stop()
        assertTrue(input.contexts.entries().none { it.context.id == "vehicle" }, "popped when the script is destroyed")
    }

    private fun hostServices(stack: InputContextStack) = ScriptServices(inputContexts = stack, projectContext = ::projectContext)

    @Test
    fun LuaScript_PushesAProjectContextById_ExplicitArgumentsStillWin() {
        val stack = InputContextStack()
        val errors = mutableListOf<ScriptError>()
        val source = """
            function onCreate(ctx)
              ctx.input.pushContext("vehicle")
              ctx.input.pushContext("menu", 7, "none")
            end
        """.trimIndent()
        val rt = runtime(LuaScriptHost(), source, hostServices(stack), errors)

        rt.update(listOf(scripted("car.lua")), 0.1f)

        assertEquals(emptyList(), errors)
        val entries = stack.entries().associateBy { it.context.id }
        assertEquals(50, entries.getValue("vehicle").priority)
        assertEquals(ContextBlocking.ALL, entries.getValue("vehicle").blocking)
        assertEquals(7, entries.getValue("menu").priority)
        assertEquals(ContextBlocking.NONE, entries.getValue("menu").blocking)
    }

    @Test
    fun TypeScript_PushesAProjectContextById() {
        val stack = InputContextStack()
        val errors = mutableListOf<ScriptError>()
        val source = """
            export function onCreate(ctx: any) {
              ctx.input.pushContext("vehicle");
              ctx.input.pushContext("menu", 7, "none");
            }
        """.trimIndent()
        val host = TypeScriptHost()
        try {
            runtime(host, source, hostServices(stack), errors).update(listOf(scripted("car.ts")), 0.1f)
        } finally {
            host.close()
        }

        assertEquals(emptyList(), errors)
        val entries = stack.entries().associateBy { it.context.id }
        assertEquals(50, entries.getValue("vehicle").priority)
        assertEquals(ContextBlocking.ALL, entries.getValue("vehicle").blocking)
        assertEquals(7, entries.getValue("menu").priority)
    }
}
