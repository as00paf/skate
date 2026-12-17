package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.SharedScriptCache
import com.pafoid.skate.engine.scripting.host.compiledJarName
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedScriptCacheTest {

    private val dir: File = Files.createTempDirectory("skate-shared-kts").toFile()
    private val shared = File(dir, "shared")
    private val source = ScriptSource("shared.kts", "onCreate { ctx -> ctx.log.info(\"shared \" + Vector3f(1f)) }")

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun jars(folder: File) = folder.listFiles { f -> f.extension == "jar" }.orEmpty().toList()

    @Test
    fun SharedScriptCache_FreshHostLoadsTheJarAnotherHostCompiled() {
        val first = KotlinScriptHost(sharedCacheDir = shared)
        assertIs<ScriptLoadResult.Success>(first.load(source))
        assertEquals(0, first.sharedCacheHits)
        assertEquals(1, jars(shared).size)

        val fresh = KotlinScriptHost(sharedCacheDir = shared)
        val loaded = assertIs<ScriptLoadResult.Success>(fresh.load(source))

        assertEquals(1, fresh.sharedCacheHits)
        assertNotNull(loaded.factory.instantiate())
        assertTrue(shared.listFiles().orEmpty().none { it.extension == "tmp" })
    }

    @Test
    fun SharedScriptCache_SharedHitAlsoLeavesTheJarInTheProjectCacheForExport() {
        assertIs<ScriptLoadResult.Success>(KotlinScriptHost(sharedCacheDir = shared).load(source))
        val project = File(dir, "project-cache")

        val host = KotlinScriptHost(cacheDir = { project }, sharedCacheDir = shared)
        assertIs<ScriptLoadResult.Success>(host.load(source))

        assertEquals(1, host.sharedCacheHits)
        assertTrue(File(project, compiledJarName(source.text)).isFile)
    }

    @Test
    fun SharedScriptCache_UnreadableJarIsCompiledAgain() {
        assertIs<ScriptLoadResult.Success>(KotlinScriptHost(sharedCacheDir = shared).load(source))
        jars(shared).single().writeText("not a jar")

        val fresh = KotlinScriptHost(sharedCacheDir = shared)
        val loaded = assertIs<ScriptLoadResult.Success>(fresh.load(source))

        assertEquals(0, fresh.sharedCacheHits)
        assertNotNull(loaded.factory.instantiate())
    }

    @Test
    fun SharedScriptCache_KeyDependsOnTheFingerprint() {
        val a = SharedScriptCache(shared, "api-a")
        val b = SharedScriptCache(shared, "api-b")

        assertNotEquals(a.jarFor(source.text), b.jarFor(source.text))
        assertNull(b.get(source.text))
    }

    @Test
    fun SharedScriptCache_FingerprintIsComputedFromTheScriptApiClasses() {
        assertNotNull(SharedScriptCache.create(shared, "options"))
    }

    @Test
    fun SharedScriptCache_NoFolderMeansNoSharedJars() {
        val host = KotlinScriptHost(sharedCacheDir = null)
        assertIs<ScriptLoadResult.Success>(host.load(source))

        assertEquals(0, host.sharedCacheHits)
        assertTrue(!shared.exists())
    }
}
