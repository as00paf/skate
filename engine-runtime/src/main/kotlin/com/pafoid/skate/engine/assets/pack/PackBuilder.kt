package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.utils.Hashing
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

class PackInput(val path: String, val relativePath: String, val type: String, val bytes: ByteArray)

/** [position] and [storedSize] address the entry in the data section; [rawSize] is uncompressed. */
@Serializable
data class ManifestEntry(
    val path: String,
    val type: String,
    val position: Int,
    val storedSize: Int,
    val rawSize: Int,
    val compressed: Boolean,
    val sha256: String,
)

/** [graphicsBackend] is build metadata: startup reads the packed project and `game.settings.json`. */
@Serializable
data class PackManifest(
    val schema: Int = SCHEMA,
    val project: String = "",
    val binSize: Int = 0,
    val binSha256: String = "",
    val entries: List<ManifestEntry> = emptyList(),
    val graphicsBackend: GraphicsBackend = GraphicsBackend.DEFAULT,
) {
    companion object {
        const val SCHEMA = 2
    }
}

class PackResult(val data: ByteArray, val manifest: PackManifest)

object PackBuilder {
    private val alreadyCompressed = setOf("png", "jpg", "jpeg", "gif", "ogg", "mp3", "glb")

    /** Stored raw: chunk records are already deflated, and a chunk is read at `entry.position + record.offset`. */
    fun isTerrainRegion(path: String): Boolean = Regex("""\.skterrain/regions/[^/]+\.bin$""").containsMatchIn(path.replace('\\', '/'))

    /** Gzips entries when clearly smaller. Identical inputs are stored once: later entries reuse the first one's position, size and compression. */
    fun build(
        project: String,
        inputs: List<PackInput>,
        compress: Boolean = true,
        graphicsBackend: GraphicsBackend = GraphicsBackend.DEFAULT,
        onInput: (Int) -> Unit = {},
    ): PackResult {
        val out = ByteArrayOutputStream()
        val stored = HashMap<String, ManifestEntry>()
        val entries = inputs.mapIndexed { index, input ->
            onInput(index)
            val hash = Hashing.sha256(input.bytes)
            stored[hash]?.let { first -> return@mapIndexed first.copy(path = input.relativePath, type = input.type) }
            val gz = if (compress && input.relativePath.substringAfterLast('.', "").lowercase() !in alreadyCompressed && !isTerrainRegion(input.relativePath))
                gzip(input.bytes).takeIf { it.size < input.bytes.size * 0.9 } else null
            val bytes = gz ?: input.bytes
            val entry = ManifestEntry(input.relativePath, input.type, out.size(), bytes.size, input.bytes.size, gz != null, hash)
            out.write(bytes)
            stored[hash] = entry
            entry
        }
        val data = out.toByteArray()
        return PackResult(data, PackManifest(PackManifest.SCHEMA, project, data.size, Hashing.sha256(data), entries, graphicsBackend))
    }

    fun extract(data: ByteArray, position: Int, storedSize: Int, compressed: Boolean): ByteArray {
        val slice = data.copyOfRange(position, position + storedSize)
        return if (compressed) gunzip(slice) else slice
    }

    fun unpack(stored: ByteArray, compressed: Boolean): ByteArray = if (compressed) gunzip(stored) else stored

    /** Empty when intact. */
    fun verify(data: ByteArray, manifest: PackManifest): List<String> {
        val problems = ArrayList<String>()
        if (data.size != manifest.binSize) problems += "size ${data.size} != ${manifest.binSize}"
        if (Hashing.sha256(data) != manifest.binSha256) problems += "pack checksum mismatch"
        for (e in manifest.entries) {
            val ok = runCatching {
                Hashing.sha256(extract(data, e.position, e.storedSize, e.compressed)) == e.sha256
            }.getOrDefault(false)
            if (!ok) problems += "corrupt entry ${e.path}"
        }
        return problems
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(bytes) }
        return bos.toByteArray()
    }

    private fun gunzip(bytes: ByteArray): ByteArray = GZIPInputStream(bytes.inputStream()).use { it.readBytes() }
}
