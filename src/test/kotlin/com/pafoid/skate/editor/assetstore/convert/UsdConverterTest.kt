package com.pafoid.skate.editor.assetstore.convert

import com.pafoid.skate.editor.assetstore.CancelToken
import com.pafoid.skate.editor.tools.external.BlenderInstall
import com.pafoid.skate.editor.tools.external.BlenderSource
import com.pafoid.skate.editor.tools.external.BlenderVersion
import com.pafoid.skate.editor.tools.external.ProcessResult
import com.pafoid.skate.editor.tools.external.ProcessRunner
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.Duration
import com.pafoid.skate.editor.tools.external.CancelToken as ProcessCancelToken

/** AST-16e: USD → glTF through headless Blender, with a fake process runner standing in for Blender. */
class UsdConverterTest {
    @TempDir
    lateinit var tmp: File

    private val blenderExe by lazy { File(tmp, "blender/blender.exe") }
    private val script by lazy { File(tmp, "skate_usd_to_gltf.py").apply { writeText("# script") } }
    private val input by lazy { File(tmp, "staging/simready_usd/soap.usd").apply { parentFile.mkdirs(); writeText("#usda 1.0") } }
    private val outDir by lazy { File(tmp, "staging/skate_gltf") }

    private val report = """
        {"blender":"4.2.3","main":"soap.gltf","meshes":1,
         "simplifiedMaterials":[{"material":"soap_mat","nodes":["OmniPBR"]}],
         "missingImages":["Textures/t_missing.png"],"outputs":["soap.gltf"],"extra":"ignored"}
    """.trimIndent()

    /** Plays Blender: reads the arguments file and writes [files] into its `out_dir`, then exits with [result]. */
    private inner class FakeBlender(
        private val files: Map<String, String> = mapOf("report.json" to report, "soap.gltf" to "{}", "soap.bin" to "b", "textures/t_alb.png" to "p"),
        private val result: ProcessResult = ProcessResult(0, listOf("Blender 4.2.3", "done")),
        private val untilCancelled: Boolean = false,
    ) : ProcessRunner {
        val commands = ArrayList<List<String>>()
        var arguments: Map<String, String> = emptyMap()
        var workingDir: File? = null
        var timeout: Duration? = null

        override fun run(command: List<String>, workingDir: File?, timeout: Duration, cancel: ProcessCancelToken, onLine: (String) -> Unit): ProcessResult {
            commands += command
            this.workingDir = workingDir
            this.timeout = timeout
            arguments = Json.parseToJsonElement(File(command.last()).readText()).jsonObject.mapValues { it.value.jsonPrimitive.content }
            if (untilCancelled) {
                val deadline = System.nanoTime() + 5_000_000_000L
                while (!cancel.isCancelled && System.nanoTime() < deadline) Thread.sleep(10)
                return ProcessResult(-1, listOf("killed"), cancelled = cancel.isCancelled)
            }
            val out = File(arguments.getValue("out_dir"))
            files.forEach { (path, text) -> File(out, path).apply { parentFile.mkdirs(); writeText(text) } }
            return result
        }
    }

    private fun install() = BlenderInstall(blenderExe, BlenderVersion(4, 2, 3), BlenderSource.SETTING)

    private fun converter(runner: ProcessRunner, blender: BlenderInstall? = install()) =
        BlenderUsdConverter(runner, { blender }, { script }, timeout = Duration.ofSeconds(30))

    @Test
    fun Run_StartsBlenderSafely_AndCollectsTheGltfWithItsFiles() {
        val blender = FakeBlender()

        val result = converter(blender).run(input, outDir, "soap", CancelToken())

        val command = blender.commands.single()
        assertEquals(
            listOf(blenderExe.path, "-b", "--factory-startup", "--python-exit-code", "1", "--python", script.path, "--"),
            command.dropLast(1),
        )
        assertFalse(command.any { it == "-y" || it == "--enable-autoexec" }, "never runs scripts inside a .blend")
        val argsFile = File(command.last())
        assertEquals(File(tmp, "staging/skate_gltf.args.json").canonicalFile, argsFile.canonicalFile, "next to the output, not inside it")
        assertEquals(input.absolutePath, blender.arguments["input"])
        assertEquals(outDir.absolutePath, blender.arguments["out_dir"])
        assertEquals("soap", blender.arguments["name"])
        assertEquals(outDir.parentFile.canonicalFile, blender.workingDir!!.canonicalFile)
        assertEquals(Duration.ofSeconds(30), blender.timeout)

        result as ConversionResult.Converted
        assertEquals("soap.gltf", result.main)
        assertEquals(listOf("soap.bin", "soap.gltf", "textures/t_alb.png"), result.outputs, "sorted, without report.json")
        assertEquals("Blender 4.2.3", result.tool)
        assertEquals(
            listOf(
                "Material 'soap_mat' has no USD preview surface Skate can read; it imports with default PBR values",
                "Missing texture: Textures/t_missing.png",
            ),
            result.warnings,
        )
    }

    @Test
    fun Run_EmptiesAStaleOutputFolderFirst() {
        File(outDir, "old.gltf").apply { parentFile.mkdirs(); writeText("old") }

        val result = converter(FakeBlender()).run(input, outDir, "soap", CancelToken()) as ConversionResult.Converted

        assertFalse("old.gltf" in result.outputs)
        assertFalse(File(outDir, "old.gltf").exists())
    }

    @Test
    fun Run_WithoutBlender_OrInput_FailsWithoutStartingAProcess() {
        val blender = FakeBlender()
        val noBlender = converter(blender, blender = null)
        assertFalse(noBlender.isAvailable())
        assertEquals(ConversionResult.Failed(BlenderUsdConverter.NEEDS_BLENDER), noBlender.run(input, outDir, "soap", CancelToken()))

        val missing = converter(blender).run(File(tmp, "nope.usd"), outDir, "soap", CancelToken())
        assertEquals(ConversionResult.Failed("USD file not found: nope.usd"), missing)
        assertTrue(blender.commands.isEmpty())
        assertTrue(converter(blender).isAvailable())
    }

    @Test
    fun Run_BlenderErrors_AreFailuresWithTheLogTail() {
        val log = listOf("Read USD", "Traceback (most recent call last):", "RuntimeError: bad prim")
        val crashed = converter(FakeBlender(result = ProcessResult(1, log))).run(input, outDir, "soap", CancelToken())
        assertEquals(ConversionResult.Failed("Blender exited with code 1", log.joinToString("\n")), crashed)

        val slow = converter(FakeBlender(result = ProcessResult(-1, listOf("…"), timedOut = true))).run(input, outDir, "soap", CancelToken())
        assertEquals("Blender timed out after 30 s", (slow as ConversionResult.Failed).message)
    }

    @Test
    fun Run_MissingReportOrGltf_IsAFailure() {
        val noReport = converter(FakeBlender(files = mapOf("soap.gltf" to "{}"))).run(input, outDir, "soap", CancelToken())
        assertEquals("Blender wrote no conversion report", (noReport as ConversionResult.Failed).message)

        val noGltf = converter(FakeBlender(files = mapOf("report.json" to report, "other.gltf" to "{}"))).run(input, outDir, "soap", CancelToken())
        assertEquals("Blender produced no soap.gltf", (noGltf as ConversionResult.Failed).message)

        val empty = converter(FakeBlender(files = mapOf("report.json" to report, "soap.gltf" to ""))).run(input, outDir, "soap", CancelToken())
        assertEquals("Blender produced no soap.gltf", (empty as ConversionResult.Failed).message)
    }

    @Test
    fun Run_CancellingTheImport_StopsBlender() {
        val cancel = CancelToken()
        val blender = FakeBlender(untilCancelled = true)
        Thread { Thread.sleep(50); cancel.cancel() }.start()

        val result = converter(blender).run(input, outDir, "soap", cancel)

        assertEquals(ConversionResult.Failed("Conversion cancelled"), result)
    }

    @Test
    fun Report_DecodesWithDefaults_AndHasNoWarningsWhenClean() {
        val clean = UsdConversionReport.decode("""{"blender":"4.3.0","main":"a.gltf"}""")
        assertEquals("4.3.0", clean.blender)
        assertTrue(clean.warnings().isEmpty())
        assertTrue(UsdConverter.isUsd("a/b.USDZ") && UsdConverter.isUsd("x.usda") && !UsdConverter.isUsd("x.gltf"))
    }

    @Test
    fun BundledScript_IsExtracted() {
        val file = BlenderUsdConverter.extractScript()
        assertTrue(file.isFile && file.length() > 0)
        assertTrue(file.readText().contains("import bpy"))
    }
}
