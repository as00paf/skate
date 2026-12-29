package com.pafoid.skate.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StandardOutputMcpTest {
    private val dir: File = Files.createTempDirectory("skate-mcp-stdout").toFile()

    @AfterTest
    fun cleanup() {
        dir.deleteRecursively()
    }

    private fun call(id: Int, tool: String, args: String) =
        """{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":{"name":"$tool","arguments":$args}}"""

    @Test
    fun SceneRun_InItsOwnProcess_WritesOnlyRepliesToTheStandardOutput() {
        val folder = JsonPrimitive(dir.path)
        val requests = File(dir, "requests.jsonl").apply {
            writeText(
                listOf(
                    call(1, "project_create", """{"name":"Quiet","folder":$folder,"copyEngineDefaults":false}"""),
                    call(2, "scene_run", """{"frames":3}"""),
                ).joinToString("\n", postfix = "\n"),
            )
        }
        val out = File(dir, "out.jsonl")
        val err = File(dir, "err.txt")
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(
            java, "-Xmx1g", "-cp", System.getProperty("java.class.path"), "com.pafoid.skate.mcp.SkateMcpKt",
        ).redirectInput(requests).redirectOutput(out).redirectError(err).start()
        try {
            assertTrue(process.waitFor(120, TimeUnit.SECONDS), "skate-mcp did not end:\n${err.readText()}")
        } finally {
            process.destroyForcibly().waitFor()
        }
        val lines = out.readLines()
        val replies = lines.mapNotNull { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        assertEquals(lines.size, replies.size, "standard output:\n${lines.joinToString("\n")}")
        assertEquals(listOf(1, 2), replies.map { it.getValue("id").jsonPrimitive.int })
        val run = replies.last().getValue("result").jsonObject
        assertEquals("false", run.getValue("isError").jsonPrimitive.content, "$run")
    }
}
