package com.pafoid.skate.cli

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `skate` run from a game's folder, not the engine's. The engine defaults come from EngineRoot (found from the
 * engine's code), never from the working directory: before, `create` failed with "run from the engine folder".
 */
class OutsideRepoCliTest {
    private val work: File = Files.createTempDirectory("skate-outside").toFile()

    @AfterTest
    fun cleanup() {
        work.deleteRecursively()
    }

    private fun skate(vararg args: String): String {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val command = listOf(java, "-Xmx1g", "-cp", System.getProperty("java.class.path"), "com.pafoid.skate.cli.SkateCliKt") + args
        val process = ProcessBuilder(command).directory(work).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(300, TimeUnit.SECONDS), "skate ${args.first()} timed out")
        assertEquals(0, process.exitValue(), "skate ${args.joinToString(" ")}:\n$output")
        return output
    }

    @Test
    fun CreateValidatePack_FromAFolderOutsideTheRepository_Succeed() {
        skate("create", "Outside", "--dir", work.path)
        val project = File(work, "Outside")
        assertTrue(File(project, "Assets").isDirectory, "the engine defaults were copied")

        skate("validate", project.path)
        skate("pack", project.path)

        assertTrue(project.walkTopDown().any { it.name == "game.bin" }, "pack writes the project's game.bin")
    }
}
