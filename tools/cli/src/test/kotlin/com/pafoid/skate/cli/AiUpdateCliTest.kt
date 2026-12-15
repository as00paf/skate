package com.pafoid.skate.cli

import com.pafoid.skate.templates.AiKit
import com.pafoid.skate.templates.AiKitUpdater
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** `skate ai update` (project.updateAiFiles), the validate warning for an old kit, and `skate ops --grep`. */
class AiUpdateCliTest {
    private val dir = Files.createTempDirectory("skate-ai").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun tearDown() {
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun Parse_AiUpdateAndOpsGrep() {
        assertEquals(CliCommand.AiUpdate("P"), CliArguments.parse(listOf("ai", "update", "P")))
        assertEquals(CliCommand.AiUpdate("P", force = true), CliArguments.parse(listOf("ai", "update", "--force", "P")))
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("ai")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("ai", "remove", "P")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("ai", "update")) }
        assertEquals(CliCommand.Ops(grep = "rigid body"), CliArguments.parse(listOf("ops", "--grep", "rigid", "body")))
        assertEquals(CliCommand.Ops("entity", "rigid body"), CliArguments.parse(listOf("ops", "--area", "entity", "--grep", "rigid body")))
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("ops", "rigid")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("ops", "--grep", " ")) }
        assertTrue(CliArguments.usage.contains("  ai update <project>") && CliArguments.usage.contains("--grep <words>"))

        val call = CliCommand.AiUpdate("P", force = true).operationCall()!!
        assertEquals("project.updateAiFiles", call.op)
        assertEquals("true", call.args["force"]!!.jsonPrimitive.content)
        assertTrue(CliCommand.AiUpdate("P").operationCall()!!.args.isEmpty())
    }

    @Test
    fun OpsGrep_ListsOnlyMatchingOperations() {
        assertEquals(0, runner.list(null, "update ai files"))
        assertTrue(out.first().startsWith("project.updateAiFiles  [file]"), out.joinToString("\n"))
        assertTrue(out.any { it.trim().startsWith("--force <bool>") })
        assertTrue(out.none { it.startsWith("entity.") })

        out.clear()
        assertEquals(1, runner.list("audio", "update ai files"))
        assertTrue(err.last().contains("no operation matches"), err.joinToString())
        assertEquals(1, runner.list("nope", null))
        assertTrue(err.last().contains("no operations in area 'nope'"))
    }

    @Test
    fun AiUpdate_KeepsChangedFiles_AndValidateWarnsAboutAnOldKit() {
        val projectFile = TestProjects.create("Demo", dir, NewProjectSettings(EmptyTemplate.ID, includeAiFiles = true))
        val project = projectFile.parentFile
        assertTrue(TestProjects.validate(project).warnings.none { "AI files" in it }, "a new project's kit is current")

        // An older engine wrote the kit; the user changed AGENTS.md since.
        val manifest = File(project, AiKit.MANIFEST)
        manifest.writeText(manifest.readText().replace(Regex("\"engineVersion\": \"[^\"]+\""), "\"engineVersion\": \"v0.0.1\""))
        File(project, "AGENTS.md").appendText("\nMy notes\n")
        val warning = TestProjects.validate(project).warnings.single { "AI files" in it }
        assertTrue("v0.0.1" in warning && "skate ai update" in warning, warning)

        assertEquals(0, runCli(listOf("ai", "update", project.path), runner), err.joinToString())
        val result = Json.parseToJsonElement(out.single()).jsonObject
        assertEquals("v0.0.1", result.getValue("previousEngineVersion").jsonPrimitive.content)
        assertEquals(listOf("AGENTS.md"), result.getValue("kept").jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("AGENTS.md.new"), result.getValue("newFiles").jsonArray.map { it.jsonPrimitive.content })
        assertTrue(File(project, "AGENTS.md").readText().endsWith("My notes\n"))
        assertTrue(File(project, "AGENTS.md.new").isFile)
        assertTrue(TestProjects.validate(project).warnings.none { "AI files" in it }, "updated: no warning")
        assertEquals("Demo", AiKitUpdater.readManifest(project)!!.projectName)

        out.clear()
        assertEquals(0, runCli(listOf("ai", "update", project.path, "--force"), runner), err.joinToString())
        assertEquals(listOf("AGENTS.md"), Json.parseToJsonElement(out.single()).jsonObject.getValue("written").jsonArray.map { it.jsonPrimitive.content })
        assertTrue(!File(project, "AGENTS.md.new").exists())
    }
}
