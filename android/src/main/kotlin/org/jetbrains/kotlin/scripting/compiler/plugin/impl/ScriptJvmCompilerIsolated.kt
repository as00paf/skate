package org.jetbrains.kotlin.scripting.compiler.plugin.impl

import org.jetbrains.kotlin.scripting.compiler.plugin.ScriptCompilerProxy
import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.api.SourceCode
import kotlin.script.experimental.host.ScriptingHostConfiguration

/** Android stand-in (see [ScriptCompilerProxy]): there is no Kotlin compiler on the phone, so compiling fails. */
class ScriptJvmCompilerIsolated(val hostConfiguration: ScriptingHostConfiguration) : ScriptCompilerProxy {
    override fun compile(
        script: SourceCode,
        scriptCompilationConfiguration: ScriptCompilationConfiguration,
    ): ResultWithDiagnostics<CompiledScript> = ResultWithDiagnostics.Failure(
        ScriptDiagnostic(ScriptDiagnostic.unspecifiedError, "Kotlin scripts cannot be compiled on Android; the export precompiles them"),
    )
}
