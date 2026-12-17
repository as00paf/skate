package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.SharedScriptCache
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** The build points every test JVM at build/kts-cache, so script tests after the first fork skip the Kotlin compiler. */
class TestJvmScriptCacheTest {

    @Test
    fun TestJvm_SharedScriptCacheIsTheBuildFolder() {
        val dir = assertNotNull(SharedScriptCache.configuredDir(), "the build sets ${SharedScriptCache.PROPERTY} for test JVMs")
        assertEquals("kts-cache", dir.name)
        assertEquals("build", dir.absoluteFile.parentFile.name)
    }

    @Test
    fun DefaultHost_SecondHostLoadsFromTheBuildCache() {
        val source = ScriptSource("TestJvmScriptCache.kts", "onCreate { ctx -> ctx.log.info(\"test jvm cache\") }")
        assertIs<ScriptLoadResult.Success>(KotlinScriptHost().load(source))

        val fresh = KotlinScriptHost()
        val started = System.nanoTime()
        assertIs<ScriptLoadResult.Success>(fresh.load(source))
        val millis = (System.nanoTime() - started) / 1_000_000
        System.err.println("TestJvmScriptCacheTest: cached load took $millis ms")

        assertEquals(1, fresh.sharedCacheHits)
        assertEquals(true, SharedScriptCache.configuredDir()?.listFiles().orEmpty().any { it.extension == "jar" })
    }
}
