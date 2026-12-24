package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.assets.pack.PackInput
import java.io.ByteArrayInputStream
import java.io.File
import java.util.jar.JarInputStream

/**
 * Compiles a project's `.kts` scripts at export into [PrecompiledScripts] pack entries: one jar per distinct
 * source plus the index. Compiles go through a [KotlinScriptHost] whose disk cache is [cacheDir] (the project's
 * script cache), so scripts the editor already compiled are not compiled again.
 */
class KotlinScriptCooker(private val cacheDir: File) {

    /** The pack entries to add, and the scripts that did not compile (the export carries on without them). */
    class Result(val inputs: List<PackInput>, val errors: List<ScriptError>)

    /**
     * [scripts]: pack path → source bytes. Non-Kotlin paths are ignored; no Kotlin script cooks to no entries.
     * [onScript] gets each path before its compile.
     */
    fun cook(scripts: Map<String, ByteArray>, onScript: (String) -> Unit = {}): Result {
        val kotlin = scripts.filterKeys { it.substringAfterLast('.').lowercase() in ScriptLanguage.KOTLIN.extensions }
        if (kotlin.isEmpty()) return Result(emptyList(), emptyList())
        val host = KotlinScriptHost(cacheDir = { cacheDir })
        val index = sortedMapOf<String, String>()
        val inputs = mutableListOf<PackInput>()
        val errors = mutableListOf<ScriptError>()
        try {
            for ((path, bytes) in kotlin) {
                onScript(path)
                val script = ScriptSource(path, bytes.toString(Charsets.UTF_8))
                val key = PrecompiledScripts.keyOf(script.text)
                val compiled = if (key in index) null else compile(host, script, errors)
                val (className, jar) = compiled ?: continue
                index[key] = className
                val artifact = PrecompiledScripts.artifactPath(key, JvmScriptLoader.extension)
                inputs += PackInput(artifact, artifact, ARTIFACT_TYPE, jar)
            }
        } finally {
            host.close()
        }
        if (index.isNotEmpty()) {
            inputs += PackInput(PrecompiledScripts.INDEX_PATH, PrecompiledScripts.INDEX_PATH, INDEX_TYPE, PrecompiledScripts.encodeIndex(index))
        }
        return Result(inputs, errors)
    }

    /** The script's class and jar; null adds to [errors]. */
    private fun compile(
        host: KotlinScriptHost,
        script: ScriptSource,
        errors: MutableList<ScriptError>,
    ): Pair<String, ByteArray>? =
        when (val result = host.load(script)) {
            is ScriptLoadResult.Failure -> null.also { errors += result.errors }
            is ScriptLoadResult.Success -> {
                val jar = File(cacheDir, compiledJarName(script.text)).takeIf { it.isFile }?.readBytes()
                val compiled = jar?.let(::mainClass)?.let { it to jar }
                if (compiled == null) {
                    errors += ScriptError(script.path, null, null, "Compiled script jar missing from ${cacheDir.path}")
                }
                compiled
            }
        }

    private fun mainClass(jar: ByteArray): String? =
        JarInputStream(ByteArrayInputStream(jar)).use { it.manifest?.mainAttributes?.getValue("Main-Class") }
}

private const val ARTIFACT_TYPE = "UNKNOWN"
private const val INDEX_TYPE = "JSON"

/**
 * Script sources an Android export cannot run: TypeScript and JavaScript, which need GraalJS. Kotlin is
 * precompiled and Lua interpreted. The Android export stops with [androidUnsupportedMessage].
 */
fun androidUnsupportedScripts(paths: Collection<String>): List<String> =
    paths.filter { it.substringAfterLast('.').lowercase() in ScriptLanguage.TYPESCRIPT.extensions }.sorted()

fun androidUnsupportedMessage(scripts: List<String>): String =
    "Android games cannot run TypeScript or JavaScript scripts; rewrite them in Kotlin (.kts) or Lua (.lua): " +
        scripts.joinToString(", ")
