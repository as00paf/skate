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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExportReplaceTest {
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
    private val exe = ExportOptions()
    private val singleJar = ExportOptions(launcher = GameLauncher.JAR, embedPack = true)
    private val linux get() = ExportOptions(target = ExportTarget.LINUX, outputDir = out.path)

    private fun export(
        options: ExportOptions = exe,
        launcher: LauncherBuilder = TestLaunchers.fakeExe(),
        pause: (Long) -> Unit = {},
    ): ExportResult {
        val scene = File(dir, "Scenes/Main.scene").apply {
            parentFile.mkdirs()
            writeText("{}")
        }
        val file = File(dir, "Game.skateproject").apply { writeText("{}") }
        val project = Project(
            name = "Game",
            projectPath = file.path,
            defaultScene = scene.path,
            scenesPath = listOf(scene.path),
        )
        return ProjectExporter(mockk(relaxed = true), File(dir, "no-strings"), launcher, pause = pause) {
            GameJarSearch(gameJar, emptyList())
        }.export(project, options)
    }

    private fun assertExported(options: ExportOptions = exe) =
        export(options).let { assertTrue(it.success, it.toString()) }

    private fun contents(): Map<String, String> = out.walkTopDown().filter { it.isFile }
        .associate { it.relativeTo(out).invariantSeparatorsPath to Hashing.sha256(it.readBytes()) }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    fun Export_WhileTheGameRuns_ChangesNothingAndTheNextExportWorks() {
        assertExported()
        val before = contents()

        RandomAccessFile(File(out, "app/skate-game.jar"), "r").use {
            val result = export(singleJar)
            assertEquals(ExportDetail.OUTPUT_IN_USE, result.detail)
            assertEquals(listOf(File(out, "app").path), result.detailArgs)
            assertEquals(before, contents())
        }

        assertExported(singleJar)
        assertEquals(setOf("Game.jar"), contents().keys)
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    fun Export_LockedDuringTheSwap_PutsThePreviousExportBack() {
        assertExported()
        val before = contents()
        val locks = mutableListOf<RandomAccessFile>()
        val fake = TestLaunchers.fakeExe()

        val result = export(launcher = { request, progress ->
            locks += RandomAccessFile(File(out, "Game.exe"), "r")
            fake.build(request, progress)
        })

        locks.forEach { it.close() }
        assertEquals(ExportDetail.OUTPUT_IN_USE, result.detail)
        assertEquals(before, contents())
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    fun Export_NewFileHeldDuringTheSwap_WaitsForItOrKeepsThePreviousExport() {
        assertExported()
        val before = contents()
        var held: RandomAccessFile? = null
        val fake = TestLaunchers.fakeExe()
        val holding = LauncherBuilder { request, progress ->
            fake.build(request, progress).also {
                held = RandomAccessFile(File(request.outputDir, "app/skate-game.jar"), "r")
            }
        }

        val failed = export(launcher = holding)
        held?.close()
        assertEquals(ExportDetail.FILE_HELD, failed.detail)
        assertEquals(File(out, "app").path, failed.detailArgs.first())
        assertEquals(before, contents().filterKeys { !it.startsWith(ExportFolder.WORK_DIR) })

        val waited = export(launcher = holding, pause = { held?.close() })
        assertTrue(waited.success, waited.toString())
        assertEquals(before.keys, contents().keys)
    }

    @Test
    fun Export_FailedLauncher_KeepsThePreviousExport() {
        assertExported()
        val before = contents()
        assertFalse(export(launcher = { _, _ -> LauncherResult.Failed("bad icon") }).success)
        assertEquals(before, contents())
    }

    @Test
    fun Export_IntoAFolderAnEarlierVersionBroke_RepairsIt() {
        assertExported()
        val whole = contents().keys

        File(out, "app/.jpackage.xml").delete()
        File(out, "Game.exe").setReadOnly()
        assertExported()
        assertEquals(whole, contents().keys)

        File(out, "runtime").deleteRecursively()
        assertExported()
        assertTrue(File(out, "runtime").isDirectory)
    }

    @Test
    fun Export_ChangingTheTarget_LeavesOnlyTheLastTargetsFiles() {
        assertExported()
        val windows = contents().keys
        File(out, "notes.txt").writeText("mine")

        assertExported(singleJar)
        assertExported(linux.copy(server = true))
        File(out, "server/server.properties").delete()
        assertExported()

        assertEquals(windows + "notes.txt", contents().keys)
        assertFalse(File(out, "server").exists())
    }

    @Test
    fun Export_NeverTouchesAnAppFolderItDidNotWrite() {
        File(out, "app").mkdirs()
        File(out, "app/notes.txt").writeText("mine")
        File(out, "tool.exe").writeText("mine")
        val before = contents()

        assertFalse(export().success)
        assertEquals(before, contents())
        assertExported(singleJar)
        assertEquals(before.keys + "Game.jar", contents().keys)
    }

    @Test
    fun Open_AfterAnInterruptedSwap_PutsThePreviousFilesBack() {
        val work = File(out, ExportFolder.WORK_DIR)
        fun write(file: File, text: String) = file.apply { parentFile.mkdirs() }.writeText(text)
        write(File(work, "old/game.bin"), "previous")
        write(File(work, "old/server/server.properties"), "port=1234")
        write(File(work, "new/manifest.json"), "new")
        write(File(out, "game.bin"), "new")
        write(File(out, "server/skate-server.jar"), "new")

        ExportFolder(out, {}) { emptyList() }.apply {
            open()
            close()
        }

        assertEquals("previous", File(out, "game.bin").readText())
        assertEquals("port=1234", File(out, "server/server.properties").readText())
        assertFalse(work.exists())
    }
}
