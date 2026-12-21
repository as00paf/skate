package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import kotlin.test.Test

/** The TypeScript host (desktop only) crashes and recovers a rider as the Kotlin and Lua scripts do. */
class ScriptGameplayFacadesTypeScriptTest {

    @Test
    fun TypeScript_CrashesAndRecovers() {
        val host = TypeScriptHost()
        try {
            GameplayFacadeScenario(host, "Crash.ts", GameplayFacadeScenario.TYPESCRIPT).run()
        } finally {
            host.close()
        }
    }
}
