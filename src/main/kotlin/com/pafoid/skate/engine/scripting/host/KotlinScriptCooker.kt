package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.assets.pack.PackInput
import java.io.ByteArrayInputStream
import java.io.File
import java.util.jar.JarInputStream

/**
 * Compiles a project's `.kts` scripts at export into [PrecompiledScripts] pack entries (SCR-19): one jar per distinct
 * source plus the index. Compiles go through a [KotlinScriptHost] whose disk cache is [cacheDir] (the project's
 * script cache), so scripts the editor already compiled are not compiled again.
 */
class KotlinScriptCooker(private val cacheDir: File) {

    /** The pack entries to add, and the scripts that did not compile (the export carries on without them). */
    class Result(val inputs: List<PackInput>, val errors: List<ScriptError>)

    /** [scripts]: pack path → source bytes. Non-Kotlin paths are ignored; no Kotlin script cooks to no entries. */
    fun cook(scripts: Map<String, ByteArray>): Result {
        val kotlin = scripts.filterKeys { it.substringAfterLast('.').lowercase() in ScriptLanguage.KOTLIN.extensions }
        if (kotlin.isEmpty()) return Result(emptyList(), emptyList())
        val host = KotlinScriptHost(cacheDir = { cacheDir })
        val index = sortedMapOf<String, String>()
        val inputs = mutableListOf<PackInput>()
        val errors = mutableListOf<ScriptError>()
        try {
            kotlin.forEach { (path, bytes) ->
                val text = bytes.toString(Charsets.UTF_8)
                val key = PrecompiledScripts.keyOf(text)
                if (key in index) return@forEach
                when (val result = host.load(ScriptSource(path, text))) {
                    is ScriptLoadResult.Failure -> errors += result.errors
                    is ScriptLoadResult.Success -> {
                        val jar = File(cacheDir, compiledJarName(text)).takeIf { it.isFile }?.readBytes()
                        val className = jar?.let(::mainClass)
                        if (jar == null || className == null) {
                            errors += ScriptError(path, null, null, "Compiled script jar missing from ${cacheDir.path}")
                        } else {
                            index[key] = className
                            val artifact = PrecompiledScripts.artifactPath(key, JvmScriptLoader.extension)
                            inputs += PackInput(artifact, artifact, ARTIFACT_TYPE, jar)
                        }
                    }
                }
            }
        } finally {
            host.close()
        }
        if (index.isNotEmpty()) {
            inputs += PackInput(PrecompiledScripts.INDEX_PATH, PrecompiledScripts.INDEX_PATH, INDEX_TYPE, PrecompiledScripts.encodeIndex(index))
        }
        return Result(inputs, errors)
    }

    private fun mainClass(jar: ByteArray): String? =
        JarInputStream(ByteArrayInputStream(jar)).use { it.manifest?.mainAttributes?.getValue("Main-Class") }
}

/** Pack entry types are `FileType` names. */
private const val ARTIFACT_TYPE = "UNKNOWN"
private const val INDEX_TYPE = "JSON"

/**
 * Script sources an Android export cannot run (TLG-12 Q3): TypeScript and JavaScript, which need GraalJS. Kotlin is
 * precompiled and Lua interpreted. The Android export (AND-6, TLG slice 15) stops with [androidUnsupportedMessage].
 */
fun androidUnsupportedScripts(paths: Collection<String>): List<String> =
    paths.filter { it.substringAfterLast('.').lowercase() in ScriptLanguage.TYPESCRIPT.extensions }.sorted()

fun androidUnsupportedMessage(scripts: List<String>): String =
    "Android games cannot run TypeScript or JavaScript scripts; rewrite them in Kotlin (.kts) or Lua (.lua): " +
        scripts.joinToString(", ")
