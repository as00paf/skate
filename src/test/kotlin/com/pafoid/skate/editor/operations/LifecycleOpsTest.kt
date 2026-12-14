package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.project.AdbInstaller
import com.pafoid.skate.editor.project.AndroidExport
import com.pafoid.skate.editor.project.AndroidPackaging
import com.pafoid.skate.editor.project.ApkBuilder
import com.pafoid.skate.engine.export.android.ApkSigning
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.ExportFailure
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportStep
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.GameJarSearch
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.assertThrows
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/** Project lifecycle, project files and export operations on a headless session. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LifecycleOpsTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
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
        assertEquals("Second", created["name"]!!.jsonPrimitive.content)
        assertEquals("Second", session.project.name)
        assertTrue(File(dir, "Second").isDirectory)

        assertEquals("First", ok(ProjectLifecycleOps.open, "path" to projectFile.parentFile.path)["name"]!!.jsonPrimitive.content)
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
        assertEquals(apk.path, (result as OpResult.Ok).data.jsonObject["apk"]!!.jsonPrimitive.content)
        assertEquals(apk, finished!!.launcher)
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
        assertTrue(failure.message!!.contains("ANDROID_SDK_MISSING"), failure.message)
        assertEquals(ExportFailure.ANDROID_FAILED, finished!!.failure)
    }

    /** Runs the real d8, zipalign and apksigner where the SDK, the player template and the debug keystore are installed. */
    @Test
    fun Export_Android_WithTheRealToolchain_WritesASignedApk() {
        val sdk = AndroidExport.sdkDir(null)
        val template = AndroidExport.templateSearch().jar?.takeIf { it.isFile }
        assumeTrue(sdk != null && template != null && ApkSigning.debugKeystore().isFile, "needs the Android SDK, the player template and the debug keystore")
        val out = File(dir, "ExportAndroidReal")
        val data = ok(ExportOps.export, "target" to "ANDROID", "outputDir" to out.path)
        val apk = File(data["apk"]!!.jsonPrimitive.content)
        assertTrue(apk.isFile && apk.length() > template!!.length() / 2, "$data")
        java.util.zip.ZipFile(apk).use { zip ->
            val pack = zip.getEntry("assets/game.bin")
            assertEquals(java.util.zip.ZipEntry.STORED, pack.method, "the player reads the pack in place")
            assertTrue(zip.getEntry("AndroidManifest.xml") != null)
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
        assertEquals("com.skate.first", (result as OpResult.Ok).data.jsonObject["packageId"]!!.jsonPrimitive.content)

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
