package org.jetbrains.kotlin.scripting.compiler.plugin

import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.SourceCode

/**
 * Android stand-in for the Kotlin compiler's interface of the same name (kotlin-scripting-compiler-embeddable, which
 * the APK leaves out). The engine's `KotlinScriptHost` builds a `JvmScriptCompiler` when it is created, and that
 * constructor names this interface and [impl.ScriptJvmCompilerIsolated]. Remove both once the engine creates its
 * compiler host only when a script needs compiling.
 */
interface ScriptCompilerProxy {
    fun compile(script: SourceCode, scriptCompilationConfiguration: ScriptCompilationConfiguration): ResultWithDiagnostics<CompiledScript>
}
