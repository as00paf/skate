package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpParamType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** `skate ops`, `skate op` and `skate batch`, generated from [EditorOperations.all]. */
class OperationCommandsTest {
    private val dir: File = Files.createTempDirectory("skate-cli-ops").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun showcase(): String = SkateCliService(out = {}).createSample("feature-showcase", dir).path

    private fun sample(type: OpParamType) = when (type) {
        OpParamType.INT -> "3"
        OpParamType.FLOAT -> "1.5"
        OpParamType.BOOL -> "true"
        OpParamType.JSON -> """{"a":1}"""
        else -> "x"
    }

    @Test
    fun Ops_ListsEveryOperationAndOption() {
        assertEquals(0, runner.list(null))
        val text = out.joinToString("\n")
        EditorOperations.all.forEach { op ->
            assertTrue(text.contains(op.id), "skate ops lists ${op.id}")
            op.params.forEach { assertTrue(text.contains("--${it.name} <"), "${op.id} lists --${it.name}") }
        }
        assertEquals(0, runner.list("scene"))
        assertEquals(1, runner.list("nope"))
    }

    @Test
    fun Op_EveryParamParsesFromItsFlag() {
        EditorOperations.all.forEach { op ->
            val flags = op.params.flatMap { listOf("--${it.name}", sample(it.type)) }
            val parsed = CliArguments.parse(listOf("op", op.id, "Game") + flags) as CliCommand.Op
            assertEquals(op.params.map { it.name }.toSet(), parsed.args.keys, op.id)
            assertEquals("Game", parsed.project)
        }
    }

    @Test
    fun Op_ParsesTypesFlagsAndDryRun() {
        assertEquals(
            CliCommand.Op("logs.list", "P", JsonObject(mapOf("limit" to JsonPrimitive(5))), dryRun = true),
            CliArguments.parse(listOf("op", "logs.list", "P", "--limit", "5", "--dry-run")),
        )
        assertEquals(JsonPrimitive(true), (CliArguments.parse(listOf("op", "project.pack", "--stats", "P")) as CliCommand.Op).args["stats"])
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("op", "nope", "P")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("op", "logs.list", "P", "--limit", "many")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("op", "scene.entities", "P")) }
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("op", "logs.list", "P", "--bogus", "1")) }
        assertEquals(CliCommand.Batch("P", "f.jsonl"), CliArguments.parse(listOf("batch", "P", "f.jsonl")))
        assertEquals(CliCommand.Ops("scene"), CliArguments.parse(listOf("ops", "--area", "scene")))
        listOf("ops", "op", "batch").forEach { assertTrue(CliArguments.usage.contains("  $it "), "usage lists $it") }
    }

    @Test
    fun Op_RunsAQueryOnTheProject() {
        val project = showcase()
        assertEquals(0, runner.run("scene.entities", project, JsonObject(mapOf("scene" to JsonPrimitive("FeatureShowcase"))), dryRun = false))
        assertTrue(out.single().contains("[Physics] Box_0"), out.joinToString())

        assertEquals(1, runner.run("scene.entities", project, JsonObject(mapOf("scene" to JsonPrimitive("Nope"))), dryRun = false))
        assertTrue(err.single().startsWith("skate: scene.entities: Scene 'Nope' not found"), err.joinToString())
        assertEquals(1, runner.run("project.info", File(dir, "missing").path, JsonObject(emptyMap()), dryRun = false))
    }

    @Test
    fun Batch_RunsEachLineInOneSessionAndStopsAtTheFirstFailure() {
        val project = showcase()
        val batch = File(dir, "calls.jsonl").apply {
            writeText(
                """
                # read the project
                {"op": "project.info"}
                {"op": "entity.get", "args": {"scene": "FeatureShowcase", "path": "[Physics] Box_0"}}

                {"op": "scene.entities", "args": {"scene": "Nope"}}
                {"op": "scene.list"}
                """.trimIndent()
            )
        }
        assertEquals(1, runner.batch(project, batch, dryRun = false))
        assertEquals(2, out.size, out.joinToString("\n"))
        assertTrue(out[1].contains("Box_0"))
        assertEquals(1, err.size)

        batch.writeText("{not json}\n")
        assertEquals(2, runner.batch(project, batch, dryRun = false))
        assertEquals(1, runner.batch(project, File(dir, "none.jsonl"), dryRun = false))
    }

    @Test
    fun Validate_IsTheSharedProjectValidation() {
        val project = showcase()
        assertTrue(SkateCliService(out = {}).validate(project).isValid)
        assertEquals(0, runner.run("project.validate", project, JsonObject(emptyMap()), dryRun = true))
        assertTrue(out.single().let { Json.parseToJsonElement(it).jsonObject["valid"].toString() == "true" }, out.joinToString())
    }
}
