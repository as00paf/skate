package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PrecompiledScriptsTest {
    @TempDir
    lateinit var cache: File

    private val spinner = """
        var turns = 0
        onCreate { ctx -> ctx.entity.name = "created" }
        onUpdate { ctx, dt -> turns++; ctx.entity.transform.rotation.y += 90f * dt; ctx.log.info("turns " + turns) }
    """.trimIndent()

    private fun cook(vararg scripts: Pair<String, String>) =
        KotlinScriptCooker(cache).cook(scripts.associate { (path, text) -> path to text.toByteArray() })

    private fun pack(result: KotlinScriptCooker.Result): Map<String, ByteArray> = result.inputs.associate { it.relativePath to it.bytes }

    /** A host that must never be asked: proves the precompiled path ran. */
    private class Refusing : ScriptHost {
        val asked = mutableListOf<String>()
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = ScriptLanguage.KOTLIN.extensions
        override fun load(source: ScriptSource): ScriptLoadResult {
            asked += source.path
            return ScriptLoadResult.Failure(listOf(ScriptError(source.path, null, null, "compiler fallback")))
        }
    }

    @Test
    fun CookedScript_RunsFromItsClass_WithoutTheCompiler() {
        val cooked = cook("Assets/Scripts/Spinner.kts" to spinner, "Assets/Scripts/Copy.kts" to spinner, "Assets/Scripts/Note.lua" to "-- lua")
        assertEquals(emptyList(), cooked.errors)
        val entries = pack(cooked)
        val key = PrecompiledScripts.keyOf(spinner)
        assertEquals(setOf(PrecompiledScripts.INDEX_PATH, PrecompiledScripts.artifactPath(key, "jar")), entries.keys, "one jar per distinct source")

        val fallback = Refusing()
        val host = PrecompiledKotlinScriptHost(entries::get, fallback = fallback)
        val go = GameObject("Spinner").addComponent(Transform())
        val scene = Scene().also { it.addChild(go) }
        val component = ScriptComponent("Assets/Scripts/Spinner.kts").also { go.addComponent(it) }
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            sceneRoot = { scene },
            onError = { errors += it },
            logSink = { _, m -> logs += m },
            readSource = { spinner },
        )

        runtime.update(listOf(component), 0.5f)
        runtime.update(listOf(component), 0.5f)

        assertEquals(emptyList(), errors)
        assertEquals(emptyList(), fallback.asked)
        assertEquals(1, host.precompiledLoads)
        assertEquals("created", go.name)
        assertEquals(90f, go.requireComponent<Transform>().rotation.y, 1e-4f)
        assertTrue(logs.any { it.endsWith("turns 2") }, logs.toString())
    }

    @Test
    fun ScriptsOfOneSource_ShareTheirClasses_UnlessTheyHoldStaticState() {
        val counter = """
            object Count { var starts = 0 }
            onCreate { ctx -> Count.starts++; ctx.log.info("starts " + Count.starts) }
        """.trimIndent()

        val (spinners, spinnerLogs) = runTwo(spinner)
        assertEquals(1, spinners.precompiledLoads)
        assertEquals(2, spinnerLogs.count { it.endsWith("turns 1") }, "each script has its own variables: $spinnerLogs")

        val (counters, counterLogs) = runTwo(counter)
        assertEquals(2, counters.precompiledLoads)
        assertEquals(2, counterLogs.count { it.endsWith("starts 1") }, "each script has its own object: $counterLogs")
    }

    /** One update of two entities with the script [text]. */
    private fun runTwo(text: String): Pair<PrecompiledKotlinScriptHost, List<String>> {
        val host = PrecompiledKotlinScriptHost(pack(cook("Assets/Scripts/Two.kts" to text))::get, fallback = Refusing())
        val scene = Scene()
        val scripts = List(2) { i ->
            ScriptComponent("Assets/Scripts/Two.kts").also {
                scene.addChild(GameObject("Two $i").addComponent(Transform()).addComponent(it))
            }
        }
        val logs = mutableListOf<String>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            sceneRoot = { scene },
            onError = { error(it.toString()) },
            logSink = { _, m -> logs += m },
            readSource = { text },
        )
        runtime.update(scripts, 0.5f)
        return host to logs
    }

    @Test
    fun SourceNotCooked_GoesToTheFallback_OrFailsWithoutOne() {
        val entries = pack(cook("Assets/Scripts/Spinner.kts" to spinner))
        val edited = ScriptSource("Assets/Scripts/Spinner.kts", "$spinner\n// edited after export")
        val fallback = Refusing()

        assertIs<ScriptLoadResult.Failure>(PrecompiledKotlinScriptHost(entries::get, fallback = fallback).load(edited))
        assertEquals(listOf(edited.path), fallback.asked, "the runtime compiler gets the edited source")

        val noCompiler = PrecompiledKotlinScriptHost(entries::get).load(edited)
        assertIs<ScriptLoadResult.Failure>(noCompiler)
        assertTrue(noCompiler.errors.single().message.contains("not precompiled"), noCompiler.errors.toString())

        val noPack = PrecompiledKotlinScriptHost({ null }).load(ScriptSource("a.kts", spinner))
        assertIs<ScriptLoadResult.Failure>(noPack)
    }

    @Test
    fun ScriptThatDoesNotCompile_IsReported_OthersStillCook() {
        val cooked = cook("Assets/Scripts/Broken.kts" to "onUpdate { ctx, dt -> notAFunction() }", "Assets/Scripts/Spinner.kts" to spinner)

        assertEquals("Assets/Scripts/Broken.kts", cooked.errors.single().path)
        assertTrue(PrecompiledScripts.artifactPath(PrecompiledScripts.keyOf(spinner), "jar") in pack(cooked))
    }

    @Test
    fun NoKotlinScripts_CookToNothing() {
        assertEquals(emptyList(), cook("Assets/Scripts/Picker.lua" to "-- lua").inputs)
    }

    @Test
    fun AndroidExport_RejectsTypeScriptAndJavaScript_KeepsKotlinAndLua() {
        val unsupported = androidUnsupportedScripts(listOf("Assets/Scripts/A.kts", "Assets/Scripts/B.lua", "Assets/Scripts/Hud.ts", "Assets/Scripts/Util.js"))

        assertEquals(listOf("Assets/Scripts/Hud.ts", "Assets/Scripts/Util.js"), unsupported)
        val message = androidUnsupportedMessage(unsupported)
        assertTrue(message.contains("Hud.ts") && message.contains("Kotlin") && message.contains("Lua"), message)
    }
}
