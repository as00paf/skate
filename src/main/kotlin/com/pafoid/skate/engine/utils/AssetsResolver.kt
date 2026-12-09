package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.fileExtension
import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Reads assets out of an exported `game.bin`. Project files are packed under the absolute path they had at export
 * time; [find] also accepts the same path with other separators or `..` segments, and project-relative paths
 * (`Assets/Materials/rock.skmat`), which is how scenes and `.skmat` files may refer to them.
 */
class AssetsResolver(
    val serializer: Serializer,
    val logger: LoggerService
) {
    lateinit var assetsAtlas: Atlas
    lateinit var source: PackSource
    var headerOffset: Int = 0

    @Volatile
    var initialized = false

    /** Resolved entries by requested path (null results are not kept): chunk streaming looks the same paths up often. */
    private val found = ConcurrentHashMap<String, AssetInfo>()

    fun read(info: AssetInfo): ByteArray =
        PackBuilder.unpack(source.read(info.position.toLong() + headerOffset, info.size), info.compressed)

    /**
     * [length] bytes at [offset] inside the stored data of [info], read without touching the rest of the pack (AST-40).
     * Null when the entry is gzipped (it has to be read whole) or the range lies outside it.
     */
    fun readRange(info: AssetInfo, offset: Int, length: Int): ByteArray? {
        if (info.compressed || offset < 0 || length < 0 || offset.toLong() + length > info.size) return null
        return source.read(info.position.toLong() + headerOffset + offset, length)
    }

    fun initialize(atlas: Atlas, binData: ByteArray, headerOffset: Int) = initialize(atlas, ByteArrayPackSource(binData), headerOffset)

    /** Serves entries from [source], whose entries start [headerOffset] bytes in (after the atlas header). */
    fun initialize(atlas: Atlas, source: PackSource, headerOffset: Int) {
        this.assetsAtlas = atlas
        this.source = source
        this.headerOffset = headerOffset
        found.clear()
        initialized = true
    }

    /** The packed entry for [path], or null (also before [initialize]). */
    fun find(path: String): AssetInfo? {
        if (!initialized || path.isBlank()) return null
        found[path]?.let { return it }
        return search(path)?.also { found[path] = it }
    }

    private fun search(path: String): AssetInfo? {
        val extension = path.fileExtension()
        val candidates = listOf(extension, extension.lowercase()).distinct().flatMap { assetsAtlas[it].orEmpty() }
        candidates.firstOrNull { it.path == path }?.let { return it }
        val wanted = normalize(path)
        candidates.firstOrNull { normalize(it.path) == wanted }?.let { return it }
        if (File(path).isAbsolute) return null
        val suffix = "/" + wanted.trimStart('/')
        return candidates.filter { normalize(it.path).endsWith(suffix, ignoreCase = true) }.minByOrNull { it.path.length }
    }

    /** Original bytes of the packed asset at [path], or null (logged) when it is not in the pack. */
    fun resolveBytes(path: String): ByteArray? {
        if (!initialized) {
            logger.logEngine("AssetsResolver must be initialized first", LogLevel.ERROR)
            return null
        }
        val info = find(path) ?: run {
            logger.logEngine("Could not resolve data for path: $path", LogLevel.ERROR)
            return null
        }
        return read(info)
    }

    /** Original bytes of every packed entry whose path matches [filter], keyed by path; empty before [initialize]. */
    fun readAll(filter: (String) -> Boolean): Map<String, ByteArray> {
        if (!initialized) return emptyMap()
        return assetsAtlas.values.flatten().filter { filter(it.path) }.associate { it.path to read(it) }
    }

    inline fun <reified T> resolve(path: String): T? {
        val bytes = resolveBytes(path) ?: return null
        return serializer.decode<T>(bytes.toString(Charsets.UTF_8))
    }

    /** The asset in native memory; the caller frees it with `NativeMemory.free`. */
    fun resolveData(path: String): ByteBuffer? {
        val bytes = resolveBytes(path) ?: return null
        val data = NativeMemory.alloc(bytes.size)
        data.put(bytes)
        data.flip()
        return data
    }

    fun resolveModel(path: String): ByteBuffer? {
        val bytes = resolveBytes(path) ?: return null
        val data = ByteBuffer.allocateDirect(bytes.size)
        data.put(bytes)
        data.flip()
        return data
    }

    private companion object {
        /** Forward slashes, no `.`/`..` segments, drive letter in lower case. */
        fun normalize(path: String): String {
            val unified = path.replace('\\', '/')
            val absolute = unified.startsWith("/") || Regex("^[A-Za-z]:/").containsMatchIn(unified)
            val parts = ArrayDeque<String>()
            unified.split('/').forEach { part ->
                when (part) {
                    "", "." -> Unit
                    ".." -> if (parts.isNotEmpty() && parts.last() != "..") parts.removeLast() else parts.addLast(part)
                    else -> parts.addLast(part)
                }
            }
            val joined = parts.joinToString("/")
            val lead = if (unified.startsWith("/")) "/" else ""
            return if (absolute && joined.length > 1 && joined[1] == ':') joined[0].lowercaseChar() + joined.substring(1) else lead + joined
        }
    }
}
