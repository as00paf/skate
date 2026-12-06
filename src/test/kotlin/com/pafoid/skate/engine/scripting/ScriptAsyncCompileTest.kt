package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SCRIPT_CACHE_DIR
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.scriptPaths
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ScriptAsyncCompileTest {

    private class Recorder(val name: String, val calls: MutableList<String>) : Script {
        override fun onCreate(ctx: ScriptContext) { calls += "$name.create" }
        override fun onUpdate(ctx: ScriptContext, dt: Float) { calls += "$name.update" }
    }

    private open class FakeHost(val calls: MutableList<String>) : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")
        val loadThreads = mutableListOf<Thread>()
        val loaded = mutableListOf<String>()

        override fun load(source: ScriptSource): ScriptLoadResult {
            synchronized(this) {
                loadThreads += Thread.currentThread()
                loaded += source.text
            }
            beforeReturn()
            return ScriptLoadResult.Success(object : ScriptFactory {
                override fun instantiate() = Recorder(source.text, calls)
            })
        }

        open fun beforeReturn() {}
    }

    private class BlockingHost(calls: MutableList<String>, val release: CountDownLatch) : FakeHost(calls) {
        override fun beforeReturn() { release.await(10, TimeUnit.SECONDS) }
    }

    private class ManualExecutor : Executor {
        val jobs = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { jobs.addLast(command) }
        fun runAll() { while (jobs.isNotEmpty()) jobs.removeFirst().run() }
    }

    private fun entity(path: String): ScriptComponent {
        val go = GameObject("e")
        go.addComponent(Transform())
        return ScriptComponent(path).also { go.addComponent(it) }
    }

    private fun runtime(host: ScriptHost, executor: Executor, source: () -> String = { "a" }) = ScriptRuntime(
        ScriptHostRegistry().apply { register(host) },
        sceneRoot = { Scene() },
        readSource = { source() },
        reloadCheckInterval = 0f,
        compileExecutor = executor,
    )

    private fun drain(executor: ExecutorService) = executor.submit {}.get(10, TimeUnit.SECONDS)

    @Test
    fun ScriptAsyncCompile_UpdateDoesNotWaitForBlockingHost() {
        val calls = mutableListOf<String>()
        val release = CountDownLatch(1)
        val host = BlockingHost(calls, release)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val rt = runtime(host, executor)
            val component = entity("a.fake")

            val started = System.nanoTime()
            rt.update(listOf(component), 1f / 60f)
            rt.update(listOf(component), 1f / 60f)
            val elapsedMs = (System.nanoTime() - started) / 1_000_000

            assertTrue(elapsedMs < 2_000, "update waited ${elapsedMs}ms for the compile")
            assertTrue(calls.isEmpty())
            assertTrue(rt.isCompiling)

            release.countDown()
            drain(executor)
            rt.update(listOf(component), 1f / 60f)

            assertEquals("a.create", calls.first())
            assertFalse(rt.isCompiling)
            assertTrue(host.loadThreads.none { it === Thread.currentThread() })
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun ScriptAsyncCompile_ResultAfterStopIsDropped() {
        val calls = mutableListOf<String>()
        val executor = ManualExecutor()
        val rt = runtime(FakeHost(calls), executor)
        val component = entity("a.fake")

        rt.update(listOf(component), 1f / 60f)
        rt.stop()
        executor.runAll()
        rt.update(emptyList(), 1f / 60f)

        assertTrue(calls.isEmpty())
    }

    @Test
    fun ScriptAsyncCompile_HotReloadAppliesOnlyLatestCompile() {
        val calls = mutableListOf<String>()
        val executor = ManualExecutor()
        var text = "v1"
        val rt = runtime(FakeHost(calls), executor) { text }
        val component = entity("a.fake")

        rt.update(listOf(component), 1f / 60f)
        executor.runAll()
        rt.update(listOf(component), 1f / 60f)
        text = "v2"
        rt.update(listOf(component), 1f / 60f)
        text = "v3"
        rt.update(listOf(component), 1f / 60f)

        assertFalse("v2.create" in calls)
        assertTrue("v1.update" in calls)

        executor.runAll()
        rt.update(listOf(component), 1f / 60f)

        assertFalse("v2.create" in calls)
        assertEquals("v3.create", calls[calls.size - 2])
        assertEquals("v3.update", calls.last())
    }

    @Test
    fun ScriptAsyncCompile_PrecompileLoadsOnExecutor() {
        val host = FakeHost(mutableListOf())
        val executor = ManualExecutor()
        val rt = runtime(host, executor)

        rt.precompile(listOf("a.fake", "a.fake", "b.unknown"))

        assertTrue(host.loaded.isEmpty())
        assertTrue(rt.isCompiling)
        executor.runAll()
        assertEquals(listOf("a"), host.loaded)
        assertFalse(rt.isCompiling)
    }

    @Test
    fun ScriptAsyncCompile_ScriptPathsWalksNestedObjects() {
        val scene = Scene()
        val parent = GameObject("p").also { it.addComponent(ScriptComponent("a.kts")) }
        val child = GameObject("c").also { it.addComponent(ScriptComponent("b.kts")) }
        parent.addChild(child)
        scene.addChild(parent)
        scene.addChild(GameObject("blank").also { it.addComponent(ScriptComponent("")) })

        assertEquals(listOf("a.kts", "b.kts"), scriptPaths(scene))
    }

    @Test
    fun ScriptingSystem_PrecompileWritesProjectScriptCache() {
        val project = Files.createTempDirectory("skate-project").toFile()
        try {
            val script = File(project, "Assets/Scripts/Cached.kts").apply {
                parentFile.mkdirs()
                writeText("onCreate { ctx -> ctx.log.info(\"cached\") }")
            }
            val scene = Scene().also { it.addChild(GameObject("s").apply { addComponent(ScriptComponent(script.path)) }) }
            val system = ScriptingSystem(projectRoot = { project })

            system.precompile(scene)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(120)
            while (system.isCompiling && System.nanoTime() < deadline) Thread.sleep(20)

            assertFalse(system.isCompiling)
            val cache = File(project, SCRIPT_CACHE_DIR)
            assertTrue(cache.listFiles().orEmpty().any { it.extension == "jar" })
        } finally {
            project.deleteRecursively()
        }
    }

    @Test
    fun ScriptAsyncCompile_KotlinHostWritesDiskCache() {
        val dir = Files.createTempDirectory("skate-script-cache").toFile()
        try {
            val cache = File(dir, "scripts")
            val source = ScriptSource("cached.kts", "onCreate { }")

            assertIs<ScriptLoadResult.Success>(KotlinScriptHost(cacheDir = { cache }).load(source))
            assertTrue(cache.listFiles().orEmpty().any { it.extension == "jar" })

            val fresh = KotlinScriptHost(cacheDir = { cache })
            assertIs<ScriptLoadResult.Success>(fresh.load(source))
            assertEquals(1, fresh.diskCacheHits)
        } finally {
            dir.deleteRecursively()
        }
    }

    /** SCR-12: a cold compile that outlasts a second is announced in the console, then reported when it runs. */
    @Test
    fun SlowCompile_IsAnnouncedInTheConsole_ThenReportedWhenItRuns() {
        val calls = mutableListOf<String>()
        val executor = ManualExecutor()
        val logs = mutableListOf<String>()
        var now = 0L
        val rt = ScriptRuntime(
            ScriptHostRegistry().apply { register(FakeHost(calls)) },
            sceneRoot = { Scene() },
            logSink = { _, m -> logs += m },
            readSource = { "a" },
            compileExecutor = executor,
            clock = { now },
        )
        val component = entity("slow.fake")

        rt.update(listOf(component), 0.1f)
        now = 900_000_000L
        rt.update(listOf(component), 0.1f)
        assertEquals(emptyList(), logs, "under a second: no message")

        now = 1_500_000_000L
        rt.update(listOf(component), 0.1f)
        rt.update(listOf(component), 0.1f)
        assertEquals(listOf("[slow.fake] Compiling... the script starts when it is ready"), logs)

        now = 4_200_000_000L
        executor.runAll()
        rt.update(listOf(component), 0.1f)
        assertEquals("[slow.fake] Compiled in 4.2 s, running", logs.last())
        assertTrue("a.create" in calls)
    }

    @Test
    fun FastCompile_LogsNothing() {
        val logs = mutableListOf<String>()
        val rt = ScriptRuntime(
            ScriptHostRegistry().apply { register(FakeHost(mutableListOf())) },
            sceneRoot = { Scene() },
            logSink = { _, m -> logs += m },
            readSource = { "a" },
        )
        rt.update(listOf(entity("fast.fake")), 0.1f)
        assertEquals(emptyList(), logs)
    }
}
