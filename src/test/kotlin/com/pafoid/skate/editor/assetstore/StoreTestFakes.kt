package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.assetstore.providers.polyhaven.PolyHavenProvider
import java.io.File

/** In-memory [StoreHttp]: no sockets in unit tests (AST-16 §10). */
class FakeStoreHttp(private val routes: MutableMap<String, ByteArray> = mutableMapOf()) : StoreHttp {
    val gets = mutableListOf<String>()
    val downloads = mutableListOf<String>()
    var failDownloads = false
    var contentType: String? = null
    private val headers = mutableMapOf<String, Map<String, List<String>>>()

    fun route(url: String, body: String) = apply { routes[url] = body.toByteArray() }
    fun route(url: String, body: String, responseHeaders: Map<String, List<String>>) = apply {
        routes[url] = body.toByteArray()
        headers[url] = responseHeaders
    }
    fun route(url: String, body: ByteArray) = apply { routes[url] = body }

    override fun get(url: String, headers: Map<String, String>): HttpResult {
        gets += url
        return routes[url]?.let { HttpResult(200, it, this.headers[url].orEmpty()) } ?: HttpResult(404, "not found".toByteArray())
    }

    override fun download(url: String, headers: Map<String, String>, target: File, cancel: CancelToken, progress: (Long, Long?) -> Unit): String? {
        downloads += url
        if (cancel.isCancelled) throw StoreCancelledException()
        if (failDownloads) throw StoreHttpException(500, "boom")
        val body = routes[url] ?: throw StoreHttpException(404, "not found: $url")
        target.parentFile?.mkdirs()
        target.writeBytes(body)
        progress(body.size.toLong(), body.size.toLong())
        return contentType
    }
}

/** Runs everything inline, so service state is final when the call returns. */
object InlineJobs : StoreJobs {
    override fun io(block: () -> Unit) = block()
    override fun main(block: () -> Unit) = block()
}

object PolyHavenFixtures {
    private fun text(name: String): String =
        PolyHavenFixtures::class.java.getResource("/assetstore/polyhaven/$name")!!.readText()

    /** Poly Haven API responses recorded on 2026-11-06 (trimmed catalogs). */
    fun http(): FakeStoreHttp = FakeStoreHttp()
        .route("${PolyHavenProvider.API_BASE}/assets?type=models", text("assets_models.json"))
        .route("${PolyHavenProvider.API_BASE}/assets?type=textures", text("assets_textures.json"))
        .route("${PolyHavenProvider.API_BASE}/search?q=chair&t=models&limit=200", text("search_chair_models.json"))
        .route("${PolyHavenProvider.API_BASE}/info/WoodenTable_01", text("info_WoodenTable_01.json"))
        .route("${PolyHavenProvider.API_BASE}/files/WoodenTable_01", text("files_WoodenTable_01.json"))
        .route("${PolyHavenProvider.API_BASE}/info/rock_wall_08", text("info_rock_wall_08.json"))
        .route("${PolyHavenProvider.API_BASE}/files/rock_wall_08", text("files_rock_wall_08.json"))
}

fun cc0Details(sourceId: String = "WoodenTable_01", kind: StoreAssetKind = StoreAssetKind.MODEL, license: LicenseInfo = LicenseCatalog.CC0) =
    StoreAssetDetails(
        summary = StoreAssetSummary(StoreAssetRef("polyhaven", sourceId), "Wooden Table 01", kind, null, license, listOf("Ethan Place")),
        description = null,
        sourceUrl = "https://polyhaven.com/a/$sourceId",
        authors = listOf(Author("Ethan Place")),
        license = license,
        variants = listOf(StoreVariant("gltf-1k", SourceFormat.GLTF, "1k", 10)),
    )

/**
 * A project folder inside [tmp] spelled so that `canonicalFile != absoluteFile`, as on GitHub's Windows runner whose
 * temp dir is an 8.3 short path (`RUNNER~1`): the 8.3 name on Windows, a symlink elsewhere, else `<dir>/x/..`.
 */
fun nonCanonicalProjectRoot(tmp: File): File {
    val real = File(tmp, "longprojectname").apply { mkdirs() }
    File(tmp, "LONGPR~1").takeIf { it.isDirectory }?.let { return it }
    runCatching { java.nio.file.Files.createSymbolicLink(File(tmp, "link").toPath(), real.toPath()).toFile() }
        .getOrNull()?.takeIf { it.canonicalFile != it.absoluteFile }?.let { return it }
    return File(real, "x/..").also { File(real, "x").mkdirs() }
}

/** Hugging Face Hub responses for `nvidia/simready-assets`, recorded on 2026-11-25 (root listing trimmed to 2 pages). */
object SimReadyFixtures {
    const val REPO = "nvidia/simready-assets"
    const val SHA = "99bb6c7c1247ff3a1f63e484996336e9e35b9cf8"
    const val PACKAGE = "cleaning_barSoap_d01"
    const val SOURCE_ID = "$REPO/$PACKAGE"
    const val HUB = com.pafoid.skate.editor.assetstore.providers.simready.SimReadyProvider.HUB
    const val ROOT_PAGE_2 = "$HUB/api/datasets/$REPO/tree/$SHA?cursor=page2"

    private fun text(name: String): String =
        SimReadyFixtures::class.java.getResource("/assetstore/simready/$name")!!.readText()

    fun resolve(path: String) = "$HUB/datasets/$REPO/resolve/$SHA/$path"

    fun http(): FakeStoreHttp = FakeStoreHttp()
        .route("$HUB/api/datasets/$REPO?${com.pafoid.skate.editor.assetstore.providers.simready.SimReadyProvider.INFO_FIELDS}", text("info.json"))
        .route("$HUB/api/datasets/$REPO/tree/$SHA", text("tree_root_page1.json"), mapOf("Link" to listOf("<$ROOT_PAGE_2>; rel=\"next\"")))
        .route(ROOT_PAGE_2, text("tree_root_page2.json"))
        .route("$HUB/api/datasets/$REPO/tree/$SHA/$PACKAGE?recursive=true", text("tree_$PACKAGE.json"))
        .route(resolve("$PACKAGE/.metadata/com.nvidia.simready.root_usds.json"), text("root_usds_$PACKAGE.json"))
        .route(resolve("$PACKAGE/com.nvidia.simready.packaging.json"), text("packaging_$PACKAGE.json"))
}
