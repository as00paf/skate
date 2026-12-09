package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptCooker
import com.pafoid.skate.engine.scripting.host.PrecompiledKotlinScriptHost
import com.pafoid.skate.engine.scripting.host.PrecompiledScripts
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.androidUnsupportedMessage
import com.pafoid.skate.engine.scripting.host.androidUnsupportedScripts
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** SCR-19: Kotlin scripts compiled at export run from their classes, without the compiler. */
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
        assertEquals(90f, go.getComponent<Transform>()!!.rotation.y, 1e-4f)
        assertTrue(logs.any { it.endsWith("turns 2") }, logs.toString())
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
