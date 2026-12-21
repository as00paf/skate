package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.net.online.Online
import com.pafoid.skate.templates.EmptyTemplate
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.net.InetSocketAddress
import java.util.Collections
import kotlin.io.path.createTempDirectory

/**
 * `ctx.leaderboards` in `scene.run`: the run starts the online client from the project's Online
 * settings, but its service is only ever the test service the session names ([HeadlessOnline], `SKATE_ONLINE_URL`),
 * never the project's own URL. Both services here are local fakes.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SceneRunOnlineTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-scene-run-online").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    /** The test service: three rivals on `laps`. */
    private val fake = FakeService("Ada" to 41_250, "Bjorn" to 47_800, "Chloe" to 58_020)

    /** Stands for the live service the project names: a run must never call it. */
    private val live = FakeService()

    private val topScript = """
        function onCreate(ctx)
          ctx.leaderboards.top("laps", 3, function(page)
            local rows = {}
            for i, e in ipairs(page.entries) do rows[i] = e.rank .. ":" .. e.name .. ":" .. e.score end
            ctx.log.info("top " .. tostring(page.online) .. " " .. table.concat(rows, ","))
          end)
        end
    """.trimIndent()

    @AfterEach
    fun resetOnline() {
        session.online = HeadlessOnline("")
    }

    @AfterAll
    fun cleanup() {
        session.close()
        Online.shutdown()
        fake.close()
        live.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun ensureProject() {
        if (session.projects.hasProject()) return
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "Runner")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
        val online = """{"settings":{"serviceUrl":"${live.url}","gameId":"runner","leaderboards":[{"id":"laps",
            |"order":"ascending","minScore":1000,"maxScore":600000,"display":"timeMs"}]}}""".trimMargin()
        val set = ProjectSettingsOps.setOnlineSettings.invoke(session, Json.parseToJsonElement(online).jsonObject)
        assertTrue(set is OpResult.Ok, "$set")
        session.save() // the run opens the project file
    }

    /** Runs the default scene with a `Board` entity running [source]; returns what its scripts logged. */
    private fun runWithScript(source: String, frames: Int = 4): List<String> {
        ensureProject()
        val path = "Assets/Scripts/Board.lua"
        File(File(session.project.projectPath).parentFile, path).apply { parentFile.mkdirs() }.writeText(source)
        val scene = session.scenes.single()
        val holder = GameObject("Board").addComponent(Transform()).addComponent(ScriptComponent(path))
        scene.addChild(holder)
        val logged = session.engine.logger.logs.size
        try {
            val result = QueryOps.sceneRun.invoke(session, buildJsonObject { put("frames", frames) })
            assertTrue(result is OpResult.Ok, "$result")
        } finally {
            scene.removeChild(holder)
        }
        return session.engine.logger.logs.drop(logged).map { it.message }
    }

    @Test
    fun SceneRun_TheTestServicesTopListReachesTheScriptCallback_AndTheProjectsServiceIsNeverCalled() {
        session.online = HeadlessOnline(fake.url)

        val said = runWithScript(topScript).filter { "top " in it }

        assertEquals(1, said.size, "$said")
        assertTrue(
            "top true 1:Ada:41250,2:Bjorn:47800,3:Chloe:58020" in said.single(),
            "${said.single()}; requests ${fake.requests}",
        )
        assertTrue(fake.requests.any { it == "GET /games/runner/boards/laps/top?count=3" }, "${fake.requests}")
        assertEquals(emptyList<String>(), live.requests.toList(), "the project's own service is never called")
    }

    @Test
    fun SceneRun_WithoutATestService_TheLocalBoardAnswers_InTheRunsOwnFolder() {
        session.online = HeadlessOnline("")
        val script = """
            function onCreate(ctx)
              ctx.leaderboards.submit("laps", 5000, function(r)
                ctx.leaderboards.top("laps", 3, function(page)
                  local rows = {}
                  for i, e in ipairs(page.entries) do rows[i] = e.rank .. ":" .. e.score end
                  ctx.log.info("top " .. tostring(page.online) .. " " .. table.concat(rows, ","))
                end)
              end)
            end
        """.trimIndent()

        val said = runWithScript(script, frames = 5).filter { "top " in it }

        assertEquals(1, said.size, "$said")
        assertTrue("top false 1:5000" in said.single(), said.single())
        assertEquals(emptyList<String>(), live.requests.toList(), "the project's own service is never called")
    }

    /** A local stand-in for the install, board list and top routes of the online service. */
    private class FakeService(vararg rivals: Pair<String, Int>) : AutoCloseable {
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requests: MutableList<String> = Collections.synchronizedList(ArrayList())
        val url get() = "http://127.0.0.1:${server.address.port}"

        init {
            server.createContext("/") { exchange ->
                val path = exchange.requestURI.toString().removePrefix("/v1") // the client's API version
                requests += "${exchange.requestMethod} $path"
                val (status, body) = when {
                    exchange.requestMethod == "POST" && path == "/installs" ->
                        201 to """{"installId":"install-1","token":"token-1","name":"Tester"}"""
                    path == "/games/runner/boards" -> 200 to """{"boards":[{"id":"laps","order":"ascending",""" +
                        """"minScore":1000,"maxScore":600000,"display":"timeMs"}]}"""
                    path.startsWith("/games/runner/boards/laps/top") -> 200 to rivals.withIndex().joinToString(
                        ",", """{"entries":[""", "]}",
                    ) { (i, r) ->
                        """{"rank":${i + 1},"name":"${r.first}","score":${r.second},"details":[],"isMe":false}"""
                    }
                    else -> 404 to """{"error":"No route."}"""
                }
                val bytes = body.toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(status, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            server.start()
        }

        override fun close() = server.stop(0)
    }
}
