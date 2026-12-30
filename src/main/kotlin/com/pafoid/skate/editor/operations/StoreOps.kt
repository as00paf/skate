package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.assetstore.AssetStoreProvider
import com.pafoid.skate.editor.assetstore.FetchedAsset
import com.pafoid.skate.editor.assetstore.LicenseFilter
import com.pafoid.skate.editor.assetstore.STORE_NAMES
import com.pafoid.skate.editor.assetstore.StoreAssetDetails
import com.pafoid.skate.editor.assetstore.StoreAssetKind
import com.pafoid.skate.editor.assetstore.StoreAssetRef
import com.pafoid.skate.editor.assetstore.StoreDownload
import com.pafoid.skate.editor.assetstore.StoreQuery
import com.pafoid.skate.editor.assetstore.StoreVariant
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

object StoreOps {
    data class Search(
        val text: String,
        val store: String?,
        val kind: StoreAssetKind?,
        val license: LicenseFilter,
        val limit: Int,
        val cursor: String?,
    )

    private val LICENSES = mapOf(
        "all" to LicenseFilter.ALL,
        "commercial" to LicenseFilter.COMMERCIAL_OK,
        "cc0" to LicenseFilter.CC0_ONLY,
    )

    private val KINDS =
        listOf(StoreAssetKind.MODEL, StoreAssetKind.TEXTURE_SET, StoreAssetKind.FONT).associateBy(::kindName)

    private fun optional(name: String, type: OpParamType, doc: String) =
        OpParam(name, type, required = false, doc = doc)

    val searchStores = object : Operation<Search>(
        "asset.searchStores",
        "Searches the stores of the editor's Asset Store window: $STORE_NAMES. Each result has its license, " +
            "authors and page; download one with asset.downloadStoreAsset",
        OpKind.QUERY,
        listOf(
            optional("text", OpParamType.STRING, "Words to look for; default: the store's first assets"),
            optional("store", OpParamType.STRING, "One store id; default: every store that has the kind"),
            optional("kind", OpParamType.STRING, "${KINDS.keys.joinToString()}; default model, or what the store has"),
            optional(
                "license", OpParamType.STRING,
                "all (default), commercial (a clear license that allows commercial use) or cc0. " +
                    "Assets known to be non-commercial or under an unknown license are never listed",
            ),
            optional("limit", OpParamType.INT, "Results per store, 1 to $MAX_LIMIT; default $DEFAULT_LIMIT"),
            optional("cursor", OpParamType.STRING, "A store's 'next' from the last search; needs 'store'"),
        ),
    ) {
        override fun parse(args: OpArgs): Search {
            val search = Search(
                text = args.optString("text").orEmpty(),
                store = args.optString("store"),
                kind = args.optString("kind")?.let { choice("kind", it, KINDS) },
                license = choice("license", args.optString("license") ?: "all", LICENSES),
                limit = args.int("limit", DEFAULT_LIMIT),
                cursor = args.optString("cursor"),
            )
            if (search.limit !in 1..MAX_LIMIT) throw OpFailure("'limit' must be from 1 to $MAX_LIMIT")
            if (search.cursor != null && search.store == null) {
                throw OpFailure("'cursor' needs 'store': each store has its own pages")
            }
            return search
        }

        override fun run(session: EditorSession, args: Search): OpResult {
            val one = args.store?.let { session.store(it) }
            val kind = args.kind ?: defaultKind(one)
            if (one != null && kind !in one.kinds) {
                val offered = one.kinds.joinToString(transform = ::kindName)
                throw OpFailure("${one.id} has no ${kindName(kind)} (it has: $offered)")
            }
            val stores = one?.let(::listOf) ?: session.assetStores.registry.providers.filter { kind in it.kinds }
            val query = StoreQuery(args.text, kind, args.license, args.cursor, args.limit)
            val pages = stores.map { it to runCatching { it.search(query) } }
            if (pages.isNotEmpty() && pages.all { (_, page) -> page.isFailure }) {
                val reasons = pages.map { (store, page) -> storeFailure(store, page.exceptionOrNull()) }
                throw OpFailure(reasons.joinToString("; "))
            }
            return OpResult.Ok(buildJsonObject {
                put("results", buildJsonArray {
                    pages.forEach { (store, page) ->
                        page.getOrNull()?.items?.forEach { add(storeResult(store, it)) }
                    }
                })
                put("stores", buildJsonArray { pages.forEach { (store, page) -> add(storePageReport(store, page)) } })
            })
        }
    }

    private fun defaultKind(store: AssetStoreProvider?): StoreAssetKind =
        if (store == null || StoreAssetKind.MODEL in store.kinds) StoreAssetKind.MODEL else store.kinds.first()

    data class AssetId(val store: String, val id: String)

    private val ASSET_ID = listOf(
        OpParam("store", OpParamType.STRING, required = true, doc = "The store's id, from asset.searchStores"),
        OpParam("id", OpParamType.STRING, required = true, doc = "The asset's id, from asset.searchStores"),
    )

    val getStoreAsset = object : Operation<AssetId>(
        "asset.getStoreAsset",
        "Shows an asset of a store: its license, authors, page, and the variants asset.downloadStoreAsset takes",
        OpKind.QUERY,
        ASSET_ID,
    ) {
        override fun parse(args: OpArgs) = AssetId(args.string("store"), args.string("id"))

        override fun run(session: EditorSession, args: AssetId): OpResult {
            val store = session.store(args.store)
            val details = details(store, args.id)
            return OpResult.Ok(buildJsonObject {
                putStoreAsset(store, details)
                details.description?.let { put("description", it) }
                put("variants", buildJsonArray { details.variants.forEach { add(variantJson(it)) } })
                details.blocker?.let { put("blocked", it) }
            })
        }
    }

    data class Download(val asset: AssetId, val variant: String?, val file: String?)

    val downloadStoreAsset = object : Operation<Download>(
        "asset.downloadStoreAsset",
        "Downloads an asset of a store and imports it into Assets with its credit, as the Asset Store window does " +
            "(one undo step). Kenney and Quaternius packs are downloaded by hand from their page: pass the zip as " +
            "'file'. An asset with no clear license is refused",
        OpKind.EDIT,
        ASSET_ID + listOf(
            optional("variant", OpParamType.STRING, "A variant id from asset.getStoreAsset; default: the first one"),
            optional(
                "file", OpParamType.PATH,
                "The zip downloaded by hand (kenney, quaternius), absolute or relative to the project",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Download {
            val asset = AssetId(args.string("store"), args.string("id"))
            return Download(asset, args.optString("variant"), args.optString("file"))
        }

        override fun run(session: EditorSession, args: Download): OpResult {
            val projectDir = session.projectFile.parentFile.absoluteFile
            val store = session.store(args.asset.store)
            val details = details(store, args.asset.id)
            if (!details.license.isKnown) {
                throw OpFailure("${details.summary.title} was not imported. $UNCLEAR_LICENSE: ${details.sourceUrl}")
            }
            val variant = variant(details, args.variant)
            val job = StoreDownload(details.summary.title)
            val fetcher = session.assetStores.fetcher
            if (store.manualDownload) {
                val zip = packZip(session, store, details, args.file)
                return import(session, store, attempt(store) { fetcher.unpack(store, details, zip, projectDir, job) })
            }
            if (args.file != null) throw OpFailure("${store.id} assets are downloaded for you: leave out 'file'")
            return import(session, store, attempt(store) { fetcher.fetch(store, details, variant, projectDir, job) })
        }
    }

    private fun import(session: EditorSession, store: AssetStoreProvider, fetched: FetchedAsset): OpResult {
        val request = fetched.request
        val result = AssetOps.importStoreAsset.run(session, AssetOps.StoreImport(request, wait = true))
        val data = (result as? OpResult.Ok)?.data as? JsonObject ?: return result
        val projectDir = session.projectFile.parentFile
        return OpResult.Ok(buildJsonObject {
            data.forEach { (key, value) -> put(key, value) }
            putStoreAsset(store, request.details)
            put("variant", request.variant.id)
            put("creditFile", AssetOps.relativePath(AttributionLedger.file(projectDir), projectDir))
            put("warnings", textArray(fetched.warnings))
        })
    }

    private fun variant(details: StoreAssetDetails, id: String?): StoreVariant {
        val variants = details.variants
        if (variants.isEmpty()) throw OpFailure("${details.summary.title} has nothing to download")
        return variants.firstOrNull { id == null || it.id == id }
            ?: throw OpFailure("No variant '$id' (${details.summary.title} has: ${variants.joinToString { it.id }})")
    }

    private fun packZip(
        session: EditorSession,
        store: AssetStoreProvider,
        details: StoreAssetDetails,
        path: String?,
    ): File {
        val zip = path?.let { OpTargets.projectFile(session, it) }
        val matched = zip?.let { store.matchPack(it.name) }
        val wanted = details.summary.ref
        val problem = when {
            zip == null -> "${store.id} packs are downloaded by hand: get the zip from ${details.sourceUrl}, " +
                "then run this again with its path as 'file'"
            !zip.isFile -> "File not found: $path"
            matched != null && matched != wanted ->
                "${zip.name} is the pack '${matched.sourceId}', not '${wanted.sourceId}'"
            else -> return zip
        }
        throw OpFailure(problem)
    }

    private fun EditorSession.store(id: String): AssetStoreProvider = assetStores.registry.get(id)
        ?: throw OpFailure("Unknown store '$id' (stores: ${assetStores.registry.providers.joinToString { it.id }})")

    private fun details(store: AssetStoreProvider, id: String): StoreAssetDetails =
        attempt(store) { store.details(StoreAssetRef(store.id, id)) }

    private fun <T> attempt(store: AssetStoreProvider, block: () -> T): T =
        runCatching(block).getOrElse { throw OpFailure(storeFailure(store, it)) }

    private fun <T> choice(param: String, value: String, options: Map<String, T>): T =
        options[value.lowercase()] ?: throw OpFailure("'$param' must be one of ${options.keys.joinToString()}")

    val all: List<Operation<*>> = listOf(searchStores, getStoreAsset, downloadStoreAsset)
}

private const val DEFAULT_LIMIT = 20
private const val MAX_LIMIT = 100
