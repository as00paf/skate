package com.pafoid.skate.editor.ui.windows.assetBrowser

import java.io.File

class ThumbnailModels<T : Any>(private val request: (File) -> T, private val release: (T) -> Unit) {
    private class Loaded<T>(val key: File, val ticket: T)

    private val held = HashMap<File, Loaded<T>>()

    fun get(model: File, key: File): T {
        held[model]?.let { if (it.key == key) return it.ticket }
        release(model)
        return request(model).also { held[model] = Loaded(key, it) }
    }

    fun release(model: File) {
        held.remove(model)?.let { release(it.ticket) }
    }

    fun clear() = held.keys.toList().forEach(::release)
}
