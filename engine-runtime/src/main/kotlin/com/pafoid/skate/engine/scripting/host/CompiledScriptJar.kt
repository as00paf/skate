package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.SkateScript
import java.io.ByteArrayInputStream
import java.io.File
import java.util.jar.JarInputStream
import kotlin.reflect.KClass
import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptEvaluationConfiguration
import kotlin.script.experimental.api.asSuccess
import kotlin.script.experimental.jvm.baseClassLoader
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvmhost.loadScriptFromJar

/**
 * A compiled script read back from a cache folder, run from memory: the class loader of Kotlin's own
 * [loadScriptFromJar] keeps the jar open, and Windows then refuses to delete the project.
 */
internal class CompiledScriptJar private constructor(
    private val jar: ByteArray,
    private val className: String,
    override val compilationConfiguration: ScriptCompilationConfiguration,
) : CompiledScript {
    private var type: Class<*>? = null

    override suspend fun getClass(
        scriptEvaluationConfiguration: ScriptEvaluationConfiguration?,
    ): ResultWithDiagnostics<KClass<*>> {
        val loaded = type ?: load(scriptEvaluationConfiguration).also { type = it }
        return loaded.kotlin.asSuccess()
    }

    private fun load(configuration: ScriptEvaluationConfiguration?): Class<*> {
        val parent = configuration?.get(ScriptEvaluationConfiguration.jvm.baseClassLoader)
            ?: SkateScript::class.java.classLoader
        return JarBytesClassLoader(jar, parent).loadClass(className)
    }

    companion object {
        /** Null when [file] is missing, unreadable, or compiled against libraries that are gone. */
        fun read(file: File, configuration: ScriptCompilationConfiguration): CompiledScript? = try {
            if (file.isFile && file.loadScriptFromJar() != null) {
                val jar = file.readBytes()
                mainClassOf(jar)?.let { CompiledScriptJar(jar, it, configuration) }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }

        fun mainClassOf(jar: ByteArray): String? =
            JarInputStream(ByteArrayInputStream(jar)).use { it.manifest?.mainAttributes?.getValue("Main-Class") }
    }
}
