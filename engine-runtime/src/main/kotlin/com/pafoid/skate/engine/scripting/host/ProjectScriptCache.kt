package com.pafoid.skate.engine.scripting.host

import java.io.File
import java.io.IOException
import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.jvm.impl.KJvmCompiledScript
import kotlin.script.experimental.jvmhost.saveToJar

/**
 * The compiled jars in the folder [dir] returns (null: none are kept), by [compiledJarName]. Once [close] returns, no
 * file of the folder is in use and none is written again, so the project can be deleted while a compile still runs.
 */
internal class ProjectScriptCache(private val dir: () -> File?) {
    private var closed = false

    @Synchronized
    fun read(name: String, configuration: ScriptCompilationConfiguration): CompiledScript? =
        jar(name)?.let { CompiledScriptJar.read(it, configuration) }

    @Synchronized
    fun store(name: String, compiled: CompiledScript) {
        val jar = jar(name) ?: return
        jar.parentFile.mkdirs()
        (compiled as? KJvmCompiledScript)?.saveToJar(jar)
    }

    /** False when the copy failed; true when there is no folder to copy to. */
    @Synchronized
    fun copyFrom(source: File, name: String): Boolean {
        val jar = jar(name) ?: return true
        return try {
            source.copyTo(jar, overwrite = true)
            true
        } catch (_: IOException) {
            false
        }
    }

    @Synchronized
    fun close() {
        closed = true
    }

    private fun jar(name: String): File? = if (closed) null else dir()?.let { File(it, name) }
}
