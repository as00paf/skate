package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.host.LazyScriptHost
import com.pafoid.skate.engine.scripting.host.PrecompiledKotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** A platform replaces a language's host (Android: dex scripts, no compiler); the compiler host is built only when used. */
class ScriptHostRegistrationTest {

    private class FakeHost(override val fileExtensions: Set<String> = setOf("kts")) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        var loads = 0
        var closed = false
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Failure(emptyList()).also { loads++ }
        override fun close() {
            closed = true
        }
    }

    @Test
    fun LazyScriptHost_BuildsItsHostOnFirstLoadOnly() {
        var built = 0
        val inner = FakeHost()
        val lazy = LazyScriptHost(ScriptLanguage.KOTLIN) { built++; inner }
        assertEquals(0, built)
        assertEquals(setOf("kts"), lazy.fileExtensions)

        lazy.load(ScriptSource("a.kts", ""))
        lazy.reload(ScriptSource("a.kts", ""))
        assertEquals(1, built)
        assertEquals(2, inner.loads, "load, then reload (which loads)")
        lazy.close()
        assertTrue(inner.closed)
    }

    @Test
    fun LazyScriptHost_ClosedUnused_BuildsNothing() {
        var built = 0
        LazyScriptHost(ScriptLanguage.KOTLIN) { built++; FakeHost() }.close()
        assertEquals(0, built)
    }

    @Test
    fun Register_ReturnsOnlyTheHostsLeftWithNoExtension() {
        val registry = ScriptHostRegistry()
        val both = FakeHost(setOf("ts", "js"))
        val kotlin = FakeHost()
        registry.register(both)
        registry.register(kotlin)

        assertEquals(emptyList(), registry.register(FakeHost(setOf("js"))), "ts still uses the first host")
        val replacement = FakeHost()
        assertEquals(listOf<ScriptHost>(kotlin), registry.register(replacement))
        assertSame(replacement, registry.hostFor("Scripts/A.KTS"))
        assertSame(both, registry.hostFor("b.ts"))
    }

    @Test
    fun ScriptingSystem_RegisterHost_ReplacesTheHostAndClosesTheOldOne() {
        val old = FakeHost()
        val scripting = ScriptingSystem(hosts = ScriptHostRegistry().apply { register(old) })
        val platform = FakeHost()

        scripting.registerHost(platform)

        assertSame(platform, scripting.hostFor("Assets/Scripts/Player.kts"))
        assertTrue(old.closed)
        assertFalse(platform.closed)
    }

    @Test
    fun ScriptingSystem_Destroy_ClosesTheHostsItBuilt() {
        val scripting = ScriptingSystem()
        val platform = FakeHost()
        scripting.registerHost(platform)

        scripting.destroy()

        assertTrue(platform.closed)
    }

    @Test
    fun ScriptingSystem_Destroy_LeavesTheCallersHostsOpen() {
        val host = FakeHost()
        val scripting = ScriptingSystem(hosts = ScriptHostRegistry().apply { register(host) })

        scripting.destroy()

        assertFalse(host.closed)
    }

    @Test
    fun Registry_CloseAll_ClosesEachHostOnce() {
        var closes = 0
        val both = object : ScriptHost {
            override val language = ScriptLanguage.KOTLIN
            override val fileExtensions = setOf("kts", "ts")
            override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Failure(emptyList())
            override fun close() {
                closes++
            }
        }
        val registry = ScriptHostRegistry().apply { register(both) }

        registry.closeAll()

        assertEquals(1, closes)
    }

    @Test
    fun ScriptingSystem_KotlinHost_IsThePrecompiledOne() {
        assertIs<PrecompiledKotlinScriptHost>(ScriptingSystem().hostFor("a.kts"))
    }
}
