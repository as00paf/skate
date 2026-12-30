package com.pafoid.skate.editor.assetstore

import java.io.File

interface AssetStoreProvider {
    val id: String
    val displayNameKey: String
    val kinds: Set<StoreAssetKind>
    val poweredByKey: String?

    val manualDownload: Boolean get() = false

    fun matchPack(fileName: String): StoreAssetRef? = null

    fun search(query: StoreQuery): StorePage

    fun pageUrl(ref: StoreAssetRef): String

    fun details(ref: StoreAssetRef): StoreAssetDetails

    fun resolveDownload(details: StoreAssetDetails, variant: StoreVariant): DownloadPlan

    fun postProcess(details: StoreAssetDetails, variant: StoreVariant, stagingDir: File, staged: List<String>): List<String> =
        staged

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
