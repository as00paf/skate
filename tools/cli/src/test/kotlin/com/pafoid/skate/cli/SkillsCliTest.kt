package com.pafoid.skate.cli

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SkillsCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-skills").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun listedSkills(): Map<String, JsonObject> =
        out.map { Json.parseToJsonElement(it).jsonObject }.last { "skills" in it }
            .getValue("skills").jsonArray.map { it.jsonObject }
            .associateBy { it.getValue("id").jsonPrimitive.content }

    private fun JsonObject.rank() = getValue("rank").jsonPrimitive.int

    private fun JsonObject.refusal() = get("refusal")?.jsonPrimitive?.content

    @Test
    fun Skills_ATreeIsDefinedUnlockedAndListed() {
        val project = TestProjects.create("Skills", dir)
        val batch = File(dir, "skills.jsonl")
        batch.writeText(BATCH.joinToString("\n"))

        assertEquals(0, runCli(listOf("batch", project.path, batch.path), runner), err.joinToString())

        val unlocked = listedSkills()
        assertEquals(1, unlocked.getValue("quick").rank())
        assertEquals("points", unlocked.getValue("dash").refusal(), "quick is unlocked and its point is spent")

        assertEquals(0, runCli(listOf("op", "skills.list", project.path), runner), err.joinToString())

        val reopened = listedSkills()
        assertEquals(setOf("quick", "dash"), reopened.keys, "the tree is saved in the project")
        assertEquals("locked_by_skill", reopened.getValue("dash").refusal(), "progress is not part of the project")
    }

    private companion object {
        const val QUICK = """{"id":"quick","tree":"body","nameKey":"n","descriptionKey":"d"}"""
        const val DASH = """{"id":"dash","tree":"body","nameKey":"n","descriptionKey":"d","column":1,""" +
            """"requires":[{"skill":"quick"}]}"""
        const val SET = """{"trees":[{"id":"body","nameKey":"t"}],"skills":[$QUICK,$DASH]}"""
        val BATCH = listOf(
            """{"op":"skills.define","args":{"set":$SET}}""",
            """{"op":"skills.grant","args":{"points":1}}""",
            """{"op":"skills.unlock","args":{"skill":"quick"}}""",
            """{"op":"skills.list"}""",
        )
    }
}
