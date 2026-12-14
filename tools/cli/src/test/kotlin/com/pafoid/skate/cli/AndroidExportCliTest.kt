package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.project.AndroidExport
import com.pafoid.skate.engine.export.android.ApkSigning
import com.pafoid.skate.engine.utils.ExportTarget
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** `skate export --target android`: headless, through `project.export`, as the editor's Android export. */
class AndroidExportCliTest {

    private val dir: File = Files.createTempDirectory("skate-android-export").toFile()

    @AfterTest
    fun cleanup() {
        dir.deleteRecursively()
    }

    @Test
    fun Export_Android_WithoutTheSdk_FailsAndNamesTheFolder() {
        val project = TestProjects.create("NoSdk", dir)
        val noSdk = File(dir, "no-sdk")
        val failure = assertFailsWith<OpFailure> {
            TestProjects.call(CliCommand.Export(project.path, File(dir, "out").path, ExportTarget.ANDROID, noSdk.path))
        }
        assertTrue(failure.message!!.contains("ANDROID_SDK_MISSING"), failure.message)
        assertTrue(failure.message!!.contains(noSdk.name), failure.message)
    }

    /**
     * The FeatureShowcase becomes an installable APK: aligned, signed with the debug keystore (apksigner verify), the
     * pack stored for in-place reads and the Kotlin scripts as dex. Runs where the Android SDK, the player template
     * (`build.sh android template`) and the debug keystore are installed; skipped elsewhere.
     */
    @Test
    fun Export_Android_FeatureShowcase_WritesAnInstallableApk() {
        val sdk = AndroidExport.sdkDir(null)
        val template = AndroidExport.templateSearch().jar?.takeIf { it.isFile }
        assumeTrue(sdk != null && template != null && ApkSigning.debugKeystore().isFile, "needs the Android SDK, the player template and the debug keystore")
        val project = TestProjects.sample("feature-showcase", File(dir, "src").also(File::mkdirs))
        val out = File(dir, "out")

        val result = TestProjects.call(CliCommand.Export(project.path, out.path, ExportTarget.ANDROID))

        val apk = File(result.getValue("apk").jsonPrimitive.content)
        assertEquals(out.canonicalFile, apk.parentFile.canonicalFile, "$result")
        assertEquals("apk", apk.extension)
        ZipFile(apk).use { zip ->
            assertEquals(ZipEntry.STORED, zip.getEntry("assets/game.bin")?.method, "the player reads the pack in place")
            assertTrue(zip.getEntry("AndroidManifest.xml") != null)
            assertTrue(zip.getEntry("classes.dex") != null, "the player's code")
            val scripts = zip.entries().asSequence().map { it.name }.filter { it.startsWith("assets/skate/scripts/") && it.endsWith(".dex") }.toList()
            assertTrue(scripts.isNotEmpty(), "the showcase's Kotlin scripts as dex")
        }
        val verify = apksignerVerify(sdk!!, apk)
        assertEquals(0, verify.first, verify.second)
    }

    private fun apksignerVerify(sdk: File, apk: File): Pair<Int, String> {
        val jar = File(sdk, "build-tools").listFiles().orEmpty().sortedByDescending { it.name }
            .map { File(it, "lib/apksigner.jar") }.first { it.isFile }
        val java = File(System.getProperty("java.home"), if (File.separatorChar == '\\') "bin/java.exe" else "bin/java")
        val process = ProcessBuilder(java.path, "-jar", jar.path, "verify", apk.path).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(120, TimeUnit.SECONDS), "apksigner verify timed out")
        return process.exitValue() to output
    }
}
