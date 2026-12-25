package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.commands.CommandCategory
import com.pafoid.skate.editor.commands.assetstore.ImportRunner
import com.pafoid.skate.editor.commands.assetstore.ImportStoreAssetCommand
import com.pafoid.skate.editor.commands.assetstore.ImportStoreAssetCommand.Change
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.render.material.MaterialSchema
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import kotlinx.coroutines.Job
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

open class ImportStoreAssetCommandTest {
    @TempDir
    lateinit var tmp: File
    lateinit var project: File

    protected open fun projectRoot(tmp: File): File = tmp

    private lateinit var registry: AssetRegistry
    private lateinit var importer: StoreImporter
    private val changes = mutableListOf<Change>()
    private var projectOpen = true
    private val folder = "Assets/Models/woodentable_01"

    private val inline = ImportRunner { io, main -> io(); main(); Job().apply { complete() } }

    @BeforeEach
    fun setUp() {
        project = projectRoot(tmp)
        registry = AssetRegistry(project)
        importer = StoreImporter(project, registry)
    }

    private fun command(license: LicenseInfo = LicenseCatalog.CC0, runner: ImportRunner = inline): ImportStoreAssetCommand {
        val staging = StorePaths.stagingDir(project, "polyhaven", "WoodenTable_01", "gltf-1k")
        File(staging, "a.gltf").apply { parentFile.mkdirs(); writeText("gltf") }
        val request = StoreImportRequest(cc0Details(license = license), StoreVariant("gltf-1k", SourceFormat.GLTF, "1k", null), staging,
            ImportPlan(listOf(ImportEntry("a.gltf", "a.gltf"))))
        return ImportStoreAssetCommand(importer, request, runner, { projectOpen }) { _, change -> changes += change }
    }

    @Test
    fun Command_IsAsyncWithTranslatedName() {
        val c = command()
        assertEquals(CommandCategory.ASYNC, c.getCategory())
        assertEquals("assetstore.command.import", c.displayNameKey)
        assertEquals("assetstore.error.import.title", c.errorTitleKey)
        assertEquals("Wooden Table 01", c.getTargetName())
    }

    @Test
    fun Command_ExecuteUndoRedo_NotifiesEveryChange() {
        val c = command()
        c.execute()
        assertTrue(c.didCompleteSuccessfully())
        assertTrue(c.getCompletionJob().orFail().isCompleted)
        assertEquals(File(project, folder).canonicalFile, c.importedFolder?.canonicalFile)
        c.undo()
        assertFalse(File(project, folder).exists())
        assertTrue(AttributionLedger.load(project).entries.isEmpty())
        assertEquals(File(project, folder).canonicalFile, c.importedFolder?.canonicalFile, "kept so views can refresh after undo")
        c.execute()
        assertNotNull(registry.idOf("$folder/a.gltf"))
        assertEquals(listOf(Change.IMPORTED, Change.UNDONE, Change.IMPORTED), changes)
    }

    @Test
    fun Command_Undo_KeepsAFileChangedSince_WithItsAttribution() {
        val c = command()
        c.execute()
        val file = File(project, "$folder/a.gltf").apply { writeText("edited") }

        c.undo()

        assertEquals("edited", file.readText())
        assertEquals(listOf("a.gltf"), c.keptFiles.map { it.name })
        assertEquals(1, AttributionLedger.load(project).entries.size)
    }

    private fun version(
        resolution: String,
        kind: StoreAssetKind = StoreAssetKind.MODEL,
        runner: ImportRunner = inline,
    ): ImportStoreAssetCommand {
        val names = if (kind == StoreAssetKind.MODEL) {
            listOf("Table_$resolution.gltf", "Table.bin", "textures/Table_diff_$resolution.jpg")
        } else {
            listOf("Rock_$resolution-JPG_Color.jpg", "Rock_$resolution-JPG_NormalGL.jpg")
        }
        val staging = StorePaths.stagingDir(project, "polyhaven", "Table", resolution)
        names.forEach { File(staging, it).apply { parentFile.mkdirs(); writeText("$it $resolution") } }
        val material = MaterialSpec("Table", mapOf(MaterialSchema.Companion.Tex.BASE_COLOR to names.first()))
            .takeIf { kind == StoreAssetKind.TEXTURE_SET }
        val request = StoreImportRequest(
            cc0Details("Table", kind),
            StoreVariant(resolution, SourceFormat.GLTF, resolution, null),
            staging,
            ImportPlan(names.map { ImportEntry(it, it) }, material),
        )
        return ImportStoreAssetCommand(importer, request, runner)
    }

    private fun idsByFile(): Map<String, String> = File(project, "Assets").walkTopDown()
        .filter { it.isFile && !AssetMeta.isSidecar(it) }
        .associate { it.name to AssetMeta.read(it).orFail().guid.value }

    private fun assertRegistryKnows(ids: Map<String, String>) =
        ids.forEach { (name, id) -> assertEquals(name, registry.fileOf(AssetId(id))?.name) }

    @Test
    fun Redo_GivesTheFilesTheIdsOfTheFirstImport_AlsoWhenTheProjectIsScannedMeanwhile() {
        val scanning = ImportRunner { io, main -> io(); registry.scan(); main(); Job().apply { complete() } }
        for (kind in listOf(StoreAssetKind.MODEL, StoreAssetKind.TEXTURE_SET)) {
            val c = version("1k", kind, scanning)
            c.execute()
            val ids = idsByFile()
            val ledger = AttributionLedger.load(project).entries.single().assetIds
            val material = File(project, "Assets/Materials/table.skmat").takeIf { it.isFile }?.readText()

            repeat(2) {
                c.undo()
                assertTrue(idsByFile().isEmpty())
                c.execute()

                assertEquals(ids, idsByFile())
                assertRegistryKnows(ids)
                assertEquals(ledger, AttributionLedger.load(project).entries.single().assetIds)
                assertEquals(material, File(project, "Assets/Materials/table.skmat").takeIf { it.isFile }?.readText())
            }
            c.undo()
        }
    }

    @Test
    fun Update_ToAnotherResolution_KeepsTheIds_ThroughUndoAndRedo() {
        for (kind in listOf(StoreAssetKind.MODEL, StoreAssetKind.TEXTURE_SET)) {
            val first = version("1k", kind)
            first.execute()
            val old = idsByFile()
            val expected = old.mapKeys { (name, _) -> name.replace("1k", "2k") }
            val update = version("2k", kind)

            update.execute()
            assertEquals(expected, idsByFile())
            assertRegistryKnows(expected)

            update.undo()
            assertEquals(old, idsByFile())
            assertRegistryKnows(old)

            update.execute()
            assertEquals(expected, idsByFile())
            assertRegistryKnows(expected)
            update.undo()
            first.undo()
        }
    }

    @Test
    fun Update_AFileRenamedInTheProject_KeepsItsId() {
        version("1k").execute()
        val dir = File(project, "Assets/Models/table")
        val renamed = File(dir, "MyTable.gltf")
        assertTrue(registry.move(File(dir, "Table_1k.gltf"), renamed))
        val id = AssetMeta.read(renamed).orFail().guid

        version("2k").execute()

        assertFalse(renamed.exists())
        assertEquals(id, AssetMeta.read(File(dir, "Table_2k.gltf")).orFail().guid)
    }

    @Test
    fun Command_CopyRunsInIoPhase_RegistryInMainPhase() {
        var copiedBeforeMain = false
        var registeredBeforeMain = true
        val split = ImportRunner { io, main ->
            io()
            copiedBeforeMain = File(project, "$folder/a.gltf").isFile
            registeredBeforeMain = registry.idOf("$folder/a.gltf") != null
            main()
            Job().apply { complete() }
        }
        command(runner = split).execute()
        assertTrue(copiedBeforeMain)
        assertFalse(registeredBeforeMain)
        assertNotNull(registry.idOf("$folder/a.gltf"))
    }

    @Test
    fun Command_Failure_IsReported() {
        val c = command(license = LicenseCatalog.UNKNOWN)
        c.execute()
        assertFalse(c.wasSuccessful())
        assertTrue(c.getFailureReason().orFail().contains("license", ignoreCase = true))
        assertEquals(listOf(Change.FAILED), changes)
        c.undo()
        assertEquals(listOf(Change.FAILED), changes)
    }

    @Test
    fun Command_ProjectSwitchedDuringCopy_DiscardsImport() {
        val switching = ImportRunner { io, main -> io(); projectOpen = false; main(); Job().apply { complete() } }
        val c = command(runner = switching)
        c.execute()
        assertFalse(c.wasSuccessful())
        assertFalse(File(project, folder).exists())
        assertFalse(AttributionLedger.file(project).exists())
    }

    @Test
    fun Command_UndoAfterProjectSwitch_IsNoOp() {
        val c = command()
        c.execute()
        projectOpen = false
        c.undo()
        assertTrue(File(project, "$folder/a.gltf").isFile)
    }

    @Test
    fun Command_ThroughUndoRedoManager_GoesToHistoryAndUndoes() {
        val manager = UndoRedoManager(EventSystem(mockk(relaxed = true)), mockk(relaxed = true))
        manager.executeCommand(command())
        assertEquals(1, manager.getUndoCount())
        manager.undo()
        assertFalse(File(project, folder).exists())
        manager.redo()
        assertTrue(File(project, "$folder/a.gltf").isFile)
        assertEquals(1, manager.getUndoCount())
    }
}

class ImportStoreAssetCommandNonCanonicalRootTest : ImportStoreAssetCommandTest() {
    override fun projectRoot(tmp: File): File = nonCanonicalProjectRoot(tmp).also { assertNotEquals(it.absoluteFile, it.canonicalFile) }
}
