package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.headlessEditorSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScenarioCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-scenarios").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun skate(vararg args: String): Int = runner.call(CliArguments.parse(args.toList()).operationCall()!!)

    private fun op(id: String, vararg args: Pair<String, Any>): String = buildJsonObject {
        put("op", id)
        put("args", buildJsonObject { args.forEach { (k, v) -> put(k, v as? JsonElement ?: JsonPrimitive("$v")) } })
    }.toString()

    private fun ballProject(): File {
        val project = TestProjects.create("Scenarios", dir)
        val scene = headlessEditorSession(project).let { s -> try { s.scenes.first().name } finally { s.close() } }
        val batch = File(dir, "ball.jsonl").apply {
            writeText(
                listOf(
                    op(
                        "entity.createPrimitive", "scene" to scene, "type" to "CUBE", "name" to "Ground",
                        "halfExtents" to "10,0.5,10",
                    ),
                    op(
                        "entity.createPrimitive", "scene" to scene, "type" to "SPHERE", "name" to "Ball",
                        "halfExtents" to "0.5,0.5,0.5", "body" to "DYNAMIC",
                    ),
                    op("entity.transform", "scene" to scene, "entity" to "Ball", "position" to "0,6,0"),
                ).joinToString("\n"),
            )
        }
        assertEquals(0, runner.batch(project.path, batch, dryRun = false), err.joinToString())
        out.clear()
        return project
    }

    private fun scenario(project: File, name: String, text: String) =
        File(project.parentFile, "Scenarios/$name.scenario.json").apply {
            parentFile.mkdirs()
            writeText(text.trimIndent())
        }

    @Test
    fun Test_PassingScenario_ExitsZero_AndAFailingOne_NamesItsLine() {
        val project = ballProject()
        scenario(
            project, "lands",
            """
            {
              "frames": 180,
              "expect": {
                "positions": { "Ball": { "min": [-1, 1.6, -1], "max": [1, 2.2, 1] } }
              }
            }
            """,
        )
        scenario(project, "windowed", """{"seconds": 2, "expect": {"fpsLow1": 30}}""")
        assertEquals(0, skate("test", project.path), err.joinToString())
        val report = Json.parseToJsonElement(out.single()).jsonObject
        assertEquals(1, report.getValue("passed").jsonPrimitive.int)
        assertEquals(1, report.getValue("skipped").jsonPrimitive.int, "windowed scenarios need --windowed")

        scenario(
            project, "floats",
            """
            {
              "frames": 180,
              "expect": {
                "positions": {
                  "Ball": { "min": [null, 5, null] }
                }
              }
            }
            """,
        )
        out.clear()
        assertEquals(1, skate("test", project.path, "Scenarios/floats.scenario.json"))
        val failed = Json.parseToJsonElement(out.single()).jsonObject
        assertEquals(1, failed.getValue("failed").jsonPrimitive.int)
        assertEquals(1, failed.getValue("scenarios").jsonArray.size, "only the named scenario ran")
        val prefix = "Scenarios/floats.scenario.json:5: positions.Ball:"
        val named = err.map { it.trim() }.any { it.startsWith(prefix) && it.endsWith("on y") }
        assertTrue(named, err.joinToString("\n"))
    }

    @Test
    fun Test_ScriptPassLine_AndErrorLog() {
        val project = TestProjects.create("ScenarioScripts", dir)
        val scene = headlessEditorSession(project).let { s -> try { s.scenes.first().name } finally { s.close() } }
        val script = "function onUpdate(ctx, dt)\n  ctx.log.info('TEST Check: PASS')\n" +
            "  ctx.log.error('TEST Check: broken')\nend"
        File(project.parentFile, "Assets/Scripts/Check.lua").apply { parentFile.mkdirs() }.writeText(script)
        val batch = File(dir, "script.jsonl").apply {
            writeText(
                listOf(
                    """{"op": "entity.create", "args": {"scene": "$scene", "name": "Checker"}}""",
                    op("component.add", "scene" to scene, "entity" to "Checker", "type" to "ScriptComponent"),
                    op(
                        "component.set", "scene" to scene, "entity" to "Checker", "component" to "ScriptComponent",
                        "fields" to buildJsonObject { put("path", "Assets/Scripts/Check.lua") },
                    ),
                ).joinToString("\n"),
            )
        }
        assertEquals(0, runner.batch(project.path, batch, dryRun = false), err.joinToString())
        scenario(project, "script", "{\n  \"frames\": 3,\n  \"expect\": {\n    \"pass\": [\"TEST Check\"]\n  }\n}")
        out.clear()
        err.clear()
        assertEquals(1, skate("test", project.path), "the ERROR log fails noErrors")
        val report = Json.parseToJsonElement(out.single()).jsonObject
        val scenario = report.getValue("scenarios").jsonArray.single().jsonObject
        val checks = scenario.getValue("checks").jsonArray.map { it.jsonObject }
            .associate { it.getValue("expect").jsonPrimitive.content to it.getValue("status").jsonPrimitive.content }
        assertEquals(mapOf("noErrors" to "fail", "pass[0]" to "pass"), checks)
        val named = err.any { it.trim().startsWith("Scenarios/script.scenario.json:3: noErrors:") && "broken" in it }
        assertTrue(named, err.joinToString("\n"))
    }

    @Test
    fun Test_TwoClients_PassesTheSample_AndNamesThePeersThatMissALine() {
        val project = TestProjects.create("OnlineScenario", dir)
        val scene = headlessEditorSession(project).let { s -> try { s.scenes.first().name } finally { s.close() } }
        val script = """
            local logged = false
            function onUpdate(ctx, dt)
              local net = ctx.net
              if not net.isOnline then return end
              if net.isHost and #net.players == 3 then net.shared.phase = 'race' end
              if not logged and net.shared.phase == 'race' then
                logged = true
                ctx.log.info('TEST Lobby: PASS')
                if net.isHost then ctx.log.info('TEST HostOnly: PASS') end
              end
            end
        """.trimIndent()
        File(project.parentFile, "Assets/Scripts/LobbyTest.lua").apply { parentFile.mkdirs() }.writeText(script)
        val batch = File(dir, "online.jsonl").apply {
            writeText(
                listOf(
                    op("entity.create", "scene" to scene, "name" to "LobbyTest"),
                    op("component.add", "scene" to scene, "entity" to "LobbyTest", "type" to "ScriptComponent"),
                    op(
                        "component.set", "scene" to scene, "entity" to "LobbyTest", "component" to "ScriptComponent",
                        "fields" to buildJsonObject { put("path", "Assets/Scripts/LobbyTest.lua") },
                    ),
                ).joinToString("\n"),
            )
        }
        assertEquals(0, runner.batch(project.path, batch, dryRun = false), err.joinToString())
        fun lobby(name: String, line: String) = scenario(
            project, name,
            """
            {
              "clients": 2,
              "latencyMs": 40,
              "loss": 0.02,
              "frames": 240,
              "expect": {
                "passEveryPeer": ["$line"]
              }
            }
            """,
        )
        lobby("lobby", "TEST Lobby")
        out.clear()
        err.clear()
        assertEquals(0, skate("test", project.path), err.joinToString("\n"))

        lobby("host-only", "TEST HostOnly")
        assertEquals(1, skate("test", project.path, "Scenarios/host-only.scenario.json"))
        val prefix = "Scenarios/host-only.scenario.json:7: passEveryPeer[0]:"
        val named = err.any { it.trim().startsWith(prefix) && "Client 1, Client 2" in it }
        assertTrue(named, err.joinToString("\n"))
    }

    @Test
    fun Test_NoScenarios_Fails() {
        val project = TestProjects.create("Empty", dir)
        assertEquals(1, skate("test", project.path))
        assertTrue(err.any { "No scenarios" in it }, err.joinToString())
    }

    @Test
    fun Parse_Test() {
        val parsed = CliArguments.parse(listOf("test", "p", "a.scenario.json", "--windowed", "b.scenario.json"))
        assertEquals(CliCommand.Test("p", listOf("a.scenario.json", "b.scenario.json"), windowed = true), parsed)
        assertEquals("scenario.run", CliArguments.parse(listOf("test", "p")).operationCall()!!.op)
        val update = CliArguments.parse(listOf("test", "p", "--update-baselines"))
        assertEquals(CliCommand.Test("p", updateBaselines = true), update)
        assertEquals("true", update.operationCall()!!.args["updateBaselines"].toString())
    }
}
