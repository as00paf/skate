package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.ExportOps
import com.pafoid.skate.editor.operations.OpArgs
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.editor.project.AndroidExport
import com.pafoid.skate.editor.project.AndroidFormat
import com.pafoid.skate.editor.project.AndroidPackaging
import com.pafoid.skate.editor.project.BundleBuilder
import com.pafoid.skate.editor.project.KeystorePasswords
import com.pafoid.skate.engine.export.android.AabAssembler
import com.pafoid.skate.engine.export.android.ApkSigning
import com.pafoid.skate.engine.export.android.BundleSigner
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.GameJarSearch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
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

    /** `--bundle` never signs with the debug keystore: a project without an upload key fails before the SDK is looked for. */
    @Test
    fun Export_AndroidBundle_WithoutAnUploadKey_RefusesTheDebugKeystore() {
        val project = TestProjects.create("NoUploadKey", dir)
        val failure = assertFailsWith<OpFailure> {
            TestProjects.call(CliCommand.Export(project.path, File(dir, "out").path, ExportTarget.ANDROID, File(dir, "no-sdk").path, bundle = true))
        }
        assertTrue(failure.message!!.contains("debug keystore"), failure.message)
    }

    /**
     * `skate export --target android --bundle` writes `<name>.aab` signed by jarsigner with the project's upload key (a
     * throwaway keytool key). The CLI's arguments go through `project.export` as the CLI runs it; only what a test JVM
     * cannot give it is injected: the password (the CLI reads it from the environment), the player bundle template
     * (made from the release bundle's `.pb` files under engine-desktop/src/test/resources/export/android) and d8
     * (no scripts to dex).
     */
    @Test
    fun Export_AndroidBundle_WritesAnAabSignedWithTheUploadKey() {
        val signer = assertNotNull(BundleSigner.find(), "the test JVM is a JDK with jarsigner")
        val project = TestProjects.create("BundleGame", dir)
        val keystore = uploadKeystore(File(dir, "keys/upload.p12"))
        val out = File(dir, "out")
        val call = CliArguments.parse(
            listOf("export", project.path, "--out", out.path, "--target", "android", "--bundle", "--android-sdk", File(dir, "sdk").apply { mkdirs() }.path),
        ).operationCall()!!
        val bundles = BundleBuilder { template, pack, app, signing, output, _ ->
            AabAssembler({ _, _ -> emptyList() }, signer::sign).assemble(template, pack, app, signing, output).bundle
        }
        val packaging = AndroidPackaging(
            templateSearch = { GameJarSearch(null, emptyList()) },
            bundleBuilder = bundles,
            bundleTemplateSearch = { GameJarSearch(bundleTemplate(File(dir, "skate-player.aab")), emptyList()) },
            debugKeystore = { File(dir, "debug.keystore") },
        )

        val session = headlessEditorSession(File(call.project!!)) { _, _ -> }
        val result = try {
            session.project.android = AndroidSettings(keystorePath = keystore.path, keyAlias = "upload")
            val parsed = ExportOps.export.parse(OpArgs(ExportOps.export.id, ExportOps.export.params, call.args))
            assertEquals(AndroidFormat.AAB, parsed.androidFormat, "--bundle asks project.export for the App Bundle")
            val args = parsed.copy(keystorePasswords = KeystorePasswords(PASSWORD.toCharArray()), android = packaging)
            assertIs<OpResult.Ok>(ExportOps.export.run(session, args), "the export succeeds").data.jsonObject
        } finally {
            session.close()
        }

        val aab = File(result.getValue("bundle").jsonPrimitive.content)
        assertEquals(File(out, "BundleGame.aab").canonicalFile, aab.canonicalFile, "$result")
        ZipFile(aab).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toSet()
            assertTrue("META-INF/UPLOAD.SF" in names && "META-INF/UPLOAD.RSA" in names, "signed with the upload key: $names")
            assertEquals(ZipEntry.STORED, zip.getEntry("base/assets/game.bin")?.method, "the game's pack, read in place")
        }
        val bin = File(System.getProperty("java.home"), "bin")
        val verify = run(listOf(tool(bin, "jarsigner").path, "-verify", aab.path))
        assertTrue("jar verified" in verify, verify)
    }

    private fun uploadKeystore(file: File): File {
        file.parentFile.mkdirs()
        run(
            listOf(tool(File(System.getProperty("java.home"), "bin"), "keytool").path, "-genkeypair", "-keystore", file.path,
                "-storetype", "PKCS12", "-alias", "upload", "-keyalg", "RSA", "-keysize", "2048", "-validity", "1",
                "-dname", "CN=Skate CLI test upload key", "-storepass:env", "P", "-keypass:env", "P"),
            mapOf("P" to PASSWORD),
        )
        return file
    }

    /** The player's release bundle reduced to what the assembler reads: its manifest, resource table and config. */
    private fun bundleTemplate(file: File): File {
        val fixtures = File("engine-desktop/src/test/resources/export/android")
        ZipOutputStream(file.outputStream()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put("BundleConfig.pb", File(fixtures, "player-bundle-config.pb").readBytes())
            put(AabAssembler.MANIFEST, File(fixtures, "player-bundle-manifest.pb").readBytes())
            put(AabAssembler.RESOURCES, File(fixtures, "player-bundle-resources.pb").readBytes())
            put("base/dex/classes.dex", "dex\n035".toByteArray())
        }
        return file
    }

    private fun tool(bin: File, name: String): File = File(bin, "$name.exe").takeIf { it.isFile } ?: File(bin, name)

    private fun run(command: List<String>, env: Map<String, String> = emptyMap()): String {
        val process = ProcessBuilder(command).redirectErrorStream(true).apply { environment().putAll(env) }.start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(120, TimeUnit.SECONDS), "${command.first()} timed out")
        assertEquals(0, process.exitValue(), output)
        return output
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

    private companion object {
        const val PASSWORD = "skate-cli-test"
    }
}
