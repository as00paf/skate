package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.assets.data.Texture
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Textures standing in for files that could not be read. Each shows the default image but keeps its own reference, so
 * saving what uses it does not lose the file. The image belongs to the default texture: [detach] before freeing one.
 */
internal class TexturePlaceholders {
    private class Entry(val texture: Texture, val stamp: Pair<Long, Long>)

    private val entries = ConcurrentHashMap<String, Entry>()

    /** True when the file of [key] could not be read before and has changed since. */
    fun isOutdated(key: String): Boolean = entries[key]?.let { it.stamp != stampOf(key) } ?: false

    fun create(key: String, reference: String, default: Texture): Texture {
        val texture = entries[key]?.texture
            ?: default.copy(filePath = reference).also { it.adopt(default) }
        entries[key] = Entry(texture, stampOf(key))
        return texture
    }

    fun detach(texture: Texture) {
        if (entries.values.removeIf { it.texture === texture }) {
            texture.rhi = null
            texture.texId = -1
        }
    }

    /** Everything that shows the placeholder shows [loaded] from now on. */
    fun fill(texture: Texture, loaded: Texture) {
        detach(texture)
        texture.width = loaded.width
        texture.height = loaded.height
        texture.depth = loaded.depth
        texture.channels = loaded.channels
        texture.flip = loaded.flip
        texture.filePath = loaded.filePath
        texture.adopt(loaded)
    }

    private fun stampOf(key: String) = File(key).let { it.lastModified() to it.length() }
}
