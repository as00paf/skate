package com.pafoid.skate.engine.assets.pack

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * A pack carried inside the game jar (AST-43, `docs/design/AST-43.md`). `game.bin` is a STORED entry, so its bytes
 * sit unchanged at [Index.binOffset] in the jar and are read in place, as a loose `game.bin` is (AST-40).
 */
object EmbeddedPack {
    const val DIR = "skate-pack/"
    const val BIN = DIR + "game.bin"
    const val MANIFEST = DIR + "manifest.json"
    const val SETTINGS = DIR + "game.settings.json"
    const val CREDITS = DIR + "CREDITS.txt"
    const val INDEX = DIR + "index.json"
    const val SCHEMA = 1

    /** Where `game.bin` lies in the jar; [debug] is set by a Debug export, which cannot pass `-Dskate.debug` to a jar. */
    @Serializable
    data class Index(val schema: Int = SCHEMA, val binOffset: Long, val binLength: Long, val debug: Boolean = false)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(index: Index): ByteArray = json.encodeToString(Index.serializer(), index).toByteArray(Charsets.UTF_8)

    /** The index of the pack in [jar], or null when [jar] is not a zip or carries no pack. Throws on a broken index. */
    fun index(jar: File): Index? {
        if (!jar.isFile) return null
        val zip = runCatching { ZipFile(jar) }.getOrNull() ?: return null
        return zip.use { z ->
            val entry = z.getEntry(INDEX) ?: return null
            val index = json.decodeFromString(Index.serializer(), z.getInputStream(entry).use { it.readBytes() }.toString(Charsets.UTF_8))
            if (index.schema != SCHEMA) throw IOException("${jar.name}: pack index schema ${index.schema}, expected $SCHEMA")
            index
        }
    }

    /**
     * Opens the pack in [jar] at [index]. Checks that `game.bin` is a STORED entry of the indexed length and that the
     * bytes at the offset are its first bytes, so a wrong offset fails here rather than as garbled assets.
     */
    fun open(jar: File, index: Index): FileChannelPackSource {
        val head = ZipFile(jar).use { zip ->
            val entry = zip.getEntry(BIN) ?: throw IOException("${jar.name} has no $BIN")
            if (entry.method != ZipEntry.STORED || entry.size != index.binLength) {
                throw IOException("${jar.name}: $BIN must be stored uncompressed with ${index.binLength} bytes")
            }
            zip.getInputStream(entry).use { it.readNBytes(HEAD_CHECK) }
        }
        val source = FileChannelPackSource(jar, index.binOffset, index.binLength)
        if (!source.read(0, head.size).contentEquals(head)) {
            source.close()
            throw IOException("${jar.name}: $BIN is not at offset ${index.binOffset}")
        }
        return source
    }

    /** The raw bytes of [name] in [jar], or null when absent. */
    fun entry(jar: File, name: String): ByteArray? = runCatching {
        ZipFile(jar).use { zip -> zip.getEntry(name)?.let { e -> zip.getInputStream(e).use { it.readBytes() } } }
    }.getOrNull()

    private const val HEAD_CHECK = 64
}
