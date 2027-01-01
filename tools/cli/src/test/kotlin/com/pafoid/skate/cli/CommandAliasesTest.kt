package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.templates.NewProjectSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommandAliasesTest {
    private val dir = Files.createTempDirectory("skate-cli").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun tearDown() {
        runCatching { dir.deleteRecursively() }
    }

    private fun json(line: String): JsonObject = Json.parseToJsonElement(line).jsonObject

    @Test
    fun Aliases_MapToTheirOperations() {
        assertEquals("project.create", CliCommand.Create("A", "x").requiredOperation().op)
        assertEquals("project.validate", CliCommand.Validate("p").requiredOperation().op)
        assertEquals("project.pack", CliCommand.Pack("p").requiredOperation().op)
        assertEquals("scene.run", CliCommand.Run("p", null, 1, 0.1f).requiredOperation().op)
        val online = CliCommand.Run("p", null, 1, 0.1f, clients = 2, latencyMs = 30, loss = 0.25f)
            .requiredOperation().args
        val values = listOf("clients", "latencyMs", "loss").map { online.getValue(it).jsonPrimitive.content }
        assertEquals(listOf("2", "30", "0.25"), values)
        assertNull(CliCommand.Run("p", null, 1, 0.1f).requiredOperation().args["clients"], "offline by default")
        val export = CliCommand.Export("p", "out").requiredOperation()
        assertEquals("project.export", export.op)
        val target = export.args.getValue("target").jsonPrimitive.content
        assertEquals(ExportTarget.PACK_ONLY.name, target, "pack only by default, as before")
        assertEquals(File("out").absolutePath, export.args.getValue("outputDir").jsonPrimitive.content)
        assertNull(export.args["androidSdk"], "no SDK option: the operation finds the SDK")
        val android = CliCommand.Export("p", "out", ExportTarget.ANDROID, "sdk").requiredOperation().args
        assertEquals(ExportTarget.ANDROID.name, android.getValue("target").jsonPrimitive.content)
        assertEquals(File("sdk").absolutePath, android.getValue("androidSdk").jsonPrimitive.content)
        assertNull(android["androidFormat"], "an APK unless --bundle")
        val bundle = CliCommand.Export("p", "out", ExportTarget.ANDROID, bundle = true).requiredOperation().args
        val format = bundle.getValue("androidFormat").jsonPrimitive.content
        assertEquals("AAB", format, "--bundle: the App Bundle for Google Play")
        assertNull(CliCommand.Create("A", "x").requiredOperation().project, "create runs on a session with no project")
        assertNull(CliCommand.Ops().operationCall())

        val sample = CliCommand.Sample(dir.path, "falling-blocks").requiredOperation().args
        assertEquals("falling-blocks", sample.getValue("template").jsonPrimitive.content)
        val copied = sample.getValue("copyEngineDefaults").jsonPrimitive.boolean
        assertFalse(copied, "samples reference the engine defaults")
    }

    @Test
    fun CreateArgs_CarryEverySetting() {
        val settings = NewProjectSettings(
            template = "falling-blocks", targetFps = 30, includeAiFiles = true, versionControl = true,
            splashImage = File("s.png"),
        )
        val args = createArgs("Demo", dir, settings)
        assertEquals(dir.absolutePath, args.getValue("folder").jsonPrimitive.content)
        assertEquals(30, args.getValue("targetFps").jsonPrimitive.int)
        assertTrue(args.getValue("includeAiFiles").jsonPrimitive.boolean)
        assertTrue(args.getValue("versionControl").jsonPrimitive.boolean)
        assertEquals("s.png", args.getValue("splashImage").jsonPrimitive.content)
        assertEquals(settings.physicsBackend.name, args.getValue("physicsBackend").jsonPrimitive.content)
    }

    @Test
    fun CreatedProject_ValidatesAndRunsHeadless() {
        assertEquals(0, runner.call(CliCommand.Create("Demo", dir.path).requiredOperation()), err.joinToString())
        val projectFile = File(json(out.first()).getValue("projectFile").jsonPrimitive.content)
        assertTrue(projectFile.isFile)
        assertTrue(ProjectLayout.duplicateAssetFolders(projectFile.parentFile).isEmpty())
        assertTrue(File(ProjectLayout.assetsDir(projectFile.parentFile), "Models/cube.obj").isFile, "copy mode by default")

        out.clear()
        assertEquals(0, runner.validate(projectFile.path), err.joinToString())
        assertEquals(0, runner.validate(projectFile.parent), "a folder works too")
        assertTrue(out.any { it.startsWith("Project is valid") }, out.joinToString())

        out.clear()
        val run = CliCommand.Run(projectFile.path, null, 5, 0.1f).requiredOperation()
        assertEquals(0, runner.call(run), err.joinToString())
        val stats = json(out.single())
        assertEquals("MainScene", stats.getValue("scene").jsonPrimitive.content)
        assertEquals(5, stats.getValue("frames").jsonPrimitive.int)
        assertEquals(0.5, stats.getValue("simulatedSeconds").jsonPrimitive.double, 1e-4)

        val again = CliCommand.Create("Demo", dir.path).requiredOperation()
        assertEquals(1, runner.call(again), "an existing project folder is refused")
        assertFailsWith<OpFailure> { TestProjects.create("Demo", dir) }
    }

    @Test
    fun Validate_ReportsAMissingSceneFolder_AndRunFails() {
        val projectFile = TestProjects.create("Demo", dir)
        File(projectFile.parentFile, "Scenes").deleteRecursively()
        assertEquals(1, runner.validate(projectFile.path))
        assertTrue(out.last() == "Project is invalid", out.joinToString())
        assertEquals(1, runner.call(CliCommand.Run(projectFile.path, null, 1, 0.1f).requiredOperation()))
    }

    @Test
    fun Validate_WarnsAboutASecondAssetsFolder() {
        val projectFile = TestProjects.create("Demo", dir)
        File(projectFile.parentFile, "Scenes/assets").mkdirs()
        assertEquals(0, runner.validate(projectFile.path))
        assertTrue(out.any { it.startsWith("warning: Duplicate assets folder") }, out.joinToString())
    }

    @Test
    fun Validate_AProjectThatDoesNotOpenIsInvalid() {
        assertEquals(1, runner.validate(File(dir, "missing.skateproject").path))
        assertTrue(err.single().startsWith("error: "), err.joinToString())
    }

    @Test
    fun PackStats_PrintsTheIndexStatsOfAPackedSample() {
        val project = TestProjects.sample("falling-blocks", dir)
        val pack = CliCommand.Pack(project.path, stats = true).requiredOperation()
        assertEquals(0, runner.call(pack), err.joinToString())
        val result = json(out.single())
        val bin = File(result.getValue("pack").jsonPrimitive.content)
        assertEquals(ProjectLayout.BUILDS_DIR, bin.parentFile.name)
        assertEquals(bin.length(), result.getValue("bytes").jsonPrimitive.long)
        val index = result.getValue("index").jsonObject
        assertTrue(index.getValue("entries").jsonPrimitive.int > 0, "the packed sample has entries")
        val atlasBytes = index.getValue("atlasBytes").jsonPrimitive.long
        assertTrue(atlasBytes in 1 until bin.length(), "the atlas is the head of the pack")
        assertTrue(index.getValue("summary").jsonPrimitive.content.startsWith("pack index: "), index.toString())
        assertEquals(0, runCli(listOf("pack", project.path, "--stats")), "the command succeeds")
    }
}
