package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.export.android.ApkSigning
import com.pafoid.skate.engine.export.android.ApkTools
import com.pafoid.skate.engine.export.android.PlayListing
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.ExportCancellation
import com.pafoid.skate.engine.utils.ExportDetail
import com.pafoid.skate.engine.utils.ExportFailure
import com.pafoid.skate.engine.utils.ExportNotice
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportStep
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.ExportWarning
import com.pafoid.skate.engine.utils.GameJarSearch
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

class AndroidExportTest {
    @TempDir
    lateinit var dir: File

    private val logger = mockk<LoggerService>(relaxed = true)

    private fun project(name: String = "My Game", android: AndroidSettings = AndroidSettings()): Project {
        val folder = File(dir, "project").apply { mkdirs() }
        return Project(name = name, version = "1.2.3", projectPath = File(folder, "p.skateproject").path, defaultScene = "Main.scene", scenesPath = emptyList())
            .apply { this.android = android }
    }

    private fun sdk() = File(dir, "sdk").apply { mkdirs() }

    @Test
    fun SdkDir_UsesThePreference_ElseTheEnvironment() {
        val sdk = sdk()
        assertEquals(sdk, AndroidExport.sdkDir(sdk.path) { null })
        assertNull(AndroidExport.sdkDir(File(dir, "missing").path) { sdk.path }, "a set preference is not silently replaced")
        assertEquals(sdk, AndroidExport.sdkDir("  ") { if (it == "ANDROID_HOME") sdk.path else null })
        assertEquals(AndroidExport.SDK_SEARCH, AndroidExport.sdkSearched(null))
        assertEquals("C:/sdk", AndroidExport.sdkSearched(" C:/sdk "))
    }

    @Test
    fun App_TakesTheProjectsNameVersion_AndPackageIdOrTheDefault() {
        val app = AndroidExport.app(project())
        assertEquals("com.skate.mygame", app.packageId)
        assertEquals("My Game", app.label)
        assertEquals(10203, app.versionCode)
        assertEquals("1.2.3", app.versionName)
        assertEquals("com.studio.game", AndroidExport.app(project(android = AndroidSettings(packageId = " com.studio.game "))).packageId)
        assertEquals("My Game.apk", AndroidExport.apkName(project()))
    }

    @Test
    fun Signing_IsTheDebugKeystore_UnlessTheProjectHasOne() {
        assertEquals(ApkSigning.DEBUG_ALIAS, AndroidExport.signing(project(), null).alias)

        val p = project(android = AndroidSettings(keystorePath = "keys/release.jks", keyAlias = "upload"))
        assertEquals(File(p.getProjectDirectory(), "keys/release.jks"), AndroidExport.keystoreFile(p), "relative to the project")
        val signing = AndroidExport.signing(p, KeystorePasswords("store".toCharArray(), "key".toCharArray()))
        assertEquals("upload", signing.alias)
        assertArrayEquals("store".toCharArray(), signing.storePassword)
        assertArrayEquals("key".toCharArray(), signing.keyPassword)

        assertTrue(
            assertThrows<IOException> { AndroidExport.signing(p, null) }
                .message.orFail().contains(ApkTools.STORE_PASSWORD_ENV),
        )
        val noAlias = project(android = AndroidSettings(keystorePath = "keys/release.jks"))
        assertTrue(
            assertThrows<IOException> { AndroidExport.signing(noAlias, KeystorePasswords("x".toCharArray())) }
                .message.orFail().contains("alias"),
        )
    }

    @Test
    fun KeystorePasswords_FromTheEnvironment_KeyDefaultsToTheStores() {
        assertNull(KeystorePasswords.fromEnvironment { null })
        val same = KeystorePasswords.fromEnvironment { if (it == ApkTools.STORE_PASSWORD_ENV) "s" else null }.orFail()
        assertArrayEquals("s".toCharArray(), same.key)
        val environment = mapOf(ApkTools.STORE_PASSWORD_ENV to "s", ApkTools.KEY_PASSWORD_ENV to "k")
        val own = KeystorePasswords.fromEnvironment { environment[it] }.orFail()
        assertArrayEquals("k".toCharArray(), own.key)
    }

    private fun packed(): ExportResult {
        val out = File(dir, "out").apply { mkdirs() }
        File(out, "game.bin").writeText("pack")
        return ExportResult(out, assetCount = 3, packedBytes = 4)
    }

    private fun template() = File(dir, "skate-player.apk").apply { writeText("apk") }

    @Test
    fun Packaging_BuildsTheApkFromTheTemplateAndPack_IntoTheOutputFolder() {
        val calls = mutableListOf<List<Any>>()
        val builder = ApkBuilder { template, pack, app, signing, output, sdk ->
            calls += listOf(template, pack, app.packageId, signing.alias, output.name, sdk)
            output.apply { writeText("signed") }
        }
        val progress = mutableListOf<ExportStep>()
        val packed = packed()
        val result = AndroidPackaging(builder, { GameJarSearch(template(), emptyList()) }) { null }
            .assemble(
                AndroidBuild(project(), packed, sdk().path, null),
                logger,
            ) { p: ExportProgress -> progress += p.step }

        assertTrue(result.success, "$result")
        assertEquals(File(packed.outputDir, "My Game.apk"), result.launcher)
        val bin = File(packed.outputDir, "game.bin")
        assertEquals(
            listOf(template(), bin, "com.skate.mygame", ApkSigning.DEBUG_ALIAS, "My Game.apk", sdk()),
            calls.single(),
        )
        assertEquals(3, result.assetCount)
        assertEquals(listOf(ExportStep.ASSEMBLING_APK, ExportStep.DONE), progress)
    }

    @Test
    fun Packaging_CancelledWhileBuilding_KeepsThePreviousApk() {
        val packed = packed()
        val previous = File(packed.outputDir, "My Game.apk").apply { writeText("previous") }
        val cancellation = ExportCancellation()
        val builder = ApkBuilder { _, _, _, _, output, _ ->
            cancellation.cancel()
            output.apply { writeText("new") }
        }
        val result = AndroidPackaging(builder, { GameJarSearch(template(), emptyList()) }) { null }
            .assemble(AndroidBuild(project(), packed, sdk().path, null), logger, cancellation)

        assertTrue(result.cancelled, "$result")
        assertEquals("previous", previous.readText())
        assertEquals(setOf("game.bin", "My Game.apk"), packed.outputDir.list().orEmpty().toSet())
    }

    @Test
    fun Packaging_KeepsTheTemplatesIcon_WithAWarning_WhenItHasNoNamedLauncherIcon() {
        val icons = mutableListOf<ByteArray?>()
        val builder = ApkBuilder { _, _, app, _, output, _ -> icons += app.icon; output.apply { writeText("signed") } }
        val shortened = File(dir, "shortened.apk").also { apk ->
            java.util.zip.ZipOutputStream(apk.outputStream()).use { it.putNextEntry(java.util.zip.ZipEntry("res/9w.png")); it.closeEntry() }
        }
        val p = project()
        File(p.getProjectDirectory(), "icon.png").writeBytes(byteArrayOf(1, 2, 3))
        p.iconPath = "icon.png"
        val result = AndroidPackaging(builder, { GameJarSearch(shortened, emptyList()) }) { null }
            .assemble(AndroidBuild(p, packed(), sdk().path, null), logger)

        assertTrue(result.success, "$result")
        assertNull(icons.single())
        assertEquals(listOf(ExportNotice(ExportWarning.ANDROID_ICON_NOT_APPLIED, listOf(shortened.path))), result.warnings)

        val named = File(dir, "named.apk").also { apk ->
            java.util.zip.ZipOutputStream(apk.outputStream()).use { it.putNextEntry(java.util.zip.ZipEntry("res/mipmap-mdpi/ic_launcher.png")); it.closeEntry() }
        }
        AndroidPackaging(builder, { GameJarSearch(named, emptyList()) }) { null }
            .assemble(AndroidBuild(p, packed(), sdk().path, null), logger)
        assertArrayEquals(byteArrayOf(1, 2, 3), icons.last())
    }

    @Test
    fun Packaging_AppliesTheProjectIcon_ToAReleaseTemplateWithShortenedResourcePaths() {
        val icons = mutableListOf<ByteArray?>()
        val builder = ApkBuilder { _, _, app, _, output, _ -> icons += app.icon; output.apply { writeText("signed") } }
        val arsc = checkNotNull(javaClass.getResourceAsStream("/export/android/player-release.arsc")).use { it.readBytes() }
        val release = File(dir, "player-release.apk").also { apk ->
            java.util.zip.ZipOutputStream(apk.outputStream()).use { zip ->
                for ((name, bytes) in listOf("resources.arsc" to arsc, "res/yn.png" to byteArrayOf(9))) {
                    zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(bytes); zip.closeEntry()
                }
            }
        }
        val p = project()
        File(p.getProjectDirectory(), "icon.png").writeBytes(byteArrayOf(1, 2, 3))
        p.iconPath = "icon.png"
        val result = AndroidPackaging(builder, { GameJarSearch(release, emptyList()) }) { null }
            .assemble(AndroidBuild(p, packed(), sdk().path, null), logger)

        assertTrue(result.success, "$result")
        assertArrayEquals(byteArrayOf(1, 2, 3), icons.single())
        assertTrue(result.warnings.none { it.warning == ExportWarning.ANDROID_ICON_NOT_APPLIED }, "${result.warnings}")
    }

    @Test
    fun Packaging_FailsWithADetail_WithoutSdkTemplateOrWhenTheToolsFail() {
        val never = ApkBuilder { _, _, _, _, _, _ -> error("not called") }
        val noSdk = AndroidPackaging(never, { GameJarSearch(template(), emptyList()) }) { null }
            .assemble(AndroidBuild(project(), packed(), File(dir, "nowhere").path, null), logger)
        assertEquals(ExportFailure.ANDROID_FAILED, noSdk.failure)
        assertEquals(ExportDetail.ANDROID_SDK_MISSING, noSdk.detail)

        val searched = File(dir, "libs")
        val noTemplate = AndroidPackaging(never, { GameJarSearch(null, listOf(searched)) }) { null }
            .assemble(AndroidBuild(project(), packed(), sdk().path, null), logger)
        assertEquals(ExportDetail.ANDROID_TEMPLATE_MISSING, noTemplate.detail)
        assertEquals(listOf(searched.path), noTemplate.detailArgs)

        val broken = ApkBuilder { _, _, _, _, _, _ -> throw IOException("apksigner failed (exit 1)") }
        val failed = AndroidPackaging(broken, { GameJarSearch(template(), emptyList()) }) { null }
            .assemble(AndroidBuild(project(), packed(), sdk().path, null), logger)
        assertEquals(ExportDetail.ANDROID_FAILED, failed.detail)
        assertEquals(listOf("apksigner failed (exit 1)"), failed.detailArgs)
        assertNull(failed.launcher)
    }

    private fun uploadProject(): Project {
        val p = project(android = AndroidSettings(keystorePath = "upload.p12", keyAlias = "upload"))
        File(p.getProjectDirectory(), "upload.p12").writeText("p12")
        return p
    }

    private fun png(size: Int): ByteArray {
        val image = java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        return java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(image, "png", it) }.toByteArray()
    }

    @Test
    fun BundleSigning_RefusesTheDebugKeystore_InEveryForm() {
        val debug = File(dir, "debug.keystore").apply { writeText("debug") }
        assertTrue(AndroidExport.usesDebugKeystore(project(), debug), "no project keystore signs with the debug one")
        val refused = assertThrows<AndroidExportException> { AndroidExport.bundleSigning(project(), null, debug) }
        assertEquals(ExportDetail.ANDROID_BUNDLE_DEBUG_KEYSTORE, refused.detail)
        assertEquals(emptyList<String>(), refused.args)
        val pointsAtDebug = project(android = AndroidSettings(keystorePath = debug.path, keyAlias = "mykey"))
        assertTrue(AndroidExport.usesDebugKeystore(pointsAtDebug, debug), "the debug keystore chosen as the project's")
        assertTrue(AndroidExport.usesDebugKeystore(project(android = AndroidSettings(keystorePath = "other.jks", keyAlias = ApkSigning.DEBUG_ALIAS)), debug))

        val upload = uploadProject()
        assertEquals(false, AndroidExport.usesDebugKeystore(upload, debug))
        assertEquals("upload", AndroidExport.bundleSigning(upload, KeystorePasswords("s".toCharArray()), debug).alias)
    }

    @Test
    fun Packaging_AppBundle_BuildsTheAab_AndWritesThePlayListingIcon() {
        val bundleTemplate = File(dir, "skate-player.aab").also { aab ->
            java.util.zip.ZipOutputStream(aab.outputStream()).use { it.putNextEntry(java.util.zip.ZipEntry("base/res/mipmap-mdpi/ic_launcher.png")); it.closeEntry() }
        }
        val calls = mutableListOf<List<Any?>>()
        val bundles = BundleBuilder { template, pack, app, signing, output, _ ->
            calls += listOf(template, pack.name, signing.alias, app.icon != null)
            output.apply { writeText("aab") }
        }
        val never = ApkBuilder { _, _, _, _, _, _ -> error("no APK for a bundle") }
        val packaging = AndroidPackaging(never, { GameJarSearch(template(), emptyList()) }, bundles, { GameJarSearch(bundleTemplate, emptyList()) }, { File(dir, "debug.keystore") }) { null }
        val p = uploadProject()
        File(p.getProjectDirectory(), "icon.png").writeBytes(png(64))
        p.iconPath = "icon.png"
        val packed = packed()
        val result = packaging
            .assemble(
                AndroidBuild(p, packed, sdk().path, KeystorePasswords("s".toCharArray()), AndroidFormat.AAB),
                logger,
            )

        assertTrue(result.success, "$result")
        assertEquals(File(packed.outputDir, "My Game.aab"), result.launcher)
        assertEquals(listOf(bundleTemplate, "game.bin", "upload", true), calls.single())
        val icon = javax.imageio.ImageIO.read(File(packed.outputDir, AndroidExport.playIconName(p)))
        assertEquals(PlayListing.ICON_SIZE, icon.width)
        assertEquals(PlayListing.ICON_SIZE, icon.height)
    }

    @Test
    fun Packaging_AppBundle_FailsWithoutAnUploadKeyOrABundleTemplate() {
        val never = BundleBuilder { _, _, _, _, _, _ -> error("not called") }
        val apk = ApkBuilder { _, _, _, _, _, _ -> error("not called") }
        val searched = File(dir, "libs")
        val packaging = AndroidPackaging(apk, { GameJarSearch(template(), emptyList()) }, never, { GameJarSearch(null, listOf(searched)) }, { File(dir, "debug.keystore") }) { null }

        val debug = packaging.assemble(AndroidBuild(project(), packed(), sdk().path, null, AndroidFormat.AAB), logger)
        assertEquals(ExportFailure.ANDROID_FAILED, debug.failure)
        assertEquals(ExportDetail.ANDROID_BUNDLE_DEBUG_KEYSTORE, debug.detail)
        assertEquals(emptyList<String>(), debug.detailArgs)

        val passwords = KeystorePasswords("s".toCharArray())
        val noTemplate = packaging
            .assemble(AndroidBuild(uploadProject(), packed(), sdk().path, passwords, AndroidFormat.AAB), logger)
        assertEquals(ExportFailure.ANDROID_FAILED, noTemplate.failure)
        assertEquals(ExportDetail.ANDROID_BUNDLE_TEMPLATE_MISSING, noTemplate.detail)
        assertEquals(listOf(searched.path), noTemplate.detailArgs)
    }

    @Test
    fun Wizard_AppBundle_AsksForAnUploadKey_AndIsRemembered() {
        val p = project()
        val debug = File(dir, "debug.keystore")
        val ready = ExportWizard.AndroidReadiness(sdk(), template(), debugKeystore = debug)
        val memory = object : ExportMemory {
            var saved: ExportPreferences? = null
            override fun recall(projectPath: String) = saved
            override fun remember(projectPath: String, preferences: ExportPreferences) { saved = preferences }
        }
        val w = ExportWizard(memory).also { it.load(p, emptyList()) }
        w.target = ExportTarget.ANDROID
        assertEquals(emptyList<ExportWizard.Issue>(), w.issues(p, null, android = ready), "the debug keystore is fine for an APK")
        w.androidFormat = AndroidFormat.AAB
        assertEquals(listOf(ExportWizard.Issue.ANDROID_DEBUG_KEYSTORE), w.issues(p, null, android = ready))
        val upload = uploadProject()
        assertEquals(emptyList<ExportWizard.Issue>(), w.issues(upload, null, android = ready.copy(hasPasswords = true)))

        w.remember()
        assertEquals(AndroidFormat.AAB, memory.saved.orFail().androidFormat)
        val reopened = ExportWizard(memory).also { it.load(p, emptyList()) }
        assertEquals(AndroidFormat.AAB, reopened.androidFormat)

        val out = File(dir, "out")
        w.start()
        w.onFinished(ExportResult(out, launcher = File(out, "Game.aab")))
        assertEquals(File(out, "Game.aab"), w.exportedBundle)
        assertNull(w.exportedApk, "a bundle can't be installed with adb")
        assertTrue(!w.canInstall())
    }

    @Test
    fun Adb_InstallsWithReplace_OnTheChosenDevice() {
        val sdk = sdk()
        val tools = File(sdk, "platform-tools").apply { mkdirs() }
        val adb = File(tools, "adb").apply { writeText("") }
        val apk = File(dir, "game.apk").apply { writeText("apk") }
        val commands = mutableListOf<List<String>>()
        val installer = AdbInstaller { commands += it; 0 to "Performing Streamed Install\nSuccess\n" }

        assertEquals(adb, installer.adb(sdk))
        assertEquals("Performing Streamed Install\nSuccess", installer.install(sdk, apk))
        installer.install(sdk, apk, "emulator-5554")
        assertEquals(listOf(adb.path, "install", "-r", apk.path), commands[0])
        assertEquals(listOf(adb.path, "-s", "emulator-5554", "install", "-r", apk.path), commands[1])

        val exe = File(tools, "adb.exe").apply { writeText("") }
        assertEquals(exe, installer.adb(sdk), "Windows' adb.exe first")
    }

    @Test
    fun Adb_ReportsAFailedInstall_AMissingApkAndAMissingAdb() {
        val sdk = sdk()
        val apk = File(dir, "game.apk").apply { writeText("apk") }
        val untouched = AdbInstaller { error("not run") }
        assertTrue(
            assertThrows<IOException> { untouched.install(sdk, apk) }.message.orFail().contains("platform-tools"),
        )
        File(sdk, "platform-tools").mkdirs()
        File(sdk, "platform-tools/adb").writeText("")
        assertTrue(
            assertThrows<IOException> { untouched.install(sdk, File(dir, "none.apk")) }
                .message.orFail().contains("none.apk"),
        )

        val noDevice = AdbInstaller { 1 to "adb: no devices/emulators found" }
        assertTrue(assertThrows<IOException> { noDevice.install(sdk, apk) }.message.orFail().contains("no devices"))
        val refused = AdbInstaller { 0 to "Performing Streamed Install\nFailure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]" }
        assertTrue(
            assertThrows<IOException> { refused.install(sdk, apk) }
                .message.orFail().contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE"),
        )
    }

    @Test
    fun ExportedApk_IsTheLaunchersApk_OnlyAfterASuccessfulExport() {
        val w = ExportWizard()
        val out = File(dir, "out")
        w.start()
        w.onFinished(ExportResult(out, launcher = File(out, "run-game.bat")))
        assertNull(w.exportedApk)
        w.start()
        val apk = File(out, "Game.apk")
        w.onFinished(ExportResult(out, launcher = apk))
        assertSame(apk, w.exportedApk)
        assertTrue(w.canInstall())

        w.onInstallStarted()
        assertTrue(w.isBusy)
        assertTrue(!w.canInstall())
        w.onInstallFinished(false, "no devices")
        assertEquals(ExportWizard.InstallPhase.FAILED, w.installPhase)
        assertEquals("no devices", w.installMessage)
        w.reset()
        assertEquals(ExportWizard.InstallPhase.IDLE, w.installPhase)
        assertNull(w.exportedApk)
    }

    @Test
    fun Wizard_AndroidIssues_BlockTheExportUntilTheMachineAndProjectAreReady() {
        val p = project()
        val w = ExportWizard().also { it.load(p, emptyList()) }
        val template = template()
        val ready = ExportWizard.AndroidReadiness(sdk(), template)
        w.target = ExportTarget.ANDROID
        assertEquals(emptyList<ExportWizard.Issue>(), w.issues(p, null, android = ready), "no game jar needed")
        assertTrue(w.canStart(p, null, android = ready))

        val missing = w.issues(p, null, android = ExportWizard.AndroidReadiness(null, null))
        assertEquals(listOf(ExportWizard.Issue.ANDROID_SDK_MISSING, ExportWizard.Issue.ANDROID_TEMPLATE_MISSING), missing)

        p.android = AndroidSettings(packageId = "game")
        assertEquals(listOf(ExportWizard.Issue.ANDROID_APP_INVALID), w.issues(p, null, android = ready))

        p.android = AndroidSettings(keystorePath = "release.jks")
        assertEquals(
            listOf(ExportWizard.Issue.ANDROID_KEY_ALIAS_MISSING, ExportWizard.Issue.ANDROID_KEYSTORE_MISSING, ExportWizard.Issue.ANDROID_PASSWORD_MISSING),
            w.issues(p, null, android = ready),
        )
        File(p.getProjectDirectory(), "release.jks").writeText("jks")
        p.android = AndroidSettings(keystorePath = "release.jks", keyAlias = "upload")
        assertEquals(emptyList<ExportWizard.Issue>(), w.issues(p, null, android = ready.copy(hasPasswords = true)))

        w.target = ExportTarget.PACK_ONLY
        assertEquals(emptyList<ExportWizard.Issue>(), w.issues(p, null, android = ExportWizard.AndroidReadiness(null, null)), "only for Android")
    }
}
