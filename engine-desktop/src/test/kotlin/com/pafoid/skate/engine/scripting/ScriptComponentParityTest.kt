package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptClouds
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptScene
import com.pafoid.skate.engine.scripting.completion.apiIndexFromReflection
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptFacades
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.joml.Vector3f
import org.joml.Vector4f
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Every component a Kotlin script can get, the scene and its clouds have a wrapper with the same members in Lua and
 * TypeScript. A script reads each property of a recording facade, writes back what it read when the property is a
 * `var`, and looks up each function.
 */
class ScriptComponentParityTest {

    @Test
    fun EveryComponent_HasALookupName() {
        val unnamed = ScriptFacades.components.filterValues { it == null }.keys.map { it.simpleName }
        assertEquals(emptyList(), unnamed, "call ScriptFacades.registerName, so Lua and TypeScript can get them")
    }

    @Test
    fun EveryComponent_HasAllItsMembersInLua() = assertEquals(
        emptyList(), missing(LuaScriptHost(), "parity.lua", ::luaScript),
        "add them to the component's table in LuaScriptHost or LuaGameplayFacades",
    )

    @Test
    fun EveryComponent_HasAllItsMembersInTypeScript() {
        val host = TypeScriptHost()
        try {
            assertEquals(
                emptyList(), missing(host, "parity.ts", ::typeScript),
                "add them to the component's wrapper in ts-prelude.js, and its type to buildHostAccess",
            )
        } finally {
            host.close()
        }
    }

    @Test
    fun TheScene_HasAllItsMembersInLua() = assertEquals(
        emptyList(), SCENE_TYPES.flatMap { missing(LuaScriptHost(), "parity.lua", ::luaScript, it) },
        "add them to sceneTable in LuaScriptHost, or to LuaGameplayFacades",
    )

    @Test
    fun TheScene_HasAllItsMembersInTypeScript() {
        val host = TypeScriptHost()
        try {
            assertEquals(
                emptyList(), SCENE_TYPES.flatMap { missing(host, "parity.ts", ::typeScript, it) },
                "add them to sceneOf or cloudsOf in ts-prelude.js",
            )
        } finally {
            host.close()
        }
    }

    @Test
    fun AComponentWithoutAWrapper_IsReported() {
        val components = mapOf<String, KClass<*>>("Lamp" to Lamp::class)
        val expected = listOf("Lamp.isOn", "Lamp.power (read)", "Lamp.power (write)", "Lamp.flicker()")
        assertEquals(expected.sorted(), missing(LuaScriptHost(), "parity.lua", ::luaScript, components))
        val host = TypeScriptHost()
        try {
            assertEquals(expected.sorted(), missing(host, "parity.ts", ::typeScript, components))
        } finally {
            host.close()
        }
    }

    private interface Lamp {
        var power: Float
        val isOn: Boolean
        fun flicker(times: Int)
    }

    private class Property(val name: String, val getter: Method, val setter: Method?)

    private class Members(type: KClass<*>) {
        private val methods = type.java.methods.filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
        private val readOnly = API.type(type.simpleName)?.members.orEmpty()
            .filter { it.signature.startsWith("val ") }.map { it.name }.toSet()

        val properties = methods.filter { it.isGetter() }.map { getter ->
            val stem = getter.name.removePrefix("get").removePrefix("is")
            val name = if (getter.name.startsWith("is")) getter.name else stem.replaceFirstChar(Char::lowercase)
            val setter = methods.firstOrNull {
                name !in readOnly && it.name == "set$stem" && it.parameterTypes.toList() == listOf(getter.returnType)
            }
            Property(name, getter, setter)
        }

        val functions = (methods - properties.flatMap { listOfNotNull(it.getter, it.setter) }.toSet())
            .map { it.name }.distinct()

        private fun Method.isGetter() = parameterCount == 0 && returnType != Void.TYPE && GETTER.containsMatchIn(name)
    }

    private class Recorder(type: KClass<*>) : InvocationHandler {
        val calls = mutableSetOf<Method>()
        val facade: Any = Proxy.newProxyInstance(type.java.classLoader, arrayOf(type.java), this)

        override fun invoke(proxy: Any, method: Method, args: Array<Any?>?): Any? = when (method.name) {
            "toString" -> "recorder"
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.first()
            else -> {
                calls += method
                sample(method.returnType)
            }
        }

        private fun sample(type: Class<*>): Any? = when (type) {
            Float::class.java -> 0.5f
            Int::class.java -> 1
            Boolean::class.java -> true
            String::class.java -> "text"
            Vector3f::class.java -> Vector3f()
            Vector4f::class.java -> Vector4f()
            List::class.java -> emptyList<Any>()
            else -> null
        }
    }

    private fun missing(
        host: ScriptHost,
        path: String,
        script: (Map<String, Members>) -> String,
        components: Map<String, KClass<*>> = ScriptFacades.components.entries
            .mapNotNull { (type, name) -> name?.let { it to type } }.toMap(),
    ): List<String> {
        val members = components.mapValues { Members(it.value) }
        val recorders = components.mapValues { Recorder(it.value) }
        val functions = run(FacadeHost(host, recorders.mapValues { it.value.facade }), path, script(members))
        return members.flatMap { (component, m) ->
            val calls = recorders.getValue(component).calls
            m.properties.flatMap { p ->
                val read = if (p.setter == null) p.name else "${p.name} (read)"
                listOfNotNull(
                    read.takeIf { p.getter !in calls },
                    "${p.name} (write)".takeIf { p.setter != null && p.setter !in calls },
                )
            }.map { "$component.$it" } + m.functions.map { "$component.$it()" }.filter { it !in functions }
        }.sorted()
    }

    private fun run(host: ScriptHost, path: String, source: String): Set<String> {
        val script = ScriptComponent(path)
        GameObject("Host").addComponent(Transform()).addComponent(script)
        val said = mutableSetOf<String>()
        val errors = mutableListOf<String>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            sceneRoot = { Scene() },
            onError = { errors += it.toString() },
            logSink = { _, message -> said += message.substringAfter("] ") },
            readSource = { source },
        )
        runtime.update(listOf(script), 1f / 60f)
        assertEquals(emptyList(), errors)
        return said
    }

    /** Runs [host]'s scripts on an entity whose components are [facades], or on the scene under [SCENE] or [CLOUDS]. */
    private class FacadeHost(private val host: ScriptHost, private val facades: Map<String, Any>) : ScriptHost by host {
        override fun load(source: ScriptSource): ScriptLoadResult = when (val result = host.load(source)) {
            is ScriptLoadResult.Failure -> result
            is ScriptLoadResult.Success -> ScriptLoadResult.Success(object : ScriptFactory {
                override fun instantiate(): Script {
                    val script = result.factory.instantiate()
                    return object : Script {
                        override fun onCreate(ctx: ScriptContext) = script.onCreate(withFacades(ctx))
                    }
                }
            })
        }

        private fun withFacades(ctx: ScriptContext): ScriptContext = object : ScriptContext by ctx {
            override val entity = object : ScriptEntity by ctx.entity {
                override fun component(name: String): Any? = facades[name]
            }
            override val scene = facades[SCENE] as ScriptScene? ?: object : ScriptScene by ctx.scene {
                override val clouds = facades[CLOUDS] as ScriptClouds?
            }
        }
    }

    private fun luaScript(members: Map<String, Members>) = buildString {
        appendLine("function onCreate(ctx)")
        members.forEach { (component, m) ->
            val get = expression(component)
            m.properties.forEach { p ->
                val write = if (p.setter == null) "" else "c.${p.name} = v"
                appendLine("  pcall(function() local c = $get; local v = c.${p.name}; $write end)")
            }
            m.functions.forEach { f ->
                val say = "ctx.log.info(\"$component.$f()\")"
                appendLine("  pcall(function() if type($get.$f) == \"function\" then $say end end)")
            }
        }
        appendLine("end")
    }

    private fun typeScript(members: Map<String, Members>) = buildString {
        appendLine("export function onCreate(ctx: any) {")
        members.forEach { (component, m) ->
            val get = expression(component)
            m.properties.forEach { p ->
                val write = if (p.setter == null) "" else "c.${p.name} = v;"
                appendLine("  try { const c = $get; const v = c.${p.name}; $write } catch (e) { }")
            }
            m.functions.forEach { f ->
                appendLine("  if (typeof $get.$f === \"function\") ctx.log.info(\"$component.$f()\");")
            }
        }
        appendLine("}")
    }

    private companion object {
        val API = apiIndexFromReflection()
        val GETTER = Regex("^(get|is)[A-Z]")
        const val SCENE = "ctx.scene"
        const val CLOUDS = "ctx.scene.clouds"

        /** Apart: a recorded scene has no clouds. */
        val SCENE_TYPES = listOf(mapOf(SCENE to ScriptScene::class), mapOf(CLOUDS to ScriptClouds::class))

        fun expression(name: String) = if (name.startsWith("ctx.")) name else "ctx.entity.getComponent(\"$name\")"
    }
}
