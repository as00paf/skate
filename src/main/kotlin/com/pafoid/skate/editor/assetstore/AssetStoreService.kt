package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.events.AssetStoreEvent
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.utils.Hashing
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore

interface StoreJobs {
    fun io(block: () -> Unit)
    fun main(block: () -> Unit)
}

class AssetStoreService(
    val registry: AssetStoreRegistry,
    private val http: StoreHttp,
    private val jobs: StoreJobs,
    private val import: (StoreImportRequest) -> Unit,
    private val projectDir: () -> File?,
    private val cacheDir: File = StorePaths.userCacheDir(),
) {
    var tr: (key: String, args: List<Any>) -> String = { key, args -> (listOf(key) + args).joinToString(" ") }

    var providerId: String = registry.providers.first().id
        private set
    var query: StoreQuery = StoreQuery()
        private set

    var results: List<StoreAssetSummary> = emptyList()
        private set
    var total: Int? = null
        private set
    var nextCursor: String? = null
        private set
    var searching = false
        private set
    var searchError: String? = null
        private set

    var selected: StoreAssetSummary? = null
        private set
    var details: StoreAssetDetails? = null
        private set
    var detailsLoading = false
        private set
    var detailsError: String? = null
        private set

    var download: StoreDownload? = null
        private set
    var lastImport: AssetStoreEvent.ImportFinished? = null
        private set
    var downloadError: String? = null
        private set
    var importWarnings: List<String> = emptyList()
        private set

    var ledger: AttributionLedger = AttributionLedger()
        private set

    private var searchGeneration = 0
    private val thumbnails = ConcurrentHashMap<String, File>()
    private val thumbnailsPending = ConcurrentHashMap.newKeySet<String>()
    private val thumbnailsFailed = ConcurrentHashMap.newKeySet<String>()
    private val thumbnailSlots = Semaphore(4)
    private val fetcher = StoreFetcher(http)

    val provider: AssetStoreProvider
        get() = checkNotNull(registry.get(providerId)) { "No asset store provider '$providerId'" }

    fun selectProvider(id: String) {
        if (id == providerId || registry.get(id) == null) return
        providerId = id
        val kind = query.kind.takeIf { it in provider.kinds } ?: provider.kinds.first()
        search(query.copy(kind = kind))
    }

    val kinds: List<StoreAssetKind> =
        StoreAssetKind.entries.filter { kind -> registry.providers.any { kind in it.kinds } }

    fun providersFor(kind: StoreAssetKind): List<AssetStoreProvider> = registry.providers.filter { kind in it.kinds }

    fun selectKind(kind: StoreAssetKind) {
        if (kind == query.kind) return
        val target = provider.takeIf { kind in it.kinds } ?: providersFor(kind).firstOrNull() ?: return
        providerId = target.id
        search(query.copy(kind = kind))
    }

    fun search(newQuery: StoreQuery) {
        query = newQuery.copy(cursor = null)
        results = emptyList()
        total = null
        nextCursor = null
        runSearch(query, append = false)
    }

    fun loadMore() {
        val cursor = nextCursor ?: return
        if (searching) return
        runSearch(query.copy(cursor = cursor), append = true)
    }

    private fun runSearch(q: StoreQuery, append: Boolean) {
        val generation = ++searchGeneration
        val p = provider
        searching = true
        searchError = null
        jobs.io {
            val result = runCatching { p.search(q) }
            jobs.main {
                if (generation != searchGeneration) return@main
                searching = false
                result.onSuccess { page ->
                    results = if (append) results + page.items else page.items
                    total = page.total
                    nextCursor = page.nextCursor
                }.onFailure { searchError = it.message ?: it.javaClass.simpleName }
            }
        }
    }

    fun select(item: StoreAssetSummary) {
        if (selected?.ref == item.ref && (details != null || detailsLoading)) return
        selected = item
        details = null
        detailsError = null
        detailsLoading = true
        val p = provider
        jobs.io {
            val result = runCatching { p.details(item.ref) }
            jobs.main {
                if (selected?.ref != item.ref) return@main
                detailsLoading = false
                result.onSuccess { details = it }.onFailure { detailsError = it.message ?: it.javaClass.simpleName }
            }
        }
    }

    fun import(target: StoreAssetDetails, variant: StoreVariant) {
        if (download != null) return
        val project = projectDir() ?: run { downloadError = tr("assetstore.error.no_project", emptyList()); return }
        val ref = target.summary.ref
        val p = registry.get(ref.providerId) ?: return
        val job = StoreDownload(target.summary.title)
        download = job
        downloadError = null
        importWarnings = emptyList()
        jobs.io {
            val result = runCatching { fetcher.fetch(p, target, variant, project, job) }
            jobs.main {
                download = null
                result.onSuccess { fetched ->
                    importWarnings = fetched.warnings
                    import(fetched.request)
                }.onFailure { if (it !is StoreCancelledException) downloadError = it.message ?: it.javaClass.simpleName }
            }
        }
    }

    fun importPack(target: StoreAssetDetails?, zip: File) {
        if (download != null) return
        val project = projectDir() ?: run { downloadError = tr("assetstore.error.no_project", emptyList()); return }
        val p = target?.let { registry.get(it.summary.ref.providerId) } ?: provider
        if (!p.manualDownload) return
        val matched = p.matchPack(zip.name)
        if (target != null && matched != null && matched != target.summary.ref) {
            val args = listOf(zip.name, matched.sourceId, target.summary.ref.sourceId)
            downloadError = tr("assetstore.error.wrong_pack", args)
            return
        }
        val ref = target?.summary?.ref ?: matched ?: run {
            downloadError = tr("assetstore.error.unknown_pack", listOf(zip.name))
            return
        }
        val job = StoreDownload(target?.summary?.title ?: ref.sourceId)
        download = job
        downloadError = null
        jobs.io {
            val result = runCatching { fetcher.unpack(p, target ?: p.details(ref), zip, project, job) }
            jobs.main {
                download = null
                result.onSuccess { import(it.request) }
                    .onFailure { if (it !is StoreCancelledException) downloadError = it.message ?: it.javaClass.simpleName }
            }
        }
    }

    fun cancelDownload() {
        download?.cancel?.cancel()
    }

    fun onImportFinished(event: AssetStoreEvent.ImportFinished) {
        lastImport = event
        refreshLedger()
    }

    fun refreshLedger() {
        val dir = projectDir()
        ledger = dir?.let { runCatching { AttributionLedger.load(it) }.getOrNull() } ?: AttributionLedger()
    }

    fun thumbnail(url: String?): File? {
        if (url == null) return null
        thumbnails[url]?.let { return it }
        if (url in thumbnailsFailed) return null
        val dir = File(cacheDir, "thumbs")
        val key = Hashing.sha1(url)
        dir.listFiles { f -> f.isFile && f.name.startsWith("$key.") && !f.name.endsWith(".part") }?.firstOrNull()?.let {
            thumbnails[url] = it
            return it
        }
        if (!thumbnailsPending.add(url)) return null
        jobs.io {
            thumbnailSlots.acquire()
            val file = try {
                val part = File(dir, "$key.part")
                runCatching {
                    val type = http.download(url, emptyMap(), part, CancelToken())
                    val target = File(dir, "$key.${StoreHttp.imageExtension(type) ?: "png"}")
                    target.takeIf { part.renameTo(it) }
                }.getOrNull().also { if (it == null) part.delete() }
            } finally {
                thumbnailSlots.release()
            }
            jobs.main {
                thumbnailsPending.remove(url)
                if (file != null) thumbnails[url] = file else thumbnailsFailed += url
            }
        }
        return null
    }
}
