package com.pafoid.skate.mcp

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.templates.AiKit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The AI kit's worked examples through the MCP tools (CLI-12): a solid primitive, a destructible, a catalog prefab
 * and the game's languages on the server's headless session, then `scene_run` playing physics and failing on a
 * throwing script.
 */
class KitGapsToolsTest {
    private val dir: File = Files.createTempDirectory("skate-mcp-kit-gaps").toFile()
    private val server = SkateMcpServer()
    private var id = 0

    @AfterTest
    fun cleanup() {
        runCatching { call("project_close", """{"discard":true}""") }
        runCatching { dir.deleteRecursively() }
    }

    private fun call(tool: String, args: String): Pair<Boolean, String> {
        val line = """{"jsonrpc":"2.0","id":${++id},"method":"tools/call","params":{"name":"$tool","arguments":$args}}"""
        val res = Json.parseToJsonElement(server.handle(line)!!).jsonObject["result"]!!.jsonObject
        return (res["isError"]!!.jsonPrimitive.content == "true") to res["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
    }

    private fun ok(op: String, args: String): String {
        val (error, text) = call(toolName(EditorOperations.find(op)!!), args)
        assertTrue(!error, "$op $args: $text")
        return text
    }

    private var projectDir: File? = null

    /** Creates and opens project [name]; its default scene's name. */
    private fun open(name: String): String {
        val folder = dir.path.replace("\\", "\\\\")
        val created = Json.parseToJsonElement(ok("project.create", """{"name":"$name","folder":"$folder","copyEngineDefaults":false}""")).jsonObject
        projectDir = File(created["projectFile"]!!.jsonPrimitive.content).parentFile
        return Json.parseToJsonElement(ok("scene.list", "{}")).jsonObject["default"]!!.jsonPrimitive.content
    }

    @Test
    fun Tools_BuildTheKitsExamples_AndSceneRunStepsPhysics() {
        val scene = open("Gaps")
        ok("entity.createPrimitive", """{"scene":"$scene","type":"CUBE","name":"Ground","halfExtents":"10,0.5,10"}""")
        ok("entity.createPrimitive", """{"scene":"$scene","type":"SPHERE","name":"Ball","halfExtents":"0.5,0.5,0.5","body":"DYNAMIC"}""")
        ok("entity.transform", """{"scene":"$scene","entity":"Ball","position":"0,6,0"}""")
        val ground = ok("entity.get", """{"scene":"$scene","path":"Ground"}""")
        assertTrue("BoxCollider3D" in ground && "RigidBody3D" in ground, ground)

        ok("entity.createPrimitive", """{"scene":"$scene","type":"CUBE","name":"Crate"}""")
        ok("component.add", """{"scene":"$scene","entity":"Crate","type":"DestructibleComponent"}""")
        assertTrue("DestructibleComponent" in ok("entity.get", """{"scene":"$scene","path":"Crate"}"""))

        val spawned = ok("prefab.spawn", """{"scene":"$scene","prefab":"RAIL"}""")
        assertTrue("\"entity\"" in spawned, spawned)

        ok("project.setLanguages", """{"languages":"en,fr","startup":"fr"}""")

        val run = Json.parseToJsonElement(ok("scene.run", """{"frames":180,"track":"Ball"}""")).jsonObject
        val ballY = run["tracked"]!!.jsonObject["Ball"]!!.jsonArray[1].jsonPrimitive.float
        assertTrue(ballY in 1.6f..2.2f, "the ball fell onto the ground: y = $ballY")
    }

    @Test
    fun ProjectCreate_WritesTheAiFilesByDefault_WithThisPlatformsMcpCommand() {
        open("Kit")
        val mcp = File(projectDir, ".mcp.json")
        assertTrue(mcp.isFile && File(projectDir, "AGENTS.md").isFile, "AI files on by default, as in the editor's wizard")
        val server = Json.parseToJsonElement(mcp.readText()).jsonObject["mcpServers"]!!.jsonObject["skate"]!!.jsonObject
        val expected = if (AiKit.isWindows()) "cmd" else AiKit.MCP_COMMAND
        assertEquals(expected, server["command"]!!.jsonPrimitive.content)
    }

    @Test
    fun CodeTools_BuildReportsPathAndLine_StatusShowsTheModule_SceneRunFailsOnCodeErrors() {
        open("Coded")
        val code = File(projectDir, "Code").apply { mkdirs() }
        File(code, "Game.kt").writeText(
            "package mcpcodegame\n\nimport com.pafoid.skate.engine.modules.GameModule\n\nobject McpGame : GameModule\n",
        )
        File(code, "Broken.kt").writeText("package mcpcodegame\n\nval broken: Int = \"text\"\n")
        val build = toolName(EditorOperations.find("code.build")!!)
        val (error, text) = call(build, "{}")
        assertTrue(error && "Code/Broken.kt" in text && "\"line\":3" in text, text)
        val (runError, runText) = call(toolName(EditorOperations.find("scene.run")!!), """{"frames":2}""")
        assertTrue(runError && "Code/Broken.kt:3" in runText, runText)

        File(code, "Broken.kt").delete()
        assertTrue("\"entry\":\"mcpcodegame.McpGame\"" in ok("code.build", "{}"))
        val status = Json.parseToJsonElement(ok("code.status", "{}")).jsonObject
        assertEquals("mcpcodegame.McpGame", status["module"]!!.jsonObject["entry"]!!.jsonPrimitive.content)
        ok("scene.run", """{"frames":2}""")
    }

    @Test
    fun CodeStatus_ShowsAFailingLuaProjectScript_AndSceneRunFails() {
        open("LuaCode")
        File(projectDir, "Code/broken.lua").apply { parentFile.mkdirs() }
            .writeText("function register(hooks)\n  error('mcp nope')\nend\n")
        val status = Json.parseToJsonElement(ok("code.status", "{}")).jsonObject
        assertEquals("false", status["ok"]!!.jsonPrimitive.content)
        val script = status["projectScripts"]!!.jsonArray.single().jsonObject
        assertEquals("Code/broken.lua", script["path"]!!.jsonPrimitive.content)
        assertEquals("failed", script["state"]!!.jsonPrimitive.content)
        assertTrue("mcp nope" in script["errors"].toString(), "$script")

        val (runError, runText) = call(toolName(EditorOperations.find("scene.run")!!), """{"frames":2}""")
        assertTrue(runError && "Code/broken.lua" in runText && "mcp nope" in runText, runText)
    }

    @Test
    fun SceneRun_Fails_WhenAScriptThrows() {
        val scene = open("Throws")
        File(projectDir, "Assets/Scripts/Boom.lua").apply { parentFile.mkdirs() }.writeText("function onUpdate(ctx, dt)\n  error('kaboom')\nend")
        ok("entity.create", """{"scene":"$scene","name":"Bomb"}""")
        ok("component.add", """{"scene":"$scene","entity":"Bomb","type":"ScriptComponent"}""")
        ok("component.set", """{"scene":"$scene","entity":"Bomb","component":"ScriptComponent","fields":{"path":"Assets/Scripts/Boom.lua"}}""")
        val (error, text) = call(toolName(EditorOperations.find("scene.run")!!), """{"frames":3}""")
        assertTrue(error && "Assets/Scripts/Boom.lua:2" in text && "kaboom" in text, text)
    }
}
