package com.pafoid.skate.cli

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `skate op code.build` and `code.status`: game CI with no Gradle, failing with path:line. */
class CodeBuildCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-code").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun op(id: String, project: File): Int {
        out.clear()
        err.clear()
        return runner.run(id, project.path, JsonObject(emptyMap()), dryRun = false)
    }

    @Test
    fun CodeBuild_ExitsNonZeroWithPathAndLine_ThenZeroOnceFixed() {
        val project = TestProjects.create("CodeCli", dir)
        val code = File(project.parentFile, "Code").apply { mkdirs() }
        File(code, "Game.kt").writeText(
            """
            package clicodegame

            import com.pafoid.skate.engine.modules.GameModule

            object CliGame : GameModule
            """.trimIndent() + "\n",
        )
        File(code, "Broken.kt").writeText("package clicodegame\n\nval broken: Int = \"text\"\n")

        assertEquals(1, op("code.build", project), out.joinToString())
        assertTrue(err.any { "Code/Broken.kt:3" in it }, err.joinToString("\n"))
        val failed = Json.parseToJsonElement(out.single()).jsonObject
        assertEquals(false, failed["ok"]!!.jsonPrimitive.boolean)

        File(code, "Broken.kt").delete()
        assertEquals(0, op("code.build", project), err.joinToString("\n"))
        val built = Json.parseToJsonElement(out.single()).jsonObject
        assertEquals("clicodegame.CliGame", built["entry"]!!.jsonPrimitive.content)

        assertEquals(0, op("code.status", project), err.joinToString("\n"))
        val status = Json.parseToJsonElement(out.single()).jsonObject
        assertEquals("clicodegame.CliGame", status["module"]!!.jsonObject["entry"]!!.jsonPrimitive.content, "loaded at open")
        assertEquals(0, status["module"]!!.jsonObject["lastErrors"]!!.jsonArray.size)
    }
}
