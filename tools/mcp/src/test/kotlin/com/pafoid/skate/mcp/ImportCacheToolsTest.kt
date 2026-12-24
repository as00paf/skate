package com.pafoid.skate.mcp

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImportCacheToolsTest {
    private val dir: File = Files.createTempDirectory("skate-mcp-cache").toFile()
    private val server = SkateMcpServer()

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun call(id: Int, tool: String, args: String): Pair<Boolean, String> {
        val line = """{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":{"name":"$tool","arguments":$args}}"""
        val response = requireNotNull(server.handle(line)) { "no response to $tool" }
        val res = Json.parseToJsonElement(response).jsonObject.getValue("result").jsonObject
        val text = res.getValue("content").jsonArray[0].jsonObject.getValue("text").jsonPrimitive.content
        return (res.getValue("isError").jsonPrimitive.content == "true") to text
    }

    private fun tool(id: String) = toolName(requireNotNull(EditorOperations.find(id)) { "no operation $id" })

    private fun result(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun CacheTools_ReportTheEntries_AndClearDeletesThem() {
        val projectFile = createEmptyProject()
        val root = projectFile.parentFile
        ImportCache(root).apply {
            write(ImportCache.Kind.FONT, "c".repeat(64), ByteArray(7))
            flush()
        }
        val path = projectFile.path.replace("\\", "\\\\")
        call(1, "project_open", """{"project":"$path"}""").let { (e, text) -> assertTrue(!e, text) }

        val (statsFailed, stats) = call(2, tool("cache.stats"), "{}")
        assertTrue(!statsFailed, stats)
        assertEquals(1, result(stats).getValue("entries").jsonPrimitive.long)
        assertEquals(7, result(stats).getValue("bytes").jsonPrimitive.long)

        val font = File(root, "Assets/Fonts/mono.ttf").apply { parentFile.mkdirs(); writeText("font") }
        val (reimportFailed, reimported) = call(4, tool("asset.reimport"), """{"path":"Assets/Fonts/${font.name}"}""")
        assertTrue(!reimportFailed, reimported)
        assertEquals("font", result(reimported).getValue("kind").jsonPrimitive.content)

        val (clearFailed, cleared) = call(3, tool("cache.clear"), "{}")
        assertTrue(!clearFailed, cleared)
        assertEquals(1, result(cleared).getValue("deletedEntries").jsonPrimitive.long)
        assertFalse(File(root, ImportCache.DIR).exists())
    }

    private fun createEmptyProject(): File {
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val args = buildJsonObject {
                put("name", "Demo")
                put("folder", dir.absolutePath)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            }
            return when (val r = ProjectLifecycleOps.create.invoke(session, args)) {
                is OpResult.Ok -> File(r.data.jsonObject.getValue("projectFile").jsonPrimitive.content)
                is OpResult.Failed -> error(r.message)
            }
        } finally {
            session.close()
        }
    }
}
