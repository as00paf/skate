package com.pafoid.skate.mcp

import com.pafoid.skate.editor.operations.EditorOperations
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** The `project_setOnlineSettings` and `online_syncBoards` tools on the MCP session. */
class OnlineToolsTest {
    private val dir: File = Files.createTempDirectory("skate-mcp-online").toFile()
    private val server = SkateMcpServer()

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun call(id: Int, tool: String, args: String): Pair<Boolean, String> {
        val line = """{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":{"name":"$tool","arguments":$args}}"""
        val res = Json.parseToJsonElement(server.handle(line)!!).jsonObject["result"]!!.jsonObject
        val text = res["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        return (res["isError"]!!.jsonPrimitive.content == "true") to text
    }

    private fun tool(id: String) = toolName(EditorOperations.find(id)!!)

    @Test
    fun OnlineTools_SetTheSettings_AndSyncExplainsAMissingService() {
        val project = createSample("feature-showcase", dir)
        val path = project.path.replace("\\", "\\\\")
        call(1, "project_open", """{"project":"$path"}""").let { (e, text) -> assertTrue(!e, text) }

        val (noService, why) = call(2, tool("online.syncBoards"), "{}")
        assertTrue(noService && "serviceUrl" in why, why)

        val settings = """{"serviceUrl":"https://online.example.com","gameId":"showcase",""" +
            """"leaderboardBackend":"steam","leaderboards":[{"id":"laps","order":"ascending","display":"timeMs"}]}"""
        val (failed, text) = call(3, tool("project.setOnlineSettings"), """{"settings":$settings}""")
        assertTrue(!failed, text)
        val (bad, refused) = call(4, tool("project.setOnlineSettings"), """{"settings":{"gameId":"bad id"}}""")
        assertTrue(bad && "GAME_ID_INVALID" in refused, refused)

        call(5, "project_save", "{}")
        val saved = project.readText()
        assertTrue("online.example.com" in saved && "\"steam\"" in saved, saved)
    }
}
