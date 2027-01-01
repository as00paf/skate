package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.project.AssetPaths
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Small files (materials, animator controllers) kept in memory; in the editor one that changed since is read again. */
internal class HeldTexts(private val paths: () -> AssetPaths) {
    private class Held(val text: String, val file: File?) {
        private val modified = file?.lastModified()
        private val length = file?.length()
        val isCurrent: Boolean get() = file == null || (file.lastModified() == modified && file.length() == length)
    }

    private val texts = ConcurrentHashMap<String, Held>()

    /** Any thread. Null, and nothing kept, when there is no such file. */
    fun hold(path: String): String? = get(path) ?: read(path)

    private fun read(path: String): String? {
        val file = if (paths().pack?.initialized == true) null else paths().fileOf(path)
        return paths().readText(path)?.also { texts[path] = Held(it, file) }
    }

    operator fun get(path: String): String? = texts[path]?.takeIf { it.isCurrent }?.text

    fun clear() = texts.clear()
}
