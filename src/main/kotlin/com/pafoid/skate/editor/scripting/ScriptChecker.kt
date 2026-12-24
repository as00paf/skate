package com.pafoid.skate.editor.scripting

import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource

class ScriptChecker(onHostError: (Throwable) -> Unit) {
    val hosts: ScriptHostRegistry by lazy {
        ScriptHostRegistry().also {
            it.register(KotlinScriptHost())
            it.register(LuaScriptHost())
            it.registerDiscovered(onError = onHostError)
        }
    }

    fun check(source: ScriptSource): List<ScriptDiagnostic> {
        val failure = hosts.hostFor(source.path)?.reload(source) as? ScriptLoadResult.Failure
        return failure?.errors.orEmpty().map { ScriptDiagnostic.from(it, DiagnosticSource.COMPILE) }
    }
}
