package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.FractureOps
import com.pafoid.skate.editor.systems.AssetFolders
import com.pafoid.skate.editor.systems.FileTypeResolver
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.windows.assetBrowser.BrowserEntry
import com.pafoid.skate.editor.ui.windows.assetBrowser.EngineBadge
import com.pafoid.skate.editor.ui.windows.assetBrowser.FileListTab
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.cpumesh.CpuMesh
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshReader
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.fracture.FractureAssetSource
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.systems.DebrisSystem
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import com.pafoid.skate.engine.physics3d.destruction.FractureGenerator
import com.pafoid.skate.engine.render.VAOLoader
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class FractureBakesTest {
    @TempDir
    lateinit var project: File

    private val events = EventSystem()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }

    private val printed get() = logger.logs.map { it.message to it.level }
    private val undo = UndoRedoManager(events, logger)
    private val strings = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
    }
    private val registry by lazy { AssetRegistry(project) }

    @AfterEach
    fun reset() {
        FractureAssets.source = FractureAssetSource.NONE
    }

    /** The editor's session as the bakes see it: a project whose asset registry is [registry]. */
    private val session by lazy {
        val projects = mockk<ProjectManager> { every { assetRegistry() } returns registry }
        EditorSession(mockk(relaxed = true), projects, undo)
    }

    private fun handler(
        readParts: (File) -> List<MeshPart> = FractureOps::readParts,
        readMesh: (File) -> CpuMesh = { CpuMeshReader.read(it.path) },
    ) = FractureBakes(session, logger, strings, readParts, readMesh)

    private fun loadObj(file: File): `3dModel` {
        val vao = mockk<VAOLoader>()
        every {
            vao.loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } answers {
            MeshPart(vertices = arg<FloatArray>(4), indices = arg<IntArray>(3))
        }
        return AssimpLoader(mockk(relaxed = true), vao).loadModel(file.path)
    }

    private fun cube(name: String, y0: Float, y1: Float, base: Int): String {
        val x0 = 0f
        val x1 = 1f
        val v = listOf(
            "$x0 $y0 0", "$x1 $y0 0", "$x1 $y1 0", "$x0 $y1 0",
            "$x0 $y0 1", "$x1 $y0 1", "$x1 $y1 1", "$x0 $y1 1",
        ).joinToString("\n") { "v $it" }
        val faces = listOf(
            listOf(1, 3, 2), listOf(1, 4, 3), listOf(5, 6, 7), listOf(5, 7, 8), listOf(1, 2, 6), listOf(1, 6, 5),
            listOf(2, 3, 7), listOf(2, 7, 6), listOf(3, 4, 8), listOf(3, 8, 7), listOf(4, 1, 5), listOf(4, 5, 8),
        ).joinToString("\n") { f -> "f " + f.joinToString(" ") { (it + base).toString() } }
        return "o $name\n$v\n$faces\n"
    }

    private fun model(): File = File(project, "Assets/Models/Statue.obj").apply {
        parentFile.mkdirs()
        writeText(cube("Top", 1f, 2f, 0) + cube("Base_anchor", 0f, 1f, 8))
    }

    @Test
    fun createFromModel_WritesTheFractureBesideTheModel_LoadableByGuid_AndUndoable() {
        val model = model()
        handler().create(model)

        val file = File(model.parentFile, "Statue.skfracture")
        assertTrue(file.isFile, "written beside the model: $printed")
        val data = FractureFormat.decode(file.readText())
        val modelGuid = AssetMeta.read(model)?.guid?.value
        assertEquals(modelGuid, data.model, "the model by GUID")
        assertEquals(setOf("Top", "Base_anchor"), data.pieces.map { it.meshPart }.toSet())
        assertEquals(listOf("Base_anchor"), data.pieces.filter { it.anchored }.map { it.meshPart })
        data.pieces.forEach { assertEquals(1f, it.volume, 1e-3f, it.meshPart) }
        assertTrue(printed.any { it.first == "Saved Statue.skfracture: 2 pieces (1 anchored)." }, "$printed")

        val guid = checkNotNull(AssetMeta.read(file)).guid.value
        FractureAssets.source = FractureAssetSource.forRegistry(registry)
        assertEquals(2, FractureAssets.get(guid)?.pieces?.size)

        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertFalse(file.exists(), "undo removes the file")
        assertFalse(AssetMeta.sidecarOf(file).exists(), "and its sidecar")
        undo.redo()
        assertTrue(file.isFile)
    }

    @Test
    fun creatingAgain_ReplacesTheFile_AndUndoRestoresTheOldOne() {
        val model = model()
        val file = FractureOps.fileFor(model)
        file.writeText("{\"version\":1,\"model\":\"old\"}")
        assertEquals(file, handler().create(model))
        assertTrue("\"Top\"" in file.readText())
        undo.undo()
        assertEquals("{\"version\":1,\"model\":\"old\"}", file.readText())
    }

    @Test
    fun partsLeftOutOrMeasuredFromTheirBox_AreListedInTheConsole() {
        val closed = MeshPart(
            vertices = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f),
            indices = intArrayOf(0, 2, 1, 0, 1, 3, 0, 3, 2, 1, 2, 3), name = "Shard",
        )
        val open = MeshPart(vertices = closed.vertices, indices = closed.indices.copyOf(9), name = "Chip")
        val edge = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f)
        val stray = MeshPart(vertices = edge, indices = intArrayOf(0, 1, 1), name = "Edge")
        val model = model()
        handler(readParts = { listOf(closed, open, stray) }).create(model)

        val warnings = printed.filter { it.second == LogLevel.WARN }.map { it.first }
        assertTrue(warnings.any { it == "Statue.obj: 1 parts left out (too few points for a hull): Edge" }, "$warnings")
        assertTrue(warnings.any { "1 parts are not closed" in it && it.endsWith(": Chip") }, "$warnings")
        assertEquals(2, FractureFormat.decode(FractureOps.fileFor(model).readText()).pieces.size)
    }

    @Test
    fun aModelThatCannotBeRead_OrHasNoPiece_WritesNothing() {
        val model = model()
        assertNull(handler(readParts = { error("broken file") }).create(model))
        assertTrue(printed.contains("Cannot read Statue.obj: broken file" to LogLevel.ERROR), "$printed")
        assertNull(handler(readParts = { emptyList() }).create(model))
        assertFalse(FractureOps.fileFor(model).exists())
        assertEquals(0, undo.getUndoCount())
    }

    private fun crate(): File = File(project, "Assets/Models/Crate.obj").apply {
        parentFile.mkdirs()
        writeText(cube("Crate", 0f, 1f, 0))
    }

    @Test
    fun generate_WritesTheModelAndItsFracture_ThatLoadAndMatch_InOneUndoStep() {
        val crate = crate()
        handler().generate(crate, FractureGenerator.Settings(pieces = 6, seed = 5L, keepBase = true))

        val obj = File(crate.parentFile, "Crate_fractured.obj")
        val file = File(crate.parentFile, "Crate_fractured.skfracture")
        assertTrue(obj.isFile && file.isFile, "$printed")
        val data = FractureFormat.decode(file.readText())
        assertEquals(AssetMeta.read(obj)?.guid?.value, data.model, "the pieces' model by GUID")
        assertEquals(1, data.pieces.count { it.anchored })
        val saved = "Saved Crate_fractured.obj and Crate_fractured.skfracture: ${data.pieces.size} pieces (1 anchored)."
        assertTrue(printed.any { it.first == saved }, "$printed")

        val model = loadObj(obj)
        data.pieces.forEach { piece ->
            val parts = DebrisSystem.partsOf(model, piece.meshPart, piece.partIndex)
            assertTrue(parts.isNotEmpty(), piece.meshPart)
            val xs = parts.flatMap { p -> p.vertices.toList().chunked(3).map { it[0] } }
            assertTrue(piece.center.x in xs.min()..xs.max(), piece.meshPart)
        }
        FractureAssets.source = FractureAssetSource.forRegistry(registry)
        assertEquals(data.pieces.size, FractureAssets.get(checkNotNull(AssetMeta.read(file)).guid.value)?.pieces?.size)

        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertFalse(obj.exists() || file.exists(), "undo removes both files")
        assertFalse(AssetMeta.sidecarOf(obj).exists() || AssetMeta.sidecarOf(file).exists())
    }

    @Test
    fun generate_AnOpenOrUnreadableModel_WritesNothing() {
        val open = File(project, "Assets/Models/Open.obj").apply {
            parentFile.mkdirs()
            writeText(cube("Open", 0f, 1f, 0).lines().dropLast(2).joinToString("\n"))
        }
        assertNull(handler().generate(open, FractureGenerator.Settings()))
        val notClosed = printed.any { (message, level) ->
            level == LogLevel.ERROR && message.startsWith("Open.obj is not closed")
        }
        assertTrue(notClosed, "$printed")
        assertNull(handler(readMesh = { error("broken file") }).generate(crate(), FractureGenerator.Settings()))
        assertTrue(printed.any { it.first == "Cannot read Crate.obj: broken file" }, "$printed")
        assertFalse(File(project, "Assets/Models/Crate_fractured.obj").exists())
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun generatorDraft_KeepsItsChoicesInRange_AndSummarisesThePreview() {
        val draft = FractureGeneratorDraft(listOf("Wood", "Metal"))
        draft.pieces = 99
        draft.interior = 5
        assertEquals(FractureGenerator.MAX_PIECES, draft.pieces)
        assertEquals(1, draft.interior)
        assertEquals("Metal", draft.settings().interiorMaterial)
        draft.interior = -1
        assertEquals("", draft.settings().interiorMaterial, "the surface's own")
        val before = draft.seed
        draft.reroll()
        assertTrue(draft.seed != before)

        val crate = crate()
        val source = FractureOps.sourceOf(crate) { com.pafoid.skate.engine.assets.cpumesh.CpuMeshReader.read(it.path) }
        val settings = FractureGenerator.Settings(pieces = 6, seed = 5L)
        val result = checkNotNull(FractureOps.previewOf(crate, settings, source))
        val (key, args) = FractureGeneratorDraft.summary(result, crate.name)
        val text = strings.getString(key, *args.toTypedArray())
        assertTrue(text.matches(Regex("""\d+ pieces \(0 anchored\)\. Smallest .*""")), text)
        assertEquals(0, undo.getUndoCount(), "a preview saves nothing")
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            val keys = listOf(
                "context.asset_browser.generate_fracture.tooltip", "dialog.fracture_generator.preview_result",
                "command.GenerateFractureCommand",
            )
            for (k in keys) {
                assertFalse(strings.getString(k).startsWith("!!"), "$locale $k")
            }
        }
        strings.setLocale("en")
    }

    @Test
    fun theAssetBrowser_OffersItOnModels_AndShowsFractureFiles() {
        val model = File(project, "Statue.glb")
        val fracture = File(project, "Statue.skfracture")
        fun entry(f: File, engineOnly: Boolean = false) = BrowserEntry(
            f, AssetFolder.MODELS,
            if (engineOnly) listOf(EngineBadge.ENGINE) else emptyList(),
            if (engineOnly) "engine:Models/${f.name}" else null,
        )
        assertTrue(FileListTab.offersFracture(AssetFolder.MODELS, entry(model)))
        val engineModel = entry(model, engineOnly = true)
        assertFalse(FileListTab.offersFracture(AssetFolder.MODELS, engineModel), "not into the engine's folder")
        assertFalse(FileListTab.offersFracture(AssetFolder.MODELS, entry(fracture)))
        assertFalse(FileListTab.offersFracture(AssetFolder.TEXTURES, entry(File(project, "Statue.png"))))
        fracture.writeText("{}")
        assertEquals(FileType.FRACTURE, FileTypeResolver.resolve(fracture))
        assertEquals(Icons.CUBES, FileTypeResolver.getIcon(FileType.FRACTURE))
        assertEquals(Icons.CUBES, FileListTab.tileIcon(AssetFolder.MODELS, fracture))
        assertEquals(AssetFolder.MODELS, AssetFolders.folderFor(fracture), "listed in the Models tab, beside its model")
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            val keys = listOf(
                "context.asset_browser.create_fracture", "context.asset_browser.create_fracture.tooltip",
                "command.CreateFractureDataCommand",
            )
            for (k in keys) {
                assertFalse(strings.getString(k).startsWith("!!"), "$locale $k")
            }
        }
        assertNotNull(Icons.CUBES)
    }
}
