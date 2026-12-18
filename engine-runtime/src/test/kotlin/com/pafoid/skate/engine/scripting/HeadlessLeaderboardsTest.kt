package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.net.online.FakeLeaderboardService
import com.pafoid.skate.engine.net.online.GameLeaderboards
import com.pafoid.skate.engine.net.online.LeaderboardPage
import com.pafoid.skate.engine.net.online.LeaderboardSubmit
import com.pafoid.skate.engine.net.online.Online
import com.pafoid.skate.engine.net.online.OnlineFiles
import com.pafoid.skate.engine.net.online.OnlineLeaderboards
import com.pafoid.skate.engine.net.online.OnlineOptions
import com.pafoid.skate.engine.net.online.OnlineServiceClient
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.PendingOnlineCalls
import com.pafoid.skate.engine.scripting.runtime.SceneScripts
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `ctx.leaderboards` in a headless run (`scene.run`, `skate test`), where no `PlatformSystem` pumps the
 * online client: the scripting system pumps it, and with [ScriptingSystem.waitForOnline] each answer reaches its
 * script the frame after the call, against the real client over a fake service that answers late on its own thread.
 */
class HeadlessLeaderboardsTest {
    private val logger = LoggerService()
    private val dt = 1f / 60f

    @AfterTest
    fun cleanup() = Online.shutdown()

    private val topScript = """
        function onCreate(ctx)
          ctx.leaderboards.top("laps", 3, function(page)
            local rows = {}
            for i, e in ipairs(page.entries) do rows[i] = e.rank .. ":" .. e.name .. ":" .. e.score end
            ctx.log.info("top " .. tostring(page.online) .. " " .. table.concat(rows, ","))
          end)
        end
    """.trimIndent()

    /** The fake service with three rivals on `laps`, answering each request after [latencyMs] (real time). */
    private fun service(latencyMs: Long) = FakeLeaderboardService(System::currentTimeMillis).apply {
        this.latencyMs = latencyMs
        seed("laps", "Ada", 41_250)
        seed("laps", "Bjorn", 47_800)
        seed("laps", "Chloe", 58_020)
    }

    /** Starts the run's [Online] leaderboards over [service], as a run does from the project's Online settings. */
    private fun startOnline(service: FakeLeaderboardService) {
        val settings = OnlineSettings("http://localhost:8765", service.gameId, listOf(FakeLeaderboardService.LAPS))
        Online.startWith(settings, null, NoOpPlatformServices()) { s, _ ->
            val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "test-online").apply { isDaemon = true } }
            val dispatcher = executor.asCoroutineDispatcher()
            val client = OnlineServiceClient(service.http, service.gameId)
            OnlineLeaderboards(s, client, OnlineFiles.of(null), dispatcher, OnlineOptions(), dispatcher::close)
        }
    }

    private fun runner(source: String, services: ScriptServices = ScriptServices()): Pair<Scene, SceneScripts> {
        val path = "Assets/Scripts/Board.lua"
        val scene = Scene("title")
        scene.addChild(GameObject("Board").addComponent(Transform()).addComponent(ScriptComponent(path)))
        val runner = SceneScripts(
            scene,
            readBytes = { if (it == path) source.toByteArray() else null },
            logger = logger,
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
            services = services,
        )
        return scene to runner
    }

    private fun said() = logger.logs.map { it.message.substringAfter("] ") }.filter { it.startsWith("top") }

    @Test
    fun WaitForOnline_TheTopListReachesTheScriptTheFrameAfterTheCall() {
        startOnline(service(latencyMs = 60))
        val (scene, runner) = runner(topScript)
        runner.waitForOnline = true
        scene.start()

        runner.update(dt)
        assertEquals(emptyList(), said(), "frame 1 makes the call")
        runner.update(dt)
        runner.close()

        assertEquals(listOf("top true 1:Ada:41250,2:Bjorn:47800,3:Chloe:58020"), said())
        assertEquals(emptyList(), runner.errors)
    }

    @Test
    fun WithoutWaiting_TheScriptingSystemStillPumpsTheAnswer_NoPlatformSystemNeeded() {
        startOnline(service(latencyMs = 0))
        val (scene, runner) = runner(topScript)
        scene.start()

        val deadline = System.nanoTime() + 5_000_000_000L
        while (said().isEmpty() && System.nanoTime() < deadline) {
            runner.update(dt)
            Thread.sleep(5)
        }
        runner.close()

        assertEquals(listOf("top true 1:Ada:41250,2:Bjorn:47800,3:Chloe:58020"), said())
    }

    /** Keeps every call and never answers: a client that lost its service and its fallback. */
    private class Silent : GameLeaderboards {
        var pumps = 0
        override val isOnline = false
        override val name = "Me"
        override fun setName(name: String, onDone: (Boolean) -> Unit) = Unit
        override fun submit(board: String, score: Long, details: List<Int>, onDone: (LeaderboardSubmit) -> Unit) = Unit
        override fun top(board: String, count: Int, onResult: (LeaderboardPage) -> Unit) = Unit
        override fun aroundMe(board: String, range: Int, onResult: (LeaderboardPage) -> Unit) = Unit
        override fun pump() {
            pumps++
        }
    }

    @Test
    fun WaitForOnline_GivesUpOnUnansweredCallsAfterItsLimit_WarnsOnce_AndStopsWaiting() {
        val silent = Silent()
        val path = "Assets/Scripts/Board.lua"
        val scene = Scene("title")
        scene.addChild(GameObject("Board").addComponent(Transform()).addComponent(ScriptComponent(path)))
        val system = ScriptingSystem(
            logger, EventSystem(), ScriptServices(leaderboards = { silent }),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) topScript.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
        )
        system.waitForOnline = true
        system.onlineWaitMillis = 30
        system.init(scene)
        scene.start()

        system.update(dt)
        system.update(dt)
        val pumpsAfterGivingUp = silent.pumps
        system.update(dt)
        system.destroy()

        val warnings = logger.logs.filter { it.level == LoggerService.LogLevel.WARN }.map { it.message }
        assertEquals(1, warnings.count { "unanswered" in it }, "warned once: $warnings")
        assertTrue(pumpsAfterGivingUp > 1, "it pumped while waiting")
        assertEquals(pumpsAfterGivingUp, silent.pumps, "a forgotten call is no longer waited for nor pumped")
    }

    @Test
    fun NoCall_TheOnlineClientIsNeverAskedFor() {
        var asked = 0
        val (scene, runner) = runner(
            "function onUpdate(ctx, dt) end",
            ScriptServices(leaderboards = { asked++; Silent() }),
        )
        runner.waitForOnline = true
        scene.start()
        repeat(3) { runner.update(dt) }
        runner.close()

        assertEquals(0, asked, "no call, no client: a run without leaderboards starts no online thread")
    }

    @Test
    fun PendingOnlineCalls_CountsEachAnswerOnce_AndIgnoresAnswersOfForgottenCalls() {
        val calls = PendingOnlineCalls()
        val first = calls.begin()
        val second = calls.begin()
        assertEquals(2, calls.count)

        first()
        first()
        assertEquals(1, calls.count, "a second answer of the same call does not count")

        calls.forget()
        assertEquals(0, calls.count)
        val third = calls.begin()
        second()
        assertEquals(1, calls.count, "the forgotten call's late answer leaves the new one waiting")
        third()
        assertEquals(0, calls.count)
    }
}
