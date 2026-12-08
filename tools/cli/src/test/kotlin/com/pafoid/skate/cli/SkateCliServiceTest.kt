package com.pafoid.skate.cli

import org.junit.jupiter.api.Assertions.assertFalse
import com.pafoid.skate.engine.assets.project.ProjectLayout
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SkateCliServiceTest {

    @Test
    fun CliService_CreatedProjectValidatesAndRunsHeadless() {
        val dir = Files.createTempDirectory("skate-cli").toFile()
        try {
            val service = SkateCliService(out = {})
            val projectFile = service.createProject("Demo", dir)
            assertTrue(projectFile.exists())
            assertTrue(service.validate(projectFile.path).isValid)
            assertTrue(service.validate(projectFile.parent).isValid)

            val stats = service.run(projectFile.path, null, 5, 0.1f)
            assertEquals("MainScene", stats.sceneName)
            assertEquals(5, stats.frames)
            assertFailsWith<CliException> { service.createProject("Demo", dir) }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun CliService_ValidateReportsMissingScene() {
        val dir = Files.createTempDirectory("skate-cli").toFile()
        try {
            val service = SkateCliService(out = {})
            val projectFile = service.createProject("Demo", dir)
            File(projectFile.parentFile, "Scenes").deleteRecursively()
            val report = service.validate(projectFile.path)
            assertTrue(!report.isValid)
            assertFailsWith<CliException> { service.run(projectFile.path, null, 1, 0.1f) }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun CliService_CreatedProjectHasOneAssetsFolder() {
        val dir = Files.createTempDirectory("skate-cli").toFile()
        try {
            val projectDir = SkateCliService(out = {}).createProject("Demo", dir).parentFile
            assertTrue(ProjectLayout.duplicateAssetFolders(projectDir).isEmpty())
            assertTrue(File(ProjectLayout.assetsDir(projectDir), "Models/cube.obj").isFile, "copy mode by default")
            assertTrue(File(ProjectLayout.assetsDir(projectDir), "Shaders/shader_3d_default.glsl").isFile)
            assertFalse(File(ProjectLayout.assetsDir(projectDir), "EngineDefaults").exists())
            assertTrue(File(ProjectLayout.assetsDir(projectDir), ProjectLayout.STRINGS_FILE).isFile)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun CliService_ValidateWarnsAboutASecondAssetsFolder() {
        val dir = Files.createTempDirectory("skate-cli").toFile()
        try {
            val service = SkateCliService(out = {})
            val projectFile = service.createProject("Demo", dir)
            File(projectFile.parentFile, "Scenes/assets").mkdirs()
            val report = service.validate(projectFile.path)
            assertTrue(report.isValid)
            assertTrue(report.warnings.any { it.startsWith("Duplicate assets folder") }, "${report.warnings}")
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun Samples_HaveOneAssetsFolder() {
        val dir = Files.createTempDirectory("skate-cli").toFile()
        try {
            listOf(SkateCliService(out = {}).createSample("tetris", dir), SkateCliService(out = {}).createSample("marble-run", dir), SkateCliService(out = {}).createSample("feature-showcase", dir)).forEach { project ->
                val projectDir = project.parentFile
                assertTrue(ProjectLayout.duplicateAssetFolders(projectDir).isEmpty(), "${projectDir.name}: ${ProjectLayout.duplicateAssetFolders(projectDir)}")
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** TLG-40: `skate pack <project> --stats` packs a sample, then prints its pack index stats (AST-32). */
    @Test
    fun CliService_PackStats_PrintsTheIndexStatsOfAPackedSample() {
        val dir = Files.createTempDirectory("skate-cli").toFile()
        try {
            val project = SkateCliService(out = {}).createSample("tetris", dir)
            val printed = mutableListOf<String>()
            val service = SkateCliService(out = { printed += it })
            val bin = service.pack(project.path)
            val stats = service.packStats(bin, runs = 3)
            assertTrue(stats.entries > 0, "the packed sample has entries")
            assertEquals(bin.length(), stats.packBytes)
            assertTrue(stats.atlasBytes in 1 until bin.length(), "the atlas is the head of the pack: ${stats.atlasBytes}")
            assertTrue(stats.coldDecodeMs >= 0.0 && stats.warmDecodeMs >= 0.0)
            assertEquals(stats.format(), printed.last())
            assertTrue(printed.last().startsWith("pack index: ${stats.entries} entries"), printed.last())
            assertFailsWith<CliException> { service.packStats(File(dir, "missing.bin")) }

            val code = runCli(listOf("pack", project.path, "--stats"))
            assertEquals(0, code, "the command succeeds")
        } finally {
            dir.deleteRecursively()
        }
    }
}
