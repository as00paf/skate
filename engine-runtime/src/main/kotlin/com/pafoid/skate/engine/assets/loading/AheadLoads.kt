package com.pafoid.skate.engine.assets.loading

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/**
 * One kind of asset made before it is used: [decode]d once by any thread, whoever asks for it meanwhile waits, then
 * uploaded into [loaded] on the main thread, whole or in steps. A failed decode is kept for [take] to throw.
 */
internal class AheadLoads<D : Any, T : Any>(
    private val loaded: ResourceCache<T>,
    private val decode: (path: String) -> D,
    private val upload: (D, key: String) -> AssetUpload<T>,
    private val discard: (D) -> Unit,
) {
    private val decoded = ConcurrentHashMap<String, CompletableFuture<Result<D>>>()
    private val uploads = ConcurrentHashMap<String, AssetUpload<T>>()

    /** Decoded, not uploaded yet. */
    val waiting: List<String>
        get() = decoded.filterValues { it.isDone && it.join().isSuccess }.keys.toList() + uploads.keys

    /** Any thread. Returns once [key] is decoded, here or by another thread, with the error if it failed. */
    fun decode(key: String, path: String): Throwable? {
        if (loaded[key] != null || uploads.containsKey(key)) return null
        val mine = CompletableFuture<Result<D>>()
        val other = decoded.putIfAbsent(key, mine)
        if (other == null) mine.complete(runCatching { decode(path) })
        return (other ?: mine).join().exceptionOrNull()
    }

    /** What was decoded ahead, uploaded whole now; null when nothing was. Waits for a decode that is running. */
    fun take(key: String): T? {
        uploads.remove(key)?.let { return it.finish() }
        return decoded.remove(key)?.join()?.getOrThrow()?.let { upload(it, key).finish() }
    }

    /** One step of [key]'s upload into [loaded]. True when there is nothing left to do for it. */
    fun step(key: String): Boolean {
        if (loaded[key] != null) drop(key)
        val running = uploads[key] ?: start(key) ?: return true
        val made = runCatching { if (running.step()) running.finish() else null }
            .onFailure { uploads.remove(key) }.getOrThrow()
        if (made != null) {
            loaded[key] = made
            uploads.remove(key)
        }
        return made != null
    }

    private fun start(key: String): AssetUpload<T>? {
        val data = decoded[key]?.join()?.getOrNull() ?: return null
        return upload(data, key).also {
            uploads[key] = it
            decoded.remove(key)
        }
    }

    /** Frees what was decoded for [key], once a decode that is running ends; an upload that began is finished. */
    fun drop(key: String) {
        decoded.remove(key)?.thenAccept { it.onSuccess(discard) }
        uploads.remove(key)?.let { running ->
            val made = running.finish()
            if (loaded[key] == null) loaded[key] = made
        }
    }

    fun dropAll() = (decoded.keys + uploads.keys).forEach(::drop)
}
