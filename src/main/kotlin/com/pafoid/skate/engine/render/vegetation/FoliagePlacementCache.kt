package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.assets.foliage.FoliageMasks
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.render.instancing.InstancePacking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/**
 * The placement cache of a `MESH` foliage patch (REN-29 §4.6): its placed cells, saved after a bake so Play and the
 * exported game load them instead of raycasting. [keyHash] covers everything the placement depends on (the patch
 * fields, the seed and the surface signature); a cache with another hash is stale and [decode] returns null.
 *
 * Format (big-endian): magic `SKFC`, version, key hash, cell count; per cell: cx, cz, bounds (6 floats), layer count;
 * per layer: instance count, scales, then [InstancePacking.FLOATS] floats per instance.
 */
object FoliagePlacementCache {
    private const val MAGIC = 0x534B4643 // "SKFC"
    const val VERSION = 1

    /** File name inside `<scene>.foliage/<entity guid>/`. */
    const val FILE_NAME = FoliageMasks.PLACEMENT_CACHE

    fun encode(cells: List<FoliageCell>, keyHash: Long): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC); out.writeInt(VERSION); out.writeLong(keyHash)
            out.writeInt(cells.size)
            for (cell in cells) {
                out.writeInt(cell.cx); out.writeInt(cell.cz)
                for (v in floatArrayOf(cell.minX, cell.minY, cell.minZ, cell.maxX, cell.maxY, cell.maxZ)) out.writeFloat(v)
                out.writeInt(cell.layers.size)
                for (layer in cell.layers) {
                    out.writeInt(layer.count)
                    for (i in 0 until layer.count) out.writeFloat(layer.scales[i])
                    for (i in 0 until layer.count * InstancePacking.FLOATS) out.writeFloat(layer.data[i])
                }
            }
        }
        return bytes.toByteArray()
    }

    /** The cells saved in [bytes], or null when they are missing, unreadable or saved for another [keyHash]. */
    fun decode(bytes: ByteArray?, keyHash: Long): List<FoliageCell>? {
        if (bytes == null) return null
        return try {
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                if (input.readInt() != MAGIC || input.readInt() != VERSION || input.readLong() != keyHash) return null
                val cellCount = input.readInt()
                if (cellCount < 0 || cellCount > MAX_CELLS) return null
                List(cellCount) {
                    val cx = input.readInt()
                    val cz = input.readInt()
                    val bounds = FloatArray(6) { input.readFloat() }
                    val layerCount = input.readInt()
                    if (layerCount < 0 || layerCount > MAX_LAYERS) return null
                    val cell = FoliageCell(cx, cz, layerCount).apply {
                        minX = bounds[0]; minY = bounds[1]; minZ = bounds[2]
                        maxX = bounds[3]; maxY = bounds[4]; maxZ = bounds[5]
                    }
                    for (layer in cell.layers) {
                        val count = input.readInt()
                        if (count < 0 || count * 4L * (InstancePacking.FLOATS + 1) > bytes.size) return null
                        val scales = FloatArray(count) { input.readFloat() }
                        for (i in 0 until count) {
                            val offset = layer.append(scales[i])
                            for (f in 0 until InstancePacking.FLOATS) layer.data[offset + f] = input.readFloat()
                        }
                    }
                    cell
                }
            }
        } catch (_: IOException) {
            null
        }
    }

    /** A stable 64-bit hash (FNV-1a) of [bytes]. */
    fun hash(bytes: ByteArray): Long {
        var h = -0x340d631b7bdddcdbL
        for (b in bytes) { h = (h xor (b.toLong() and 0xFF)) * 0x100000001b3L }
        return h
    }

    /** A stable 64-bit hash (FNV-1a) of [text], the same on every run and machine. */
    fun hash(text: String): Long {
        var h = -0x340d631b7bdddcdbL
        for (c in text) { h = (h xor c.code.toLong()) * 0x100000001b3L }
        return h
    }

    private const val MAX_CELLS = 1 shl 16
    private const val MAX_LAYERS = 64
}

/**
 * Where `MESH` patches keep their placement caches (`<scene>.foliage/<entity guid>/placement.bin`, REN-29 §4.6). The
 * editor gives the folder of the open scene; an exported game reads them from its pack.
 */
interface FoliageCacheStore {
    fun read(guid: String): ByteArray?
    fun write(guid: String, bytes: ByteArray)

    companion object {
        /** Caches under [folder] (the scene's `<scene>.foliage` folder; null while no scene file is known). */
        fun directory(folder: () -> File?): FoliageCacheStore = object : FoliageCacheStore {
            override fun read(guid: String): ByteArray? =
                folder()?.let { File(File(it, guid), FoliagePlacementCache.FILE_NAME) }?.takeIf { it.isFile }?.readBytes()

            override fun write(guid: String, bytes: ByteArray) {
                val dir = File(folder() ?: return, guid)
                dir.mkdirs()
                File(dir, FoliagePlacementCache.FILE_NAME).writeBytes(bytes)
            }
        }

        /**
         * The sidecar folder of the scene at [scenePath] (AST-65 [FoliageMasks.placementPath]): read through [paths]
         * (project file or pack entry), written only in a project (an exported game never writes).
         */
        fun sidecar(paths: AssetPaths, scenePath: String): FoliageCacheStore = object : FoliageCacheStore {
            override fun read(guid: String): ByteArray? = paths.readBytes(FoliageMasks.placementPath(scenePath, guid))

            override fun write(guid: String, bytes: ByteArray) {
                val root = paths.projectRoot ?: return
                val path = FoliageMasks.placementPath(scenePath, guid)
                val file = File(path).let { if (it.isAbsolute) it else File(root, path) }
                file.parentFile?.mkdirs()
                val temp = File(file.parentFile, file.name + ".part")
                temp.writeBytes(bytes)
                java.nio.file.Files.move(temp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
        }

        /** The `<scene>.foliage` folder next to [sceneFile]. */
        fun folderFor(sceneFile: File): File = File(sceneFile.parentFile, sceneFile.name + ".foliage")
    }
}
