package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.assetimport.osm.map.TileKey
import com.pafoid.skate.editor.assetstore.CancelToken

/**
 * The map's tile textures (AST-17 §3.1, EDT-71): each frame the widget asks for the tiles in view ([frame]); missing
 * ones are loaded on a worker ([load]: fetch, decode, rasterise, pixels) and uploaded on the main thread ([upload]).
 *
 * The tile usage policy in code: only the tiles asked for this frame are requested, nearest the centre first (the
 * order of `wanted`), at most [maxInFlight] at a time; a request whose tile left the view is cancelled; a tile that
 * could not be loaded is retried after [retryMs] at the earliest (no retry storm offline). Textures live in an LRU of
 * [capacity] tiles; evicted ones are [release]d. [P] is the worker's result (pixels), [T] the texture.
 * Main thread, except [load].
 */
class MapTileTextures<P : Any, T : Any>(
    private val load: (TileKey, CancelToken) -> P?,
    private val upload: (P) -> T?,
    private val release: (T) -> Unit,
    private val discard: (P) -> Unit = {},
    private val io: (() -> Unit) -> Unit,
    private val main: (() -> Unit) -> Unit,
    private val capacity: Int = DEFAULT_CAPACITY,
    private val maxInFlight: Int = MAX_IN_FLIGHT,
    private val retryMs: Long = RETRY_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val textures = LinkedHashMap<TileKey, T>(16, 0.75f, true)
    private val inFlight = HashMap<TileKey, CancelToken>()
    private val failedAt = HashMap<TileKey, Long>()

    /** Tiles being loaded (tests, the "loading" spinner). */
    val loading: Set<TileKey> get() = inFlight.keys

    /** Textures held (tests). */
    val size: Int get() = textures.size

    /**
     * The textures of [wanted] that are ready, in a map; starts loading the missing ones in [wanted] order and cancels
     * requests for tiles no longer wanted.
     */
    fun frame(wanted: List<TileKey>): Map<TileKey, T> {
        val want = wanted.toHashSet()
        inFlight.entries.removeAll { (key, token) -> (key !in want).also { if (it) token.cancel() } }
        val now = clock()
        val ready = HashMap<TileKey, T>()
        for (key in wanted) {
            val texture = textures[key] // touches the LRU
            if (texture != null) { ready[key] = texture; continue }
            if (key in inFlight || inFlight.size >= maxInFlight) continue
            val failed = failedAt[key]
            if (failed != null && now - failed < retryMs) continue
            start(key)
        }
        return ready
    }

    private fun start(key: TileKey) {
        val token = CancelToken()
        inFlight[key] = token
        io {
            val pixels = try {
                if (token.isCancelled) null else load(key, token)
            } catch (_: Exception) {
                null
            }
            main { finish(key, token, pixels) }
        }
    }

    private fun finish(key: TileKey, token: CancelToken, pixels: P?) {
        if (inFlight[key] === token) inFlight.remove(key)
        if (token.isCancelled) { pixels?.let(discard); return }
        if (pixels == null) { failedAt[key] = clock(); return }
        val texture = try { upload(pixels) } catch (_: Exception) { null }
        if (texture == null) { failedAt[key] = clock(); return }
        failedAt.remove(key)
        textures.put(key, texture)?.let(release)
        while (textures.size > capacity) {
            val oldest = textures.keys.first()
            textures.remove(oldest)?.let(release)
        }
    }

    /** Releases every texture and cancels every request (the dialog closed, or the tile source changed). */
    fun clear() {
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        textures.values.forEach(release)
        textures.clear()
        failedAt.clear()
    }

    companion object {
        /** OpenFreeMap allows 4 parallel requests; applied to every source. */
        const val MAX_IN_FLIGHT = 4
        const val DEFAULT_CAPACITY = 256
        const val RETRY_MS = 30_000L
    }
}
