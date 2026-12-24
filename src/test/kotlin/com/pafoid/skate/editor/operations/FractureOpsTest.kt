package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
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

/** The fracture bakes as the CLI and MCP run them: on a headless session, models addressed from the project folder. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FractureOpsTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-fracture-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val root get() = projectFile.parentFile

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun invoke(op: Operation<*>, vararg args: Pair<String, Any>): OpResult =
        op.invoke(session, JsonObject(args.associate { (k, v) -> k to if (v is Number) JsonPrimitive(v) else if (v is Boolean) JsonPrimitive(v) else JsonPrimitive(v.toString()) }))

    private fun cube(name: String, y0: Float, y1: Float, base: Int): String {
        val v = listOf("0 $y0 0", "1 $y0 0", "1 $y1 0", "0 $y1 0", "0 $y0 1", "1 $y0 1", "1 $y1 1", "0 $y1 1").joinToString("\n") { "v $it" }
        val faces = listOf(
            listOf(1, 3, 2), listOf(1, 4, 3), listOf(5, 6, 7), listOf(5, 7, 8), listOf(1, 2, 6), listOf(1, 6, 5),
            listOf(2, 3, 7), listOf(2, 7, 6), listOf(3, 4, 8), listOf(3, 8, 7), listOf(4, 1, 5), listOf(4, 5, 8),
        ).joinToString("\n") { f -> "f " + f.joinToString(" ") { (it + base).toString() } }
        return "o $name\n$v\n$faces\n"
    }

    private fun model(name: String, text: String): File = File(root, "Assets/Models/$name").apply {
        parentFile.mkdirs()
        writeText(text)
    }

    @Test
    fun Registered_InEveryToolsList() {
        assertTrue(EditorOperations.find("fracture.create") === FractureOps.createData)
        assertTrue(EditorOperations.find("fracture.generate") === FractureOps.generate)
        assertTrue(FractureOps.all.all { it.kind == OpKind.EDIT })
    }

    @Test
    fun Create_WritesTheFractureBesideTheModel_ByGuid_AndUndoes() {
        val model = model("Statue.obj", cube("Top", 1f, 2f, 0) + cube("Base_anchor", 0f, 1f, 8))
        val result = invoke(FractureOps.createData, "model" to "Assets/Models/Statue.obj")
        assertTrue(result is OpResult.Ok, "$result")
        val data = (result as OpResult.Ok).data.jsonObject
        assertEquals(2, data.getValue("pieces").jsonPrimitive.int)
        assertEquals(1, data.getValue("anchored").jsonPrimitive.int)

        val file = File(model.parentFile, "Statue.skfracture")
        assertEquals(file.path, data.getValue("files").jsonArray.single().jsonPrimitive.content)
        val fracture = FractureFormat.decode(file.readText())
        assertEquals(AssetMeta.read(model).orFail().guid.value, fracture.model, "the model by GUID")
        assertEquals(listOf("Base_anchor"), fracture.pieces.filter { it.anchored }.map { it.meshPart })
        assertTrue(AssetMeta.read(file) != null, "registered")
        assertTrue(session.hasChanges, "on the session's history")

        assertTrue(session.undo())
        assertFalse(file.exists(), "undo removes it")
    }

    @Test
    fun Generate_WritesTheModelAndItsFracture_InOneUndoStep() {
        model("Crate.obj", cube("Crate", 0f, 1f, 0))
        val result = invoke(FractureOps.generate, "model" to "Assets/Models/Crate.obj", "pieces" to 6, "seed" to 5, "keepBase" to true)
        assertTrue(result is OpResult.Ok, "$result")
        val files =
            (result as OpResult.Ok).data.jsonObject.getValue("files").jsonArray.map { File(it.jsonPrimitive.content) }
        assertEquals(listOf("Crate_fractured.obj", "Crate_fractured.skfracture"), files.map { it.name })
        val (obj, fracture) = files
        assertEquals(AssetMeta.read(obj).orFail().guid.value, FractureFormat.decode(fracture.readText()).model)
        assertEquals(1, FractureFormat.decode(fracture.readText()).pieces.count { it.anchored })

        assertTrue(session.undo())
        assertFalse(obj.exists() || fracture.exists(), "one step removes both")
    }

    @Test
    fun Failures_AreReported_AndWriteNothing() {
        val missing = invoke(FractureOps.createData, "model" to "Assets/Models/Nope.obj")
        assertTrue(missing is OpResult.Failed && missing.message.startsWith("Cannot read Nope.obj"), "$missing")

        model("Open.obj", cube("Open", 0f, 1f, 0).lines().dropLast(2).joinToString("\n"))
        val open = invoke(FractureOps.generate, "model" to "Assets/Models/Open.obj")
        assertTrue(open is OpResult.Failed && "is not closed" in open.message, "$open")
        assertFalse(File(root, "Assets/Models/Open_fractured.obj").exists())

        val range = invoke(FractureOps.generate, "model" to "Assets/Models/Open.obj", "pieces" to 1)
        assertTrue(range is OpResult.Failed && "'pieces'" in range.message, "$range")
    }
}
