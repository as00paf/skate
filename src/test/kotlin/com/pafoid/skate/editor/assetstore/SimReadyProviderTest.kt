package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.assetstore.SimReadyFixtures.PACKAGE
import com.pafoid.skate.editor.assetstore.SimReadyFixtures.SHA
import com.pafoid.skate.editor.assetstore.SimReadyFixtures.SOURCE_ID
import com.pafoid.skate.editor.assetstore.convert.BlenderUsdConverter
import com.pafoid.skate.editor.assetstore.convert.ConversionResult
import com.pafoid.skate.editor.assetstore.convert.UsdConverter
import com.pafoid.skate.editor.assetstore.providers.simready.SimReadyProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

/** AST-16e: SimReady on the Hugging Face Hub, from responses recorded on 2026-11-25; no sockets, no Blender. */
class SimReadyProviderTest {
    @TempDir
    lateinit var tmp: File

    /** Writes [outputs] (relative path → text) into the output folder, or fails with [failure]. */
    private class FakeConverter(
        private val available: Boolean = true,
        private val outputs: Map<String, String> = emptyMap(),
        private val warnings: List<String> = emptyList(),
        private val failure: ConversionResult.Failed? = null,
    ) : UsdConverter {
        override val id = "Fake"
        val runs = ArrayList<Triple<File, File, String>>()
        override fun isAvailable() = available
        override fun run(input: File, outDir: File, name: String, cancel: CancelToken): ConversionResult {
            runs += Triple(input, outDir, name)
            failure?.let { return it }
            outputs.forEach { (path, text) -> File(outDir, path).apply { parentFile.mkdirs(); writeText(text) } }
            return ConversionResult.Converted("$name.gltf", outputs.keys.sorted(), warnings, "Fake 1.0")
        }
    }

    private val rootUsd = "simready_usd/sm_cleaning_barsoap_d01_01.usd"

    private fun provider(http: FakeStoreHttp = SimReadyFixtures.http(), converter: UsdConverter? = FakeConverter()) =
        SimReadyProvider(http, converter)

    @Test
    fun Search_FollowsTheHubPagination_FiltersPackageNames_AndPinsTheCommit() {
        val http = SimReadyFixtures.http()
        val p = provider(http)

        val page = p.search(StoreQuery(text = "Bar soap"))

        assertEquals(listOf("cleaning barSoap d01", "cleaning barSoap a01"), page.items.map { it.title }, "a01 is on the second page")
        assertEquals(2, page.total)
        assertNull(page.nextCursor)
        val first = page.items.first()
        assertEquals(StoreAssetRef(SimReadyProvider.ID, SOURCE_ID, SHA), first.ref)
        assertEquals(LicenseCatalog.CC_BY_4, first.license)
        assertEquals(StoreAssetKind.MODEL, first.kind)
        assertTrue(SimReadyFixtures.ROOT_PAGE_2 in http.gets)

        val all = p.search(StoreQuery(pageSize = 2))
        assertEquals(5, all.total, "3 packages on page 1, 2 on page 2")
        assertEquals("2", all.nextCursor)
        assertEquals(1, p.search(StoreQuery(pageSize = 2, cursor = "4")).items.size)
        assertEquals(1, http.gets.count { it.contains("/tree/$SHA") && !it.contains("cursor") }, "the package list is fetched once")
    }

    @Test
    fun Search_Cc0Only_HidesTheCcByDataset() {
        assertTrue(provider().search(StoreQuery(text = "soap", licenseFilter = LicenseFilter.CC0_ONLY)).items.isEmpty())
    }

    @Test
    fun Details_FindTheRootUsd_ThePackageLicense_TheDownloadSize_AndTheThumbnail() {
        val details = provider().details(StoreAssetRef(SimReadyProvider.ID, SOURCE_ID, SHA))

        assertEquals("cleaning barSoap d01", details.summary.title)
        assertEquals("${SimReadyFixtures.REPO} · $rootUsd", details.description)
        assertEquals(LicenseCatalog.CC_BY_4, details.license, "from com.nvidia.simready.packaging.json")
        val variant = details.variants.single()
        assertEquals(SourceFormat.USD, variant.format)
        assertEquals(860_726L, variant.sizeBytes, "package files without thumbnails, metadata or duplicate source images")
        assertEquals(SimReadyFixtures.resolve("$PACKAGE/simready_usd/.thumbs/256x256/sm_cleaning_barsoap_d01_01.usd.png"), details.summary.thumbnailUrl)
        assertTrue(details.sourceUrl.endsWith("/datasets/${SimReadyFixtures.REPO}/tree/$SHA/$PACKAGE"))
        assertNull(details.blocker)
    }

    @Test
    fun Details_WithoutBlender_SayWhatIsNeeded_AndDownloadRefuses() {
        val p = provider(converter = FakeConverter(available = false))
        val details = p.details(StoreAssetRef(SimReadyProvider.ID, SOURCE_ID, SHA))
        assertEquals(BlenderUsdConverter.NEEDS_BLENDER, details.blocker)
        assertThrows<IOException> { p.resolveDownload(details, details.variants.single()) }
        assertEquals(BlenderUsdConverter.NEEDS_BLENDER, provider(converter = null).details(details.summary.ref).blocker)
    }

    @Test
    fun ResolveDownload_TakesThePackageFiles_AtThePinnedCommit() {
        val p = provider()
        val details = p.details(StoreAssetRef(SimReadyProvider.ID, SOURCE_ID, SHA))
        val items = p.resolveDownload(details, details.variants.single()).items
        val paths = items.map { it.relativePath }

        assertTrue(rootUsd in paths)
        assertTrue(SimReadyProvider.ROOT_USDS in paths, "the root list is needed to convert")
        assertTrue("simready_usd/payloads/geometries.usd" in paths)
        assertTrue("simready_usd/Textures/t_barSoap_teal_d01_alb.png" in paths)
        assertTrue("simready_usd/source_assets/OmniPBR.mdl" in paths)
        assertFalse(paths.any { ".thumbs" in it }, "no thumbnails")
        assertFalse(".metadata/LICENSE.txt" in paths, "no other metadata")
        assertFalse("simready_usd/source_assets/t_barSoap_teal_d01_alb.png" in paths, "no duplicate source images")
        assertEquals(860_726L, items.sumOf { it.sizeBytes ?: 0L })
        assertEquals(SimReadyFixtures.resolve("$PACKAGE/$rootUsd"), items.first { it.relativePath == rootUsd }.url)
    }

    @Test
    fun Prepare_ConvertsTheRootUsd_AndTheImportPlanTakesTheGltfOutput() {
        val converter = FakeConverter(
            outputs = mapOf("cleaning_barsoap_d01.gltf" to "{}", "cleaning_barsoap_d01.bin" to "b", "textures/alb.png" to "p", "notes.txt" to "n"),
            warnings = listOf("Material 'soap' has no USD preview surface"),
        )
        val p = provider(converter = converter)
        val details = p.details(StoreAssetRef(SimReadyProvider.ID, SOURCE_ID, SHA))
        val staging = File(tmp, "staging")
        val staged = listOf(SimReadyProvider.ROOT_USDS, rootUsd, "simready_usd/payloads/base.usda")
        staged.forEach { File(staging, it).apply { parentFile.mkdirs(); writeText("x") } }
        File(staging, SimReadyProvider.ROOT_USDS).writeText(javaClass.getResource("/assetstore/simready/root_usds_$PACKAGE.json")!!.readText())

        val prepared = p.prepare(details, details.variants.single(), staging, staged, CancelToken())

        val (input, outDir, name) = converter.runs.single()
        assertEquals(File(staging, rootUsd).canonicalFile, input.canonicalFile)
        assertEquals(File(staging, SimReadyProvider.OUT_DIR).canonicalFile, outDir.canonicalFile)
        assertEquals("cleaning_barsoap_d01", name)
        assertEquals(listOf("converted USD -> glTF via Fake"), prepared.modifications)
        assertTrue("Material 'soap' has no USD preview surface" in prepared.warnings)
        assertTrue(prepared.warnings.any { it.startsWith("notes.txt is not a format Skate imports") })

        val plan = p.importPlan(details, details.variants.single(), prepared.staged + staged)
        assertEquals(
            listOf("cleaning_barsoap_d01.bin", "cleaning_barsoap_d01.gltf", "textures/alb.png"),
            plan.entries.map { it.targetPath }.sorted(),
            "only the converted, importable files; no USD",
        )
        assertTrue(plan.entries.all { it.stagedPath == "${SimReadyProvider.OUT_DIR}/${it.targetPath}" })
    }

    @Test
    fun Prepare_WithoutTheRootList_FallsBackToTheUsdInSimreadyUsd() {
        val converter = FakeConverter(outputs = mapOf("cleaning_barsoap_d01.gltf" to "{}"))
        val p = provider(converter = converter)
        val details = p.details(StoreAssetRef(SimReadyProvider.ID, SOURCE_ID, SHA))
        val staging = File(tmp, "staging")
        val staged = listOf("simready_usd/payloads/base.usda", rootUsd)
        staged.forEach { File(staging, it).apply { parentFile.mkdirs(); writeText("x") } }

        p.prepare(details, details.variants.single(), staging, staged, CancelToken())

        assertEquals(File(staging, rootUsd).canonicalFile, converter.runs.single().first.canonicalFile)
    }

    @Test
    fun Prepare_AFailedConversion_IsAnErrorWithTheEndOfTheLog() {
        val log = (1..10).joinToString("\n") { "line $it" }
        val p = provider(converter = FakeConverter(failure = ConversionResult.Failed("Blender exited with code 1", log)))
        val details = p.details(StoreAssetRef(SimReadyProvider.ID, SOURCE_ID, SHA))
        val staging = File(tmp, "staging")
        File(staging, rootUsd).apply { parentFile.mkdirs(); writeText("x") }

        val error = assertThrows<IOException> { p.prepare(details, details.variants.single(), staging, listOf(rootUsd), CancelToken()) }

        assertTrue(error.message!!.startsWith("Blender exited with code 1"))
        assertTrue(error.message!!.endsWith("line 6\nline 7\nline 8\nline 9\nline 10"), error.message)
        assertFalse("line 5" in error.message!!)
    }

    @Test
    fun Prepare_ACancelledImport_StopsAfterTheConverter() {
        val cancel = CancelToken()
        val converter = object : UsdConverter {
            override val id = "Fake"
            override fun isAvailable() = true
            override fun run(input: File, outDir: File, name: String, cancel: CancelToken): ConversionResult {
                cancel.cancel()
                return ConversionResult.Failed("Conversion cancelled")
            }
        }
        val p = provider(converter = converter)
        val details = p.details(StoreAssetRef(SimReadyProvider.ID, SOURCE_ID, SHA))
        val staging = File(tmp, "staging")
        File(staging, rootUsd).apply { parentFile.mkdirs(); writeText("x") }

        assertThrows<StoreCancelledException> { p.prepare(details, details.variants.single(), staging, listOf(rootUsd), cancel) }
    }

    @Test
    fun PackageFiles_Helpers() {
        assertEquals(SimReadyFixtures.REPO to PACKAGE, SimReadyProvider.split(SOURCE_ID))
        assertThrows<IllegalArgumentException> { SimReadyProvider.split("nopackage") }
        assertEquals("IV pole a01", SimReadyProvider.title("IV_pole_a01"))
        assertEquals("a%20b/c%2Bd", SimReadyProvider.encodePath("a b/c+d"))
        assertEquals("https://x/next", SimReadyProvider.nextLink(mapOf("link" to listOf("<https://x/prev>; rel=\"prev\", <https://x/next>; rel=\"next\""))))
        assertNull(SimReadyProvider.nextLink(emptyMap()))
        assertNull(SimReadyProvider.thumbnail(rootUsd, listOf(rootUsd)))
    }
}
