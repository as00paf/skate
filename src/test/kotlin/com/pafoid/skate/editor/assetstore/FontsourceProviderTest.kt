package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.assetstore.StoreAssetKind.FONT
import com.pafoid.skate.editor.assetstore.providers.fontsource.FontsourceProvider
import com.pafoid.skate.editor.assetstore.providers.fontsource.FontsourceProvider.Companion.ALL_STYLES
import com.pafoid.skate.editor.assetstore.providers.polyhaven.PolyHavenProvider
import com.pafoid.skate.editor.events.AssetStoreEvent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.decode.desktop.AwtFontSource
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.events.Event
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.Instant

class FontsourceProviderTest {
    @TempDir
    lateinit var tmp: File

    private val api = FontsourceProvider.API_BASE
    private val cdn = "https://cdn.jsdelivr.net/fontsource/fonts"
    private val bebasTtf = "$cdn/bebas-neue@5.3.1/latin-400-normal.ttf"
    private val http = FakeStoreHttp()
        .route("$api/fonts", text("fonts.json"))
        .route("$api/fonts/bebas-neue", text("font_bebas-neue.json"))
        .route("$api/fonts/roboto", text("font_roboto.json"))
        .route(bebasTtf, bytes("bebas-neue-latin-400-normal.ttf"))
    private val provider = FontsourceProvider(http)

    @Test
    fun Fontsource_BlankSearch_ListsFamiliesAlphabeticallyWithPaging() {
        val all = page(pageSize = 50)
        val families = listOf("Bebas Neue", "Inter", "Lobster", "Noto Sans KR", "Pacifico", "Roboto", "Ubuntu")
        assertEquals(families, all.items.map { it.title })
        assertTrue(all.items.all { it.kind == StoreAssetKind.FONT && it.ref.providerId == "fontsource" })
        assertTrue(all.items.all { it.thumbnailUrl == null })
        val first = page(pageSize = 3)
        assertEquals("3", first.nextCursor)
        assertEquals(7, first.total)
        assertNull(page(pageSize = 3, cursor = "6").nextCursor)
    }

    @Test
    fun Fontsource_TextSearch_MatchesFamilyAndCategoryWords() {
        assertEquals(listOf("Roboto"), titles("robo"))
        assertEquals(listOf("Noto Sans KR"), titles("noto sans"))
        assertTrue("Lobster" in titles("display"))
    }

    @Test
    fun Fontsource_Licenses_OflIsCommercialAndAnUnknownExpressionIsNeverListed() {
        val bebas = provider.search(StoreQuery(text = "bebas", kind = StoreAssetKind.FONT)).items.single()
        assertEquals(LicenseCatalog.OFL_1_1, bebas.license)
        assertEquals(LicenseBadge.ATTRIBUTION, bebas.license?.badge)
        val ubuntu = provider.search(StoreQuery(text = "ubuntu", kind = StoreAssetKind.FONT)).items.single()
        assertEquals(LicenseCatalog.UFL_1_0, ubuntu.license)
        assertFalse("Odd Font" in titles(""))
        assertFalse("Odd Font" in titles("", LicenseFilter.ALL))
        assertTrue(titles("", LicenseFilter.CC0_ONLY).isEmpty())
    }

    @Test
    fun Fontsource_CatalogIsFetchedOnce() {
        titles("")
        titles("inter")
        assertEquals(1, http.gets.count { it == "$api/fonts" })
    }

    @Test
    fun Fontsource_Details_RegularFirstThenEveryStyleThenAll() {
        val details = provider.details(StoreAssetRef("fontsource", "roboto"))
        assertEquals("Roboto", details.summary.title)
        assertEquals(LicenseCatalog.OFL_1_1, details.license)
        assertEquals("https://fontsource.org/fonts/roboto", details.sourceUrl)
        val ids = listOf("ttf-400-normal", "ttf-400-italic", "ttf-700-normal", "ttf-700-italic", ALL_STYLES)
        assertEquals(ids, details.variants.map { it.id })
        val labels = listOf("400", "400 italic", "700", "700 italic", "all (4)")
        assertEquals(labels, details.variants.map { it.resolution })
        assertTrue(details.variants.all { it.format == SourceFormat.TTF })
        assertNull(details.blocker)
    }

    @Test
    fun Fontsource_SingleStyleFamily_HasNoAllVariant() {
        val bebas = provider.details(StoreAssetRef("fontsource", "bebas-neue"))
        assertEquals(listOf("ttf-400-normal"), bebas.variants.map { it.id })
    }

    @Test
    fun Fontsource_Download_TakesTheDefaultSubsetTtf() {
        val details = provider.details(StoreAssetRef("fontsource", "roboto"))
        val bold = provider.resolveDownload(details, details.variants.first { it.id == "ttf-700-italic" })
        assertEquals(listOf("$cdn/roboto@5.3.1/latin-700-italic.ttf"), bold.items.map { it.url })
        assertEquals(listOf("roboto-700-italic.ttf"), bold.items.map { it.relativePath })
        val all = provider.resolveDownload(details, details.variants.last())
        assertEquals(4, all.items.size)
        assertTrue(all.items.all { it.url.contains("/latin-") && it.url.endsWith(".ttf") })
        assertTrue(all.items.all { StorePaths.safeRelative(it.relativePath) == it.relativePath })
        val missing = StoreVariant("ttf-900-normal", SourceFormat.TTF, null, null)
        assertThrows<IllegalArgumentException> { provider.resolveDownload(details, missing) }
    }

    @Test
    fun Fontsource_ImportPlan_KeepsOnlyFonts() {
        val details = provider.details(StoreAssetRef("fontsource", "roboto"))
        val plan = provider.importPlan(details, details.variants.first(), listOf("roboto-400-normal.ttf", "notes.txt"))
        assertEquals(listOf(ImportEntry("roboto-400-normal.ttf", "roboto-400-normal.ttf")), plan.entries)
        assertNull(plan.material)
    }

    @Test
    fun Fontsource_UnsafeFontId_IsRejectedBeforeAnyRequest() {
        assertThrows<IllegalArgumentException> { provider.details(StoreAssetRef("fontsource", "../etc")) }
        assertTrue(http.gets.isEmpty())
    }

    @Test
    fun Fontsource_DownloadAndImport_LandsInFontsAndDecodes() {
        val project = File(tmp, "project").apply { mkdirs() }
        ProjectLayout.create(project)
        val events = mutableListOf<Event>()
        val registry = AssetStoreRegistry(listOf(provider))
        val service = AssetStoreService(registry, http, InlineJobs, { events += it }, { project }, File(tmp, "cache"))
        service.search(StoreQuery(text = "bebas", kind = StoreAssetKind.FONT))
        service.select(service.results.single())
        val details = requireNotNull(service.details) { "no details for the selected font" }
        service.import(details, details.variants.first())
        val request = (events.single() as AssetStoreEvent.ImportRequested).request

        StoreImporter(project, AssetRegistry(project)) { Instant.parse("2026-12-21T12:00:00Z") }.import(request)

        val font = File(project, "Assets/Fonts/bebas-neue.ttf")
        assertTrue(font.isFile)
        val ledger = AttributionLedger.load(project)
        val entry = requireNotNull(ledger.find("fontsource", "bebas-neue")) { "no ledger entry" }
        assertEquals("OFL-1.1", entry.license.spdx)
        assertEquals(listOf("Assets/Fonts/bebas-neue.ttf"), entry.folders)
        val face = AwtFontSource().open(font, 32)
        assertTrue(face.canDisplay('A'.code) && face.advance('A'.code) > 0f)
    }

    @Test
    fun Service_TypeFilter_ListsEveryTypeAndSwitchesToAProviderOfferingIt() {
        val poly = PolyHavenProvider(PolyHavenFixtures.http())
        val registry = AssetStoreRegistry(listOf(poly, provider))
        val service = AssetStoreService(registry, http, InlineJobs, {}, { null }, File(tmp, "cache"))
        assertEquals(listOf(StoreAssetKind.MODEL, StoreAssetKind.TEXTURE_SET, StoreAssetKind.FONT), service.kinds)
        assertEquals(listOf(provider), service.providersFor(StoreAssetKind.FONT))

        service.selectKind(StoreAssetKind.FONT)
        assertEquals("fontsource", service.providerId)
        assertEquals(StoreAssetKind.FONT, service.query.kind)
        assertTrue(service.results.isNotEmpty() && service.results.all { it.kind == StoreAssetKind.FONT })

        service.selectKind(StoreAssetKind.HDRI)
        assertEquals("fontsource", service.providerId, "no provider offers HDRIs here: nothing changes")
        assertEquals(StoreAssetKind.FONT, service.query.kind)

        service.selectKind(StoreAssetKind.TEXTURE_SET)
        assertEquals("polyhaven", service.providerId)
        assertEquals(StoreAssetKind.TEXTURE_SET, service.query.kind)
    }

    private fun titles(text: String, license: LicenseFilter = LicenseFilter.COMMERCIAL_OK): List<String> {
        val query = StoreQuery(text = text, kind = StoreAssetKind.FONT, licenseFilter = license, pageSize = 50)
        return provider.search(query).items.map { it.title }
    }

    private fun page(pageSize: Int, cursor: String? = null): StorePage =
        provider.search(
            StoreQuery(kind = FONT, licenseFilter = LicenseFilter.ALL, cursor = cursor, pageSize = pageSize),
        )

    private fun text(name: String) = String(bytes(name))

    private fun bytes(name: String) =
        FontsourceProviderTest::class.java.getResource("/assetstore/fontsource/$name")
            .let { requireNotNull(it) { "missing fixture $name" } }.readBytes()
}
