package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.AssignMaterialCommand
import com.pafoid.skate.editor.commands.objects.MaterialState
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class MaterialFilesTest {

    @TempDir
    lateinit var dir: File

    private val events = EventSystem()
    private val logger = LoggerService()
    private val undo = UndoRedoManager(events, logger)

    private class FakeDialogs : MaterialFileDialogs {
        var savePath: String? = null
        var openPath: String? = null
        var suggested: File? = null
        override fun saveAs(suggested: File): String? = savePath.also { this.suggested = suggested }
        override fun open(startDir: File?): String? = openPath
    }

    private val dialogs = FakeDialogs()

    private val session = EditorSession(mockk(relaxed = true), mockk(relaxed = true), undo)
    private val files = MaterialFiles(session, { dir }, { Texture(filePath = it) }, dialogs)

    private fun renderObject(partMaterial: Material = Material(metallicFactor = 0.7f)): RenderComponent {
        val rc = RenderComponent(model = `3dModel`("cube.gltf", mesh = listOf(MeshPart(material = partMaterial))))
        GameObject("Gold Ball").addComponent(Transform()).addComponent(rc)
        return rc
    }

    @Test
    fun CreateOverride_CopiesThePartMaterialAndUndoRemovesIt() {
        val part = Material(metallicFactor = 0.7f)
        val rc = renderObject(part)
        files.assign(rc, AssignMaterialCommand.Kind.OVERRIDE)
        val override = checkNotNull(rc.material)
        assertNotSame(part, override)
        assertEquals(MaterialState.of(part), MaterialState.of(override))
        override.baseColor.set(0f)
        assertEquals(Vector4f(1f), part.baseColor, "The shared model material is never edited")

        undo.undo()
        assertNull(rc.material)
        undo.redo()
        assertSame(override, rc.material)
    }

    @Test
    fun Edit_IsOneUndoStep() {
        val rc = renderObject().apply { material = Material() }
        val m = checkNotNull(rc.material)
        val before = MaterialState.of(m)
        val after = before.copy(roughness = 0.9f)
        after.applyTo(m) // the inspector previewed it already
        files.edit(m, before, after, "Gold Ball")
        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertEquals(0.5f, m.roughnessFactor)
        undo.redo()
        assertEquals(0.9f, m.roughnessFactor)
    }

    @Test
    fun SaveAs_SuggestsProjectMaterialsFolderWritesAndLinks() {
        val rc = renderObject().apply { material = Material(metallicFactor = 1f) }
        val target = File(dir, "Assets/Materials/Gold.skmat")
        dialogs.savePath = target.path
        files.saveAs(rc)

        assertEquals(File(dir, "Assets/Materials/Gold_Ball.skmat"), dialogs.suggested)
        assertTrue(target.isFile)
        assertEquals(target.absolutePath, rc.materialPath)
        assertEquals(1f, MaterialAsset.load(target).toMaterial { null }.metallicFactor)

        undo.undo()
        assertNull(rc.materialPath, "Undo unlinks")
        assertTrue(target.isFile, "Undo never deletes the file")
    }

    @Test
    fun SaveAs_CancelledChangesNothing() {
        val rc = renderObject().apply { material = Material() }
        files.saveAs(rc)
        assertNull(rc.materialPath)
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun Load_UsesTheAssetAndUndoRestoresThePreviousMaterial() {
        val file = File(dir, "Red.skmat")
        MaterialAsset.from(Material(baseColor = Vector4f(1f, 0f, 0f, 1f)), "Red").save(file)
        val rc = renderObject()
        dialogs.openPath = file.path
        files.load(rc)
        assertEquals(Vector4f(1f, 0f, 0f, 1f), rc.material?.baseColor)
        assertEquals(file.absolutePath, rc.materialPath)
        undo.undo()
        assertNull(rc.material)
        assertNull(rc.materialPath)
    }

    @Test
    fun Load_FromThePicker_SkipsTheDialog_AndRepickingTheLinkedFileIsANoOp() {
        val file = File(dir, "Blue.skmat")
        MaterialAsset.from(Material(baseColor = Vector4f(0f, 0f, 1f, 1f)), "Blue").save(file)
        val rc = renderObject()
        dialogs.openPath = null // the dialog would cancel: the picker path must be used
        files.load(rc, file.absolutePath)
        assertEquals(Vector4f(0f, 0f, 1f, 1f), rc.material?.baseColor)
        assertEquals(file.absolutePath, rc.materialPath)

        val loaded = rc.material
        files.load(rc, file.absolutePath)
        assertSame(loaded, rc.material, "REN-50: the same file picked again changes nothing")
        undo.undo()
        assertNull(rc.materialPath, "one undo step for the pick")
    }

    @Test
    fun Load_InvalidFileIsLoggedAndChangesNothing() {
        val file = File(dir, "Broken.skmat").apply { writeText("{ not json") }
        val rc = renderObject()
        dialogs.openPath = file.path
        files.load(rc)
        assertNull(rc.material)
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun Unlink_And_RemoveOverride_AreUndoable() {
        val m = Material()
        val rc = renderObject().apply { material = m; materialPath = "x.skmat" }
        files.assign(rc, AssignMaterialCommand.Kind.UNLINK)
        assertSame(m, rc.material)
        assertNull(rc.materialPath)
        files.assign(rc, AssignMaterialCommand.Kind.REMOVE_OVERRIDE)
        assertNull(rc.material)
        undo.undo()
        undo.undo()
        assertSame(m, rc.material)
        assertEquals("x.skmat", rc.materialPath)
    }

    @Test
    fun SavedAsset_SceneSavedAndReopened_LoadsTheMaterialFromTheSkmat() {
        val rc = renderObject().apply { material = Material() }
        val go = checkNotNull(rc.gameObject)
        val scene = Scene("Mat").apply { addChild(go) }
        val skmat = File(dir, "Assets/Materials/Gold.skmat")
        dialogs.savePath = skmat.path
        files.saveAs(rc)
        val m = checkNotNull(rc.material)
        val before = MaterialState.of(m)
        files.edit(m, before, before.copy(metallic = 0.9f, roughness = 0.15f), go.name)
        files.save(rc)

        val serializer = Serializer()
        val sceneFile = File(dir, "Mat.scene").apply { writeText(serializer.encodeFile(FileKind.SCENE, scene)) }
        val asset = MaterialAsset.load(skmat)
        asset.copy(params = asset.params + ("baseColor" to listOf(0.2f, 0.4f, 0.6f, 1f))).save(skmat)

        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers { `3dModel`(firstArg()) }
            every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        }
        val sceneManager = SceneManager(assets, events, serializer, SystemManager(), logger)
        val reopened = checkNotNull(serializer.decodeFile<Scene?>(FileKind.SCENE, sceneFile.readText()))
        sceneManager.openScene(reopened)

        val loaded = checkNotNull(reopened.children.single { it.name == go.name }.getComponent<RenderComponent>())
        assertEquals(skmat.absolutePath, loaded.materialPath)
        val lm = checkNotNull(loaded.material)
        assertEquals(0.9f, lm.metallicFactor)
        assertEquals(0.15f, lm.roughnessFactor)
        assertEquals(Vector4f(0.2f, 0.4f, 0.6f, 1f), lm.baseColor)
    }

    @Test
    fun MissingSkmat_KeepsTheSceneCopy() {
        val gone = File(dir, "gone.skmat").path
        val rc = RenderComponent(material = Material(metallicFactor = 0.4f), materialPath = gone)
        val error = rc.resolveMaterialAsset({ p -> File(p).takeIf(File::isFile)?.readText() }, { null })
        assertFalse(error == null)
        assertEquals(0.4f, rc.material?.metallicFactor)
    }
}
