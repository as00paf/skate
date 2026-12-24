package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.project.Project
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.RandomAccessFile
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

class ExportCancelTest {
    @TempDir
    lateinit var dir: File

    private val out by lazy { File(dir, "Builds") }
    private val gameJar by lazy {
        File(dir, "libs/game.jar").apply {
            parentFile.mkdirs()
            ZipOutputStream(outputStream()).use {
                it.putNextEntry(ZipEntry("game.txt"))
                it.closeEntry()
            }
        }
    }

    private fun export(
        options: ExportOptions,
        cancellation: ExportCancellation = ExportCancellation(),
        pause: (Long) -> Unit = {},
        onProgress: (ExportProgress) -> Unit = {},
    ): ExportResult {
        val scene = File(dir, "Scenes/Main.scene").apply { parentFile.mkdirs() }
        scene.writeText("{}")
        val file = File(dir, "Game.skateproject").apply { writeText("{}") }
        val project = Project(
            name = "Game",
            projectPath = file.path,
            defaultScene = scene.path,
            scenesPath = listOf(scene.path),
        )
        val exe = TestLaunchers.fakeExe()
        val exporter = ProjectExporter(mockk(relaxed = true), File(dir, "no-strings"), exe, pause = pause) {
            GameJarSearch(gameJar, emptyList())
        }
        return exporter.export(project, options.copy(outputDir = out.path), cancellation, onProgress)
    }

    private fun contents(): Map<String, String> = out.walkTopDown().filter { it.isFile }
        .associate { it.relativeTo(out).invariantSeparatorsPath to Hashing.sha256(it.readBytes()) }

    @Test
    fun Export_CancelledAtAnyStep_KeepsThePreviousExport() {
        assertTrue(export(ExportOptions()).success)
        val before = contents()
        val next = ExportOptions(launcher = GameLauncher.JAR, embedPack = true)

        for (step in next.steps - ExportStep.DONE) {
            val cancellation = ExportCancellation()
            val result = export(next, cancellation) { if (it.step == step) cancellation.cancel() }
            assertEquals(ExportFailure.CANCELLED, result.failure, "$step")
            assertEquals(before, contents(), "$step")
            assertFalse(File(out, ExportFolder.WORK_DIR).exists(), "$step")
        }
    }

    @Test
    fun Export_ReportsExactlyTheStepsOfItsLauncher() {
        val cases = listOf(
            ExportOptions(),
            ExportOptions(launcher = GameLauncher.JAR),
            ExportOptions(embedPack = true),
            ExportOptions(target = ExportTarget.LINUX),
            ExportOptions(target = ExportTarget.PACK_ONLY),
        )
        for (options in cases) {
            val seen = mutableListOf<ExportStep>()
            assertTrue(export(options) { seen += it.step }.success)
            assertEquals(options.steps, seen.distinct(), "$options")
        }
        assertFalse(ExportStep.BUILDING_EXE in ExportOptions(launcher = GameLauncher.JAR).steps)
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    fun Export_WaitingForAFolderInUse_SaysSoAndCanBeCancelled() {
        assertTrue(export(ExportOptions()).success)
        val before = contents()
        val cancellation = ExportCancellation()
        val waits = mutableListOf<String>()

        val result = RandomAccessFile(File(out, "app/skate-game.jar"), "r").use {
            export(ExportOptions(), cancellation, pause = { cancellation.cancel() }) { p ->
                p.waitingFor?.let { waits += it }
            }
        }

        assertEquals(listOf(File(out, "app").path), waits)
        assertEquals(ExportFailure.CANCELLED, result.failure)
        assertEquals(before, contents())
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    fun CommandRunner_CancelKillsTheProcessAndItsChildren() {
        val cancellation = ExportCancellation()
        val before = ProcessHandle.current().descendants().map { it.pid() }.toList().toSet()
        fun started() = ProcessHandle.current().descendants().toList().filter { it.pid() !in before }
        val start = System.nanoTime()
        val runner = thread {
            val command = listOf("cmd.exe", "/c", "ping -n 60 127.0.0.1")
            CommandRunner.SYSTEM.run(command, dir, Duration.ofMinutes(1), cancellation)
        }
        while (started().size < 2 && System.nanoTime() - start < LIMIT_NANOS) Thread.sleep(20)
        val tree = started()
        assertTrue(tree.size >= 2, "$tree")

        cancellation.cancel()

        runner.join(LIMIT_NANOS / 1_000_000)
        assertFalse(runner.isAlive)
        tree.forEach { it.onExit().get(10, TimeUnit.SECONDS) }
    }

    private companion object {
        const val LIMIT_NANOS = 20_000_000_000L
    }
}
