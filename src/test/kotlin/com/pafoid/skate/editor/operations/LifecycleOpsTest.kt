package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.project.AdbInstaller
import com.pafoid.skate.editor.project.AndroidExport
import com.pafoid.skate.editor.project.AndroidFormat
import com.pafoid.skate.editor.project.AndroidPackaging
import com.pafoid.skate.editor.project.ApkBuilder
import com.pafoid.skate.editor.project.BundleBuilder
import com.pafoid.skate.editor.project.KeystorePasswords
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.export.android.ApkSigning
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.ExportFailure
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportStep
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.GameJarSearch
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LifecycleOpsTest {
    private val dir = createTempDirectory("skate-lifecycle-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("First", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val projectDir get() = session.project.getProjectDirectory()

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, vararg args: Pair<String, Any>): OpResult =
        op.invoke(session, JsonObject(args.associate { (k, v) -> k to if (v is Boolean) JsonPrimitive(v) else JsonPrimitive(v.toString()) }))

    private fun ok(op: Operation<*>, vararg args: Pair<String, Any>): JsonObject {
        val result = call(op, *args)
        assertTrue(result is OpResult.Ok, "${op.id}: $result")
        return Json.parseToJsonElement((result as OpResult.Ok).data.toString()).let { it as? JsonObject ?: JsonObject(emptyMap()) }
    }

    private fun failed(op: Operation<*>, vararg args: Pair<String, Any>): String {
        val result = call(op, *args)
        assertTrue(result is OpResult.Failed, "${op.id}: $result")
        return (result as OpResult.Failed).message
    }

    @Test
    fun CreateOpenClose_SwitchTheSessionsProject() {
        val created = ok(ProjectLifecycleOps.create, "name" to "Second", "folder" to dir.path, "template" to EmptyTemplate.ID, "copyEngineDefaults" to false)
        assertEquals("Second", created.getValue("name").jsonPrimitive.content)
        assertEquals("Second", session.project.name)
        assertTrue(File(dir, "Second").isDirectory)

        assertEquals(
            "First",
            ok(ProjectLifecycleOps.open, "path" to projectFile.parentFile.path).getValue("name").jsonPrimitive.content,
        )
        assertEquals(projectFile.absoluteFile, session.projectFile)

        ok(ProjectLifecycleOps.close)
        assertFalse(session.projects.hasProject())
        ok(ProjectLifecycleOps.open, "path" to projectFile.path)
        assertTrue(session.projects.hasProject())
    }

    @Test
    fun CreateAndOpen_ReportBadArguments() {
        assertTrue(failed(ProjectLifecycleOps.create, "name" to "X", "folder" to dir.path, "template" to "nope").contains("Unknown template"))
        assertTrue(failed(ProjectLifecycleOps.create, "name" to "X", "folder" to dir.path, "physicsBackend" to "havok").contains("must be one of"))
        assertTrue(failed(ProjectLifecycleOps.open, "path" to File(dir, "missing").path).contains("not found"))
    }

    @Test
    fun FileOps_CreateRenameMoveDelete_InsideTheProject() {
        ok(ProjectFileOps.create, "path" to "Assets/notes.txt", "content" to "hello")
        assertEquals("hello", File(projectDir, "Assets/notes.txt").readText())

        ok(ProjectFileOps.rename, "path" to "Assets/notes.txt", "newName" to "todo.txt")
        assertTrue(File(projectDir, "Assets/todo.txt").isFile)

        ok(ProjectFileOps.create, "path" to "Assets/Docs", "directory" to true)
        ok(ProjectFileOps.move, "path" to "Assets/todo.txt", "targetDir" to "Assets/Docs")
        val moved = File(projectDir, "Assets/Docs/todo.txt")
        assertTrue(moved.isFile)

        ok(ProjectFileOps.delete, "path" to "Assets/Docs/todo.txt")
        assertFalse(moved.exists())
        assertTrue(session.undo())
        assertTrue(moved.isFile, "undo restores the deleted file")
    }

    @Test
    fun FileDelete_NamesTheUsers_AndOnlyUnusedKeepsAUsedFile() {
        ok(ProjectFileOps.create, "path" to "Assets/used.png", "content" to "x")
        ok(ProjectFileOps.create, "path" to "Assets/wood.skmat", "content" to """{"map":"Assets/used.png"}""")
        val used = File(projectDir, "Assets/used.png")

        val refusal = failed(ProjectFileOps.delete, "path" to "Assets/used.png", "onlyUnused" to true)
        assertTrue("Assets/wood.skmat" in refusal, refusal)
        assertTrue(used.isFile)

        val deleted = ok(ProjectFileOps.delete, "path" to "Assets/used.png")
        assertEquals(listOf("Assets/wood.skmat"), deleted.getValue("usedBy").jsonArray.map { it.jsonPrimitive.content })
        assertFalse(used.exists())
        assertFalse("usedBy" in ok(ProjectFileOps.delete, "path" to "Assets/wood.skmat", "onlyUnused" to true))
    }

    @Test
    fun FileOps_StayInsideTheProject_AndReportFailures() {
        assertTrue(failed(ProjectFileOps.create, "path" to "../outside.txt").contains("not inside the project"))
        assertFalse(File(dir, "outside.txt").exists())
        assertTrue(failed(ProjectFileOps.rename, "path" to "Assets", "newName" to "a/b").contains("plain file name"))
        File(projectDir, "Assets/taken.txt").writeText("x")
        assertTrue(call(ProjectFileOps.create, "path" to "Assets/taken.txt") is OpResult.Failed, "an existing file is not overwritten")
        assertEquals("x", File(projectDir, "Assets/taken.txt").readText())
    }

    @Test
    fun Export_PackOnly_WritesTheGamePack() {
        val out = File(dir, "Export")
        val result = ok(ExportOps.export, "target" to "PACK_ONLY", "outputDir" to out.path)
        assertTrue(File(out, "game.bin").isFile, "$result")
        assertTrue(failed(ExportOps.export, "target" to "PS9").contains("must be one of"))
    }

    @Test
    fun Export_AfterAnUnsavedEdit_PacksTheEdit() {
        val scene = session.scenes.first().name
        ok(EntityOps.create, "scene" to scene, "name" to "EditedBeforeExport")
        val out = File(dir, "ExportEdited")
        ok(ExportOps.export, "target" to "PACK_ONLY", "outputDir" to out.path, "compress" to false)
        val packed = File(out, "game.bin").readText(Charsets.ISO_8859_1)
        assertTrue("EditedBeforeExport" in packed, "the pack holds the scene as edited")
        assertFalse(session.hasChanges, "the export saved the session")
    }

    @Test
    fun Pack_AfterAnUnsavedEdit_SavesTheSceneFirst() {
        val scene = session.scenes.first().name
        ok(EntityOps.create, "scene" to scene, "name" to "EditedBeforePack")
        ok(QueryOps.pack)
        assertTrue("EditedBeforePack" in File(projectDir, "Scenes/$scene.scene").readText())
    }

    @Test
    fun Export_PrintsEachWarningsMessage_NotTheNoticeObject() {
        val project = session.project
        project.physicsBackend = PhysicsBackend.JOLT
        val result = try {
            ok(ExportOps.export, "target" to "PACK_ONLY", "outputDir" to File(dir, "ExportWarnings").path)
        } finally {
            project.physicsBackend = PhysicsBackend.BULLET
        }
        val warnings = result.getValue("warnings").jsonArray.map { it.jsonPrimitive.content }
        val jolt = "Jolt physics is selected. The game falls back to Bullet if Jolt can't load."
        assertTrue(jolt in warnings, "$warnings")
        assertTrue(warnings.none { "ExportNotice" in it || "lbl.export" in it }, "$warnings")
    }

    @Test
    fun Export_ToARelativeOutputDir_WritesInTheProjectFolder() {
        val result = ok(ExportOps.export, "target" to "PACK_ONLY", "outputDir" to "RelativeBuild")
        val out = File(projectDir, "RelativeBuild")
        assertTrue(File(out, "game.bin").isFile, "$result")
        assertEquals(
            out.normalize().absolutePath,
            File(result.getValue("outputDir").jsonPrimitive.content).absolutePath,
        )
    }

    @Test
    fun Export_Android_PacksThenAssemblesTheApk_ThroughTheSameOperation() {
        val out = File(dir, "ExportAndroid")
        val sdk = File(dir, "sdk").apply { mkdirs() }
        val template = File(dir, "skate-player.apk").apply { writeText("template") }
        val steps = mutableListOf<ExportStep>()
        var finished: ExportResult? = null
        val builder = ApkBuilder { _, pack, app, _, output, _ ->
            assertTrue(pack.isFile, "the pack is written before the APK")
            assertEquals("com.skate.first", app.packageId)
            output.apply { writeText("apk") }
        }
        val args = ExportOps.Export(
            ExportOptions(target = ExportTarget.ANDROID, outputDir = out.path),
            onProgress = { steps += it.step },
            onResult = { finished = it },
            androidSdkPath = { sdk.path },
            android = AndroidPackaging(builder, { GameJarSearch(template, emptyList()) }) { null },
        )
        val result = ExportOps.export.run(session, args)

        assertTrue(result is OpResult.Ok, "$result")
        val apk = File(out, "First.apk")
        assertEquals(apk.path, (result as OpResult.Ok).data.jsonObject.getValue("apk").jsonPrimitive.content)
        assertEquals(apk, finished.orFail().launcher)
        assertEquals(listOf(ExportStep.ASSEMBLING_APK, ExportStep.DONE), steps.takeLast(2), "the pack's DONE waits for the APK")
        assertEquals(1, steps.count { it == ExportStep.DONE })
    }

    @Test
    fun Export_Android_WithoutTheSdk_FailsWithItsDetail() {
        val args = ExportOps.Export(
            ExportOptions(target = ExportTarget.ANDROID, outputDir = File(dir, "ExportNoSdk").path),
            androidSdkPath = { File(dir, "no-sdk").path },
            android = AndroidPackaging({ _, _, _, _, _, _ -> error("not called") }, { GameJarSearch(null, emptyList()) }) { null },
        )
        var finished: ExportResult? = null
        val failure = assertThrows<OpFailure> { ExportOps.export.run(session, args.copy(onResult = { finished = it })) }
        assertTrue(failure.message.orFail().contains("ANDROID_SDK_MISSING"), failure.message)
        assertEquals(ExportFailure.ANDROID_FAILED, finished.orFail().failure)
    }

    @Test
    fun Export_Android_WithTheRealToolchain_WritesASignedApk() {
        val sdk = AndroidExport.sdkDir(null)
        val template = AndroidExport.templateSearch().jar?.takeIf { it.isFile }
        assumeTrue(sdk != null && template != null && ApkSigning.debugKeystore().isFile, "needs the Android SDK, the player template and the debug keystore")
        val out = File(dir, "ExportAndroidReal")
        val data = ok(ExportOps.export, "target" to "ANDROID", "outputDir" to out.path)
        val apk = File(data.getValue("apk").jsonPrimitive.content)
        assertTrue(apk.isFile && apk.length() > template.orFail().length() / 2, "$data")
        java.util.zip.ZipFile(apk).use { zip ->
            val pack = zip.getEntry("assets/game.bin")
            assertEquals(java.util.zip.ZipEntry.STORED, pack.method, "the player reads the pack in place")
            assertTrue(zip.getEntry("AndroidManifest.xml") != null)
        }
    }

    @Test
    fun Export_AndroidAppBundle_BuildsTheAab_WithTheUploadKey_AndRefusesTheDebugKeystore() {
        val out = File(dir, "ExportBundle")
        val sdk = File(dir, "sdk-aab").apply { mkdirs() }
        val template = File(dir, "skate-player.aab").apply { writeText("template") }
        val keystore = File(dir, "upload.p12").apply { writeText("p12") }
        val aliases = mutableListOf<String>()
        val bundles = BundleBuilder { t, _, _, signing, output, _ ->
            assertEquals(template, t, "the bundle template, not the APK's")
            aliases += signing.alias
            output.apply { writeText("aab") }
        }
        val packaging = AndroidPackaging(
            { _, _, _, _, _, _ -> error("no APK for a bundle") }, { GameJarSearch(null, emptyList()) },
            bundles, { GameJarSearch(template, emptyList()) }, { File(dir, "debug.keystore") },
        ) { null }
        val args = ExportOps.Export(
            ExportOptions(target = ExportTarget.ANDROID, outputDir = out.path),
            androidSdkPath = { sdk.path },
            android = packaging,
            androidFormat = AndroidFormat.AAB,
        )
        val before = session.project.android
        try {
            var refused: ExportResult? = null
            val failure = assertThrows<OpFailure> { ExportOps.export.run(session, args.copy(onResult = { refused = it })) }
            assertTrue(failure.message.orFail().contains("debug keystore"), failure.message)
            assertEquals(ExportFailure.ANDROID_FAILED, refused.orFail().failure)
            assertTrue(aliases.isEmpty())

            session.project.android = AndroidSettings(keystorePath = keystore.path, keyAlias = "upload")
            val result = ExportOps.export.run(session, args.copy(keystorePasswords = KeystorePasswords("secret".toCharArray())))
            assertTrue(result is OpResult.Ok, "$result")
            assertEquals(
                File(out, "First.aab").path,
                (result as OpResult.Ok).data.jsonObject.getValue("bundle").jsonPrimitive.content,
            )
            assertEquals(listOf("upload"), aliases)
        } finally {
            session.project.android = before
        }
    }

    @Test
    fun Export_AndroidFormat_IsAnOperationParameter_ForTheCli() {
        val export = ExportOps.export
        val aab = JsonObject(mapOf("target" to JsonPrimitive("ANDROID"), "androidFormat" to JsonPrimitive("AAB")))
        assertEquals(AndroidFormat.AAB, export.parse(OpArgs(export.id, export.params, aab)).androidFormat)
        assertEquals(AndroidFormat.APK, export.parse(OpArgs(export.id, export.params, JsonObject(emptyMap()))).androidFormat)
        assertTrue(failed(ExportOps.export, "target" to "ANDROID", "androidFormat" to "IPA").contains("must be one of"))
    }

    @Test
    fun Export_AndroidAppBundle_WithTheRealToolchain_WritesASignedAab() {
        val sdk = AndroidExport.sdkDir(null)
        val template = AndroidExport.templateSearch(AndroidFormat.AAB).jar?.takeIf { it.isFile }
        val bin = File(System.getProperty("java.home"), "bin")
        val exe = if (System.getProperty("os.name").startsWith("Windows")) ".exe" else ""
        val keytool = File(bin, "keytool$exe")
        val jarsigner = File(bin, "jarsigner$exe")
        assumeTrue(sdk != null && template != null && keytool.isFile && jarsigner.isFile, "needs the Android SDK, the bundle template and a JDK")
        val keystore = File(dir, "real-upload.p12")
        val made = ProcessBuilder(
            keytool.path, "-genkeypair", "-keystore", keystore.path, "-storetype", "PKCS12", "-storepass", "test-pass",
            "-alias", "upload", "-keyalg", "RSA", "-keysize", "2048", "-validity", "2", "-dname", "CN=Skate Test",
        ).redirectErrorStream(true).start()
        assertEquals(0, made.waitFor(), made.inputStream.bufferedReader().readText())

        val out = File(dir, "ExportBundleReal")
        val before = session.project.android
        try {
            session.project.android = AndroidSettings(packageId = "com.skate.first", keystorePath = keystore.path, keyAlias = "upload")
            val args = ExportOps.Export(
                ExportOptions(target = ExportTarget.ANDROID, outputDir = out.path),
                keystorePasswords = KeystorePasswords("test-pass".toCharArray()),
                androidFormat = AndroidFormat.AAB,
            )
            val result = ExportOps.export.run(session, args)
            val aab = File(((result as OpResult.Ok).data.jsonObject.getValue("bundle").jsonPrimitive.content))
            java.util.zip.ZipFile(aab).use { zip ->
                assertTrue(zip.getEntry("base/manifest/AndroidManifest.xml") != null)
                assertTrue(zip.getEntry("base/assets/game.bin") != null)
            }
            val verify = ProcessBuilder(jarsigner.path, "-verify", aab.path).redirectErrorStream(true).start()
            val output = verify.inputStream.bufferedReader().readText()
            assertEquals(0, verify.waitFor(), output)
            assertTrue(output.contains("jar verified"), output)
        } finally {
            session.project.android = before
        }
    }

    @Test
    fun InstallAndroid_RunsAdbOnTheExportedApk() {
        val sdk = File(dir, "sdk-adb").apply { File(this, "platform-tools").mkdirs() }
        File(sdk, "platform-tools/adb").writeText("")
        val apk = File(dir, "Game.apk").apply { writeText("apk") }
        val commands = mutableListOf<List<String>>()
        val args = ExportOps.InstallAndroid(apk, androidSdkPath = { sdk.path }, device = "emulator-5554", installer = AdbInstaller { commands += it; 0 to "Success" })
        val result = ExportOps.installAndroid.run(session, args)
        assertTrue(result is OpResult.Ok, "$result")
        assertEquals(listOf("-s", "emulator-5554", "install", "-r", apk.path), commands.single().drop(1))
        assertEquals(
            "com.skate.first",
            (result as OpResult.Ok).data.jsonObject.getValue("packageId").jsonPrimitive.content,
        )

        val noApk = failed(ExportOps.installAndroid, "apk" to File(dir, "none.apk").path, "androidSdk" to sdk.path)
        assertTrue(noApk.contains("none.apk"), noApk)
        assertEquals(File(AssetsPacker.defaultOutputDir(session.project), "android/First.apk"), ExportOps.defaultApk(session.project))
    }

    @Test
    fun SetAndroidSettings_IsAnUndoableEdit() {
        val settings = Json.parseToJsonElement("""{"packageId":"com.studio.first","keystorePath":"keys/a.jks","keyAlias":"upload"}""")
        val result = ProjectSettingsOps.setAndroidSettings.invoke(session, JsonObject(mapOf("settings" to settings)))
        assertTrue(result is OpResult.Ok, "$result")
        assertEquals(AndroidSettings("com.studio.first", "keys/a.jks", "upload"), session.project.android)
        session.undoRedo.undo()
        assertEquals(AndroidSettings(), session.project.android)
    }
}
