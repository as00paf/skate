package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.net.online.BoardEntry
import com.pafoid.skate.engine.net.online.GameLeaderboards
import com.pafoid.skate.engine.net.online.LeaderboardPage
import com.pafoid.skate.engine.net.online.LeaderboardSubmit
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.testing.orFail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `ctx.leaderboards` in Kotlin, Lua and TypeScript over a fake engine client whose answers arrive on [pump]. */
class ScriptLeaderboardsTest {
    /** Answers like the engine: queued, delivered on [pump]. Online, with three players on `run`. */
    private class FakeLeaderboards : GameLeaderboards {
        val calls = mutableListOf<String>()
        private val inbox = mutableListOf<() -> Unit>()
        private val board = listOf(
            BoardEntry(1, "Ada", 41_000, listOf(20_000), isMe = false),
            BoardEntry(2, "Me", 42_500, listOf(21_000, 42_500), isMe = true),
            BoardEntry(3, "Bob", 50_000, emptyList(), isMe = false),
        )
        override var isOnline = true
        override var name = "Me"

        override fun setName(name: String, onDone: (Boolean) -> Unit) {
            calls += "setName $name"
            val ok = name.isNotBlank()
            if (ok) this.name = name
            inbox += { onDone(ok) }
        }

        override fun submit(board: String, score: Long, details: List<Int>, onDone: (LeaderboardSubmit) -> Unit) {
            calls += "submit $board $score $details"
            val ok = board == "run"
            inbox += { onDone(LeaderboardSubmit(ok, isOnline, if (ok) 2 else 0, ok)) }
        }

        override fun top(board: String, count: Int, onResult: (LeaderboardPage) -> Unit) {
            calls += "top $board $count"
            inbox += { onResult(LeaderboardPage(isOnline, this.board.take(count))) }
        }

        override fun aroundMe(board: String, range: Int, onResult: (LeaderboardPage) -> Unit) {
            calls += "around $board $range"
            inbox += { onResult(LeaderboardPage(isOnline, this.board)) }
        }

        override fun pump() {
            val due = inbox.toList()
            inbox.clear()
            due.forEach { it() }
        }
    }

    private class FakeHost(val script: () -> Script) : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script()
        })
    }

    private class Run(host: ScriptHost, source: String, path: String) {
        val leaderboards = FakeLeaderboards()
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<Pair<LogLevel, String>>()
        val component = ScriptComponent(path).also {
            Scene("Run").addChild(GameObject("Racer").addComponent(Transform()).addComponent(it))
        }
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            services = ScriptServices(leaderboards = { leaderboards }),
            sceneRoot = { component.gameObject.orFail().parent.orFail() },
            onError = { errors += it },
            logSink = { level, m -> logs += level to m },
            readSource = { source },
        )

        /** A frame: the engine's pump (PlatformSystem) runs before the scripts. */
        fun tick() {
            leaderboards.pump()
            runtime.update(listOf(component), 0.1f)
        }

        fun said() = logs.filter { it.first == LogLevel.INFO }.map { it.second.substringAfter("] ") }
    }

    @Test
    fun KotlinApi_SubmitsThenReadsTopAndAroundMe() {
        val said = mutableListOf<String>()
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) {
                val lb = ctx.leaderboards
                said += "${lb.isOnline} ${lb.name}"
                lb.submit("run", 42_500, listOf(21_000, 42_500)) { r ->
                    said += "submit ${r.ok} ${r.online} ${r.rank} ${r.improved}"
                }
                lb.submit("nope", 1) { r -> said += "refused ${r.ok}" }
                lb.top("run", 2) { page ->
                    said += "top ${page.online} " + page.entries.joinToString { "${it.rank}:${it.name}:${it.score}" }
                }
                lb.aroundMe("run") { page -> said += "me " + page.entries.single { it.isMe }.details }
                lb.setName("Zed") { ok -> said += "named $ok ${lb.name}" }
            }
        }
        val run = Run(FakeHost { script }, "src", "racer.fake")

        run.tick()
        assertEquals(listOf("true Me"), said, "answers wait for the engine's pump")
        run.tick()

        assertEquals(emptyList(), run.errors)
        assertEquals(
            listOf(
                "true Me", "submit true true 2 true", "refused false", "top true 1:Ada:41000, 2:Me:42500",
                "me [21000, 42500]", "named true Zed",
            ),
            said,
        )
        assertEquals(
            listOf("submit run 42500 [21000, 42500]", "submit nope 1 []", "top run 2", "around run 4", "setName Zed"),
            run.leaderboards.calls,
        )
    }

    @Test
    fun Callback_OfADestroyedScript_IsDropped() {
        var answered = false
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) = ctx.leaderboards.top("run") { answered = true }
        }
        val run = Run(FakeHost { script }, "src", "racer.fake")

        run.tick()
        run.runtime.update(emptyList(), 0.1f)
        run.leaderboards.pump()

        assertEquals(false, answered)
        assertEquals(emptyList(), run.errors)
    }

    @Test
    fun Callback_ThatThrows_FailsTheScriptWithItsFile_AndTheGameGoesOn() {
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) = ctx.leaderboards.top("run") { error("bad page") }
        }
        val run = Run(FakeHost { script }, "src", "racer.fake")

        run.tick()
        run.tick()

        assertEquals(listOf("bad page"), run.errors.map { it.message })
        assertEquals("racer.fake", run.errors.single().path)
    }

    @Test
    fun LuaScript_SubmitsThenReadsTopAndAroundMe_WithOptionalArgumentsLeftOut() {
        val source = """
            function onCreate(ctx)
              local lb = ctx.leaderboards
              ctx.log.info("start " .. tostring(lb.isOnline) .. " " .. lb.name)
              lb.submit("run", 42500, {21000, 42500}, function(r)
                ctx.log.info("submit " .. tostring(r.ok) .. " " .. tostring(r.online) .. " " .. r.rank .. " " .. tostring(r.improved))
              end)
              lb.submit("run", 43000, function(r) ctx.log.info("plain " .. tostring(r.ok)) end)
              lb.top("run", 2, function(page)
                local names = {}
                for i, e in ipairs(page.entries) do names[i] = e.rank .. ":" .. e.name .. ":" .. e.score end
                ctx.log.info("top " .. tostring(page.online) .. " " .. table.concat(names, ","))
              end)
              lb.aroundMe("run", function(page)
                for _, e in ipairs(page.entries) do
                  if e.isMe then ctx.log.info("me " .. table.concat(e.details, ",")) end
                end
              end)
              lb.setName("Zed", function(ok) ctx.log.info("named " .. tostring(ok) .. " " .. lb.name) end)
            end
        """.trimIndent()
        val run = Run(LuaScriptHost(), source, "racer.lua")

        run.tick()
        run.tick()

        assertEquals(emptyList(), run.errors)
        assertEquals(
            listOf(
                "start true Me", "submit true true 2 true", "plain true", "top true 1:Ada:41000,2:Me:42500",
                "me 21000,42500", "named true Zed",
            ),
            run.said(),
        )
        assertEquals(
            SCRIPT_CALLS,
            run.leaderboards.calls,
        )
    }

    @Test
    fun LuaCallback_Error_IsReportedWithTheScriptsFileAndLine() {
        val source = """
            function onCreate(ctx)
              ctx.leaderboards.top("run", function(page)
                error("no rows")
              end)
            end
        """.trimIndent()
        val run = Run(LuaScriptHost(), source, "racer.lua")

        run.tick()
        run.tick()

        val error = run.errors.single()
        assertTrue("no rows" in error.message, error.message)
        assertTrue("racer.lua" in error.toString(), error.toString())
    }

    @Test
    fun TypeScript_SubmitsThenReadsTopAndAroundMe_WithOptionalArgumentsLeftOut() {
        val source = """
            export function onCreate(ctx: any) {
              const lb = ctx.leaderboards;
              ctx.log.info("start " + lb.isOnline + " " + lb.name);
              lb.submit("run", 42500, [21000, 42500], (r: any) =>
                ctx.log.info("submit " + r.ok + " " + r.online + " " + r.rank + " " + r.improved));
              lb.submit("run", 43000.4, (r: any) => ctx.log.info("plain " + r.ok));
              lb.top("run", 2, (page: any) => ctx.log.info("top " + page.online + " " +
                page.entries.map((e: any) => e.rank + ":" + e.name + ":" + e.score).join(",")));
              lb.aroundMe("run", (page: any) =>
                ctx.log.info("me " + page.entries.filter((e: any) => e.isMe)[0].details.join(",")));
              lb.setName("Zed", (ok: boolean) => ctx.log.info("named " + ok + " " + lb.name));
            }
        """.trimIndent()
        val host = TypeScriptHost()
        try {
            val run = Run(host, source, "racer.ts")

            run.tick()
            run.tick()

            assertEquals(emptyList(), run.errors)
            assertEquals(
                listOf(
                    "start true Me", "submit true true 2 true", "plain true", "top true 1:Ada:41000,2:Me:42500",
                    "me 21000,42500", "named true Zed",
                ),
                run.said(),
            )
            assertEquals(
                SCRIPT_CALLS,
                run.leaderboards.calls,
            )
        } finally {
            host.close()
        }
    }

    private companion object {
        /** What the Lua and TypeScript scripts ask the engine. */
        val SCRIPT_CALLS =
            listOf("submit run 42500 [21000, 42500]", "submit run 43000 []", "top run 2", "around run 4", "setName Zed")
    }
}
