package com.pafoid.skate.editor.assetstore

import java.io.File

interface AssetStoreProvider {
    /** Stable, lowercase; used in staging paths (`.skate/cache/store/<id>/…`), `.meta` store keys and the ledger. */
    val id: String
    val displayNameKey: String
    val kinds: Set<StoreAssetKind>
    val poweredByKey: String?

    /**
     * True for libraries without a download API (Kenney, Quaternius): the user downloads the pack from its page and
     * imports the zip with "Import downloaded pack…"; [resolveDownload] is never called.
     */
    val manualDownload: Boolean get() = false

    fun matchPack(fileName: String): StoreAssetRef? = null

    fun search(query: StoreQuery): StorePage

    fun details(ref: StoreAssetRef): StoreAssetDetails

    /** Fresh URLs for [variant]; called right before each download and never cached. */
    fun resolveDownload(details: StoreAssetDetails, variant: StoreVariant): DownloadPlan

    /** Runs on the IO worker after the download, inside [stagingDir] only (unzip, texture packing). */
    fun postProcess(details: StoreAssetDetails, variant: StoreVariant, stagingDir: File, staged: List<String>): List<String> = staged

    /**
     * Like [postProcess], for providers that also convert (SimReady: USD → glTF) and so add ledger modifications or
     * warnings for the user.
     */
    fun prepare(details: StoreAssetDetails, variant: StoreVariant, stagingDir: File, staged: List<String>, cancel: CancelToken): PreparedFiles =
        PreparedFiles(postProcess(details, variant, stagingDir, staged))

    fun importPlan(details: StoreAssetDetails, variant: StoreVariant, staged: List<String>): ImportPlan
}

data class PreparedFiles(val staged: List<String>, val modifications: List<String> = emptyList(), val warnings: List<String> = emptyList())

class AssetStoreRegistry(val providers: List<AssetStoreProvider>) {
    init {
        require(providers.map { it.id }.toSet().size == providers.size) { "Duplicate provider id" }
        providers.forEach { require(StorePaths.isSafeSegment(it.id)) { "Provider id '${it.id}' is not a safe folder name" } }
    }

    fun get(id: String): AssetStoreProvider? = providers.firstOrNull { it.id == id }
}
