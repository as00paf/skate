package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import kotlin.test.Test

class ScriptReplayTypeScriptTest {

    @Test
    fun TypeScript_ExportsCancelsAndOpensTheReplay() =
        ReplayScriptScenario(TypeScriptHost(), "Director.ts", ReplayScriptScenario.TYPESCRIPT).run()
}
