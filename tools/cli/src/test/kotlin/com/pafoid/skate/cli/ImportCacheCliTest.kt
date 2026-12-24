package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.ImportCacheOps
import com.pafoid.skate.editor.systems.savedEditorSettings
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ui.readFontImportSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ImportCacheCliTest {
    private val dir = Files.createTempDirectory("skate-cache").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun tearDown() {
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun Parse_CacheStatsAndClear_AreAliasesOfTheOperations() {
        assertEquals(CliCommand.CacheStats("P"), CliArguments.parse(listOf("cache", "stats", "P")))
        assertEquals(CliCommand.CacheClear("P"), CliArguments.parse(listOf("cache", "clear", "P")))
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("cache")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("cache", "trim", "P")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("cache", "stats")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("cache", "clear", "P", "--all")) }
        assertTrue(CliArguments.usage.contains("  cache stats <project>"))
        val help = CliArguments.parse(listOf("cache", "clear", "--help"))
        assertTrue(help is CliCommand.CommandHelp && "cache clear" in help.text, help.toString())

        assertEquals(ImportCacheOps.stats.id, assertNotNull(CliCommand.CacheStats("P").operationCall()).op)
        assertEquals(ImportCacheOps.clear.id, assertNotNull(CliCommand.CacheClear("P").operationCall()).op)
    }

    @Test
    fun CacheStats_CountsEntriesPerKind_AndClearDeletesThem() {
        val project = TestProjects.create("Demo", dir).parentFile
        val cache = ImportCache(project)
        val texture = "a".repeat(64)
        TextureCooker.Format.entries.forEach { format ->
            cache.write(ImportCache.Kind.TEXTURE, texture, ByteArray(10), format.suffix)
        }
        cache.write(ImportCache.Kind.FONT, "b".repeat(64), ByteArray(5))
        cache.flush()

        val stats = run(listOf("cache", "stats", project.path))
        assertEquals(File(project, ImportCache.DIR).absolutePath, stats.string("path"))
        assertEquals(2, stats.long("entries"))
        assertEquals(10L * TextureCooker.Format.entries.size + 5, stats.long("bytes"))
        assertEquals(savedEditorSettings(Serializer()).importCacheMaxBytes, stats.long("maxBytes"))
        val kinds = stats.getValue("kinds").jsonObject
        assertEquals(1, kinds.getValue("texture").jsonObject.long("entries"))
        assertEquals(1, kinds.getValue("font").jsonObject.long("entries"))

        val cleared = run(listOf("cache", "clear", project.path))
        assertEquals(2, cleared.long("deletedEntries"))
        assertFalse(File(project, ImportCache.DIR).exists())

        val empty = run(listOf("cache", "stats", project.path))
        assertEquals(0, empty.long("entries"))
        assertEquals("false", empty.string("exists"))
    }

    @Test
    fun CacheClear_ClearsTheInstanceTheSweepUses() {
        val project = TestProjects.create("Demo", dir).parentFile
        val shared = ImportCache.shared(project)
        shared.write(ImportCache.Kind.FONT, "b".repeat(64), ByteArray(5))

        run(listOf("cache", "clear", project.path))

        shared.flush()
        assertFalse(File(project, ImportCache.DIR).exists(), "the shared cache still held the cleared index")
    }

    @Test
    fun AssetReimport_DeletesTheAssetsEntry() {
        val project = TestProjects.create("Demo", dir).parentFile
        val font = File(project, "Assets/Fonts/mono.ttf").apply { parentFile.mkdirs(); writeText("font") }
        val source = ImportCache.Source(font, readFontImportSettings(font).toSettings())
        val cache = ImportCache.shared(project)
        cache.write(ImportCache.Kind.FONT, assertNotNull(cache.key(ImportCache.Kind.FONT, source)), ByteArray(5))

        val result = run(listOf("op", ImportCacheOps.reimport.id, project.path, "--path", "Assets/Fonts/mono.ttf"))

        assertEquals("font", result.string("kind"))
        assertEquals("true", result.string("cacheEntryDeleted"))
        assertEquals(0, cache.sizeOnDisk)
    }

    private fun run(args: List<String>): JsonObject {
        out.clear()
        assertEquals(0, runCli(args, runner), err.joinToString())
        return Json.parseToJsonElement(out.joinToString("\n")).jsonObject
    }

    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.long(key: String) = getValue(key).jsonPrimitive.long
}
