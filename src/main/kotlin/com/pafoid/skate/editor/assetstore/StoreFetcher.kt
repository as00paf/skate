package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.assetstore.providers.catalog.CatalogPackProvider.Companion.PACK_MAX_ENTRIES
import java.io.File
import java.io.IOException

class StoreDownload(val title: String, val cancel: CancelToken = CancelToken()) {
    @Volatile var done: Long = 0

    @Volatile var total: Long? = null

    @Volatile var converting: Boolean = false
    val fraction: Float get() = total?.takeIf { it > 0 }?.let { (done.toFloat() / it).coerceIn(0f, 1f) } ?: 0f

    fun throwIfCancelled() {
        if (cancel.isCancelled) throw StoreCancelledException()
    }
}

class FetchedAsset(val request: StoreImportRequest, val warnings: List<String> = emptyList())

class StoreFetcher(http: StoreHttp) {
    private val downloader = StagingDownloader(http)

    fun fetch(
        provider: AssetStoreProvider,
        details: StoreAssetDetails,
        variant: StoreVariant,
        projectDir: File,
        job: StoreDownload,
    ): FetchedAsset {
        details.blocker?.let { throw IOException(it) }
        val staging = staging(projectDir, details, variant)
        val plan = provider.resolveDownload(details, variant)
        val staged = downloader.download(plan, staging, job.cancel) { done, total ->
            job.done = done
            job.total = total
        }
        job.throwIfCancelled()
        job.converting = variant.format == SourceFormat.USD
        val prepared = provider.prepare(details, variant, staging, staged, job.cancel)
        job.throwIfCancelled()
        val importPlan = provider.importPlan(details, variant, prepared.staged)
        if (importPlan.entries.isEmpty()) throw IOException("Nothing importable in ${details.summary.title}")
        val request = StoreImportRequest(details, variant, staging, importPlan, prepared.modifications)
        return FetchedAsset(request, prepared.warnings)
    }

    fun unpack(
        provider: AssetStoreProvider,
        details: StoreAssetDetails,
        zip: File,
        projectDir: File,
        job: StoreDownload,
    ): FetchedAsset {
        val variant = details.variants.first()
        val staging = staging(projectDir, details, variant)
        staging.deleteRecursively()
        val staged = StoreZip.extract(zip, staging, maxEntries = PACK_MAX_ENTRIES) { StoreFormats.isImportable(it) }
        job.throwIfCancelled()
        val plan = provider.importPlan(details, variant, staged)
        if (plan.entries.isEmpty()) {
            throw IOException("${zip.name} has no glTF, GLB or OBJ models (FBX and Blend packs are not importable yet)")
        }
        return FetchedAsset(StoreImportRequest(details, variant, staging, plan))
    }

    private fun staging(projectDir: File, details: StoreAssetDetails, variant: StoreVariant): File {
        val ref = details.summary.ref
        StorePaths.ensureHiddenDir(projectDir)
        return StorePaths.stagingDir(projectDir, ref.providerId, ref.sourceId, variant.id)
    }
}
