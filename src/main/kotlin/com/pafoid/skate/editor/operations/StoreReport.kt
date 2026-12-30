package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.assetstore.AssetStoreProvider
import com.pafoid.skate.editor.assetstore.LicenseInfo
import com.pafoid.skate.editor.assetstore.StoreAssetDetails
import com.pafoid.skate.editor.assetstore.StoreAssetKind
import com.pafoid.skate.editor.assetstore.StoreAssetSummary
import com.pafoid.skate.editor.assetstore.StoreHttpException
import com.pafoid.skate.editor.assetstore.StorePage
import com.pafoid.skate.editor.assetstore.StoreVariant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val UNCLEAR_LICENSE = "No clear license: check the asset's page before you use it"

private val ACCOUNT_STATUSES = setOf(401, 403)

internal fun kindName(kind: StoreAssetKind): String = kind.name.lowercase()

internal fun storeFailure(store: AssetStoreProvider, error: Throwable?): String {
    val needsAccount = error is StoreHttpException && error.status in ACCOUNT_STATUSES
    return if (needsAccount) {
        "${store.id} needs an account or an access key for this, and Skate has none for it: " +
            "download it from the store's site by hand"
    } else {
        "${store.id}: ${error?.message ?: error?.javaClass?.simpleName}"
    }
}

internal fun storeResult(store: AssetStoreProvider, item: StoreAssetSummary): JsonObject = buildJsonObject {
    put("store", store.id)
    put("id", item.ref.sourceId)
    put("title", item.title)
    put("kind", kindName(item.kind))
    put("license", licenseJson(item.license))
    put("authors", textArray(item.authors))
    put("page", store.pageUrl(item.ref))
}

internal fun JsonObjectBuilder.putStoreAsset(store: AssetStoreProvider, details: StoreAssetDetails) {
    val summary = details.summary.copy(license = details.license, authors = details.authors.map { it.name })
    storeResult(store, summary).forEach { (key, value) -> put(key, value) }
    put("page", details.sourceUrl)
    put("download", downloadMode(store))
}

internal fun storePageReport(store: AssetStoreProvider, page: Result<StorePage>): JsonObject = buildJsonObject {
    put("id", store.id)
    put("download", downloadMode(store))
    page.onSuccess { found ->
        found.total?.let { put("total", it) }
        found.nextCursor?.let { put("next", it) }
    }.onFailure { put("error", storeFailure(store, it)) }
}

internal fun variantJson(variant: StoreVariant): JsonObject = buildJsonObject {
    put("id", variant.id)
    put("format", variant.format.name.lowercase())
    variant.resolution?.let { put("resolution", it) }
    variant.sizeBytes?.let { put("bytes", it) }
}

internal fun textArray(texts: List<String>) = buildJsonArray { texts.forEach { add(JsonPrimitive(it)) } }

private fun licenseJson(license: LicenseInfo?): JsonObject = buildJsonObject {
    if (license == null || !license.isKnown) {
        put("clear", false)
        put("note", UNCLEAR_LICENSE)
        return@buildJsonObject
    }
    put("clear", true)
    put("spdx", license.spdx)
    put("name", license.name)
    put("url", license.url)
    put("creditRequired", license.attributionRequired)
    put("commercialUse", license.commercialUse)
    put("derivatives", license.derivatives)
    put("shareAlike", license.shareAlike)
}

private fun downloadMode(store: AssetStoreProvider) = if (store.manualDownload) "by hand" else "direct"
