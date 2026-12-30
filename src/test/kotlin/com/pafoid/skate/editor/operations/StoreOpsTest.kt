package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.assetstore.AssetStoreProvider
import com.pafoid.skate.editor.assetstore.AssetStoreRegistry
import com.pafoid.skate.editor.assetstore.AssetStores
import com.pafoid.skate.editor.assetstore.Author
import com.pafoid.skate.editor.assetstore.DownloadItem
import com.pafoid.skate.editor.assetstore.DownloadPlan
import com.pafoid.skate.editor.assetstore.FakeStoreHttp
import com.pafoid.skate.editor.assetstore.ImportEntry
import com.pafoid.skate.editor.assetstore.ImportPlan
import com.pafoid.skate.editor.assetstore.LicenseCatalog
import com.pafoid.skate.editor.assetstore.LicenseInfo
import com.pafoid.skate.editor.assetstore.SourceFormat
import com.pafoid.skate.editor.assetstore.StoreAssetDetails
import com.pafoid.skate.editor.assetstore.StoreAssetKind
import com.pafoid.skate.editor.assetstore.StoreAssetRef
import com.pafoid.skate.editor.assetstore.StoreAssetSummary
import com.pafoid.skate.editor.assetstore.StoreHttpException
import com.pafoid.skate.editor.assetstore.StorePage
import com.pafoid.skate.editor.assetstore.StoreQuery
import com.pafoid.skate.editor.assetstore.StoreVariant
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StoreOpsTest {
    @TempDir
    lateinit var tmp: File

    private class FakeStore(
        override val id: String,
        private val licenses: Map<String, LicenseInfo?>,
        override val manualDownload: Boolean = false,
        private val searchError: Exception? = null,
    ) : AssetStoreProvider {
        override val displayNameKey = "assetstore.provider.polyhaven"
        override val kinds = setOf(StoreAssetKind.MODEL)
        override val poweredByKey: String? = null

        private fun summary(asset: String): StoreAssetSummary {
            val ref = StoreAssetRef(id, asset)
            return StoreAssetSummary(ref, "The $asset", StoreAssetKind.MODEL, null, licenses[asset], listOf("Ada"))
        }

        override fun search(query: StoreQuery): StorePage {
            searchError?.let { throw it }
            val items = licenses.keys.filter { query.text in it }.map(::summary)
            return StorePage(items, null, items.size)
        }

        override fun pageUrl(ref: StoreAssetRef) = "https://$id.example/${ref.sourceId}"

        override fun details(ref: StoreAssetRef): StoreAssetDetails {
            val license = licenses[ref.sourceId] ?: LicenseCatalog.UNKNOWN
            val variants = listOf("1k", "2k").map { StoreVariant(it, SourceFormat.GLTF, it, null) }
            val authors = listOf(Author("Ada"))
            return StoreAssetDetails(summary(ref.sourceId), null, pageUrl(ref), authors, license, variants)
        }

        override fun matchPack(fileName: String): StoreAssetRef? =
            licenses.keys.firstOrNull { it in fileName }?.let { StoreAssetRef(id, it) }

        override fun resolveDownload(details: StoreAssetDetails, variant: StoreVariant) =
            DownloadPlan(listOf(DownloadItem("https://$id.example/${variant.id}.gltf", "chair.gltf")))

        override fun importPlan(details: StoreAssetDetails, variant: StoreVariant, staged: List<String>) =
            ImportPlan(staged.map { ImportEntry(it, it) })
    }

    private val http = FakeStoreHttp()
        .route("https://free.example/1k.gltf", "small")
        .route("https://free.example/2k.gltf", "big")
    private val free = FakeStore("free", mapOf("chair" to LicenseCatalog.CC_BY_4, "odd-chair" to null))
    private val packs =
        FakeStore("packs", listOf("park", "city").associateWith { LicenseCatalog.CC0 }, manualDownload = true)
    private val locked = FakeStore("locked", emptyMap(), searchError = StoreHttpException(401, "token=hunter2 refused"))

    private val opened = lazy {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("StoreOps", tmp, settings, prefabs).getOrThrow()
        headlessEditorSession(File(project.projectPath).parentFile).also {
            it.assetStores = AssetStores(AssetStoreRegistry(listOf(free, packs, locked)), http)
        }
    }
    private val session by opened
    private val root get() = session.projectFile.parentFile

    @AfterEach
    fun close() {
        if (opened.isInitialized()) session.close()
    }

    private fun call(op: Operation<*>, args: String): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String): JsonObject {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return (result as OpResult.Ok).data.jsonObject
    }

    private fun failed(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private fun credit(store: String, id: String) = AttributionLedger.load(root).find(store, id)

    @Test
    fun StoreSearch_ShowsLicenseAuthorAndPage_AndSaysWhenTheLicenseIsUnclear() {
        val found = ok(StoreOps.searchStores, """{"text": "chair"}""")

        val (chair, odd) = found.getValue("results").jsonArray.map { it.jsonObject }
        assertEquals("CC-BY-4.0", chair.getValue("license").jsonObject.text("spdx"))
        assertEquals("Ada", chair.getValue("authors").jsonArray.single().jsonPrimitive.content)
        assertEquals("https://free.example/chair", chair.text("page"))
        assertEquals("false", odd.getValue("license").jsonObject.text("clear"))
        assertTrue(odd.getValue("license").jsonObject.text("note").startsWith("No clear license"))
    }

    @Test
    fun StoreSearch_AStoreThatNeedsAKeySaysSo_AndTheOthersStillAnswer() {
        val stores = ok(StoreOps.searchStores, "{}").getValue("stores").jsonArray
            .map { it.jsonObject }.associateBy { it.text("id") }

        assertEquals("by hand", stores.getValue("packs").text("download"))
        assertEquals("2", stores.getValue("free").text("total"))
        val error = stores.getValue("locked").text("error")
        assertTrue("access key" in error, error)
        assertFalse("hunter2" in error, error)
        assertTrue("access key" in failed(StoreOps.searchStores, """{"store": "locked"}"""))
    }

    @Test
    fun StoreDownload_ImportsTheVariantWithItsCredit_InOneUndoStep() {
        val steps = session.undoRedo.getUndoCount()
        val out = ok(StoreOps.downloadStoreAsset, """{"store": "free", "id": "chair", "variant": "2k"}""")

        val model = File(root, out.text("folder")).walkTopDown().single { it.name == "chair.gltf" }
        assertEquals("big", model.readText())
        assertEquals(steps + 1, session.undoRedo.getUndoCount())
        val credit = credit("free", "chair").orFail()
        assertEquals("CC-BY-4.0", credit.license.spdx)
        assertEquals("https://free.example/chair", credit.sourceUrl)
        assertEquals(listOf("Ada"), credit.authors.map { it.name })

        assertTrue(session.undo())
        assertFalse(model.exists())
        assertNull(credit("free", "chair"))
    }

    @Test
    fun StoreDownload_RefusesAnUnclearLicense_BeforeItDownloads() {
        val message = failed(StoreOps.downloadStoreAsset, """{"store": "free", "id": "odd-chair"}""")

        assertTrue("No clear license" in message, message)
        assertTrue(http.downloads.isEmpty())
    }

    @Test
    fun StoreDownload_AHandDownloadedPackNamesItsPage_ThenImportsTheRightZip() {
        val byHand = failed(StoreOps.downloadStoreAsset, """{"store": "packs", "id": "park"}""")
        assertTrue("https://packs.example/park" in byHand, byHand)

        listOf("park", "city").forEach { name ->
            ZipOutputStream(File(root, "$name.zip").outputStream()).use {
                it.putNextEntry(ZipEntry("ramp.glb"))
                it.write(name.toByteArray())
            }
        }
        val wrong = failed(StoreOps.downloadStoreAsset, """{"store": "packs", "id": "park", "file": "city.zip"}""")
        assertTrue("'city'" in wrong, wrong)

        val out = ok(StoreOps.downloadStoreAsset, """{"store": "packs", "id": "park", "file": "park.zip"}""")
        assertEquals("park", File(root, out.text("folder")).walkTopDown().single { it.name == "ramp.glb" }.readText())
        assertEquals("CC0-1.0", credit("packs", "park").orFail().license.spdx)
    }
}
