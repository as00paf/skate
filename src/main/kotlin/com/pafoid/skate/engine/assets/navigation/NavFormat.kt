package com.pafoid.skate.engine.assets.navigation

import com.pafoid.skate.engine.assets.loading.GuidAssetCache
import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/**
 * The baked `.nav` asset (AST-74, GPL-74 §3.2): a [NavGrid] saved next to its scene. Big-endian; a header of magic and
 * [VERSION], then a deflated body: origin, cell size, column count, step height, source hash, the span count of every
 * column (X fastest), each span's height, and each span's walkable flag.
 */
object NavFormat {
    const val EXTENSION = "nav"
    const val VERSION = 1
    private const val MAGIC = 0x534B4E56 // "SKNV"
    private const val MAX_COLUMNS = 1 shl 26

    fun encode(grid: NavGrid): ByteArray {
        val out = ByteArrayOutputStream()
        val header = DataOutputStream(out)
        header.writeInt(MAGIC)
        header.writeInt(VERSION)
        header.flush()
        DataOutputStream(DeflaterOutputStream(out)).use { d ->
            d.writeFloat(grid.originX)
            d.writeFloat(grid.originZ)
            d.writeFloat(grid.cellSize)
            d.writeInt(grid.sizeX)
            d.writeInt(grid.sizeZ)
            d.writeFloat(grid.stepHeight)
            d.writeLong(grid.sourceHash)
            d.writeInt(grid.spanCount)
            for (z in 0 until grid.sizeZ) for (x in 0 until grid.sizeX) d.writeInt(grid.spans(x, z).count())
            for (s in 0 until grid.spanCount) d.writeFloat(grid.spanHeight(s))
            for (s in 0 until grid.spanCount) d.writeBoolean(grid.walkable[s])
        }
        return out.toByteArray()
    }

    /** The grid in [bytes]; an [IOException] for a file that is not a `.nav`, is cut short, or is newer than [VERSION]. */
    fun decode(bytes: ByteArray): NavGrid {
        val header = DataInputStream(ByteArrayInputStream(bytes))
        try {
            if (header.readInt() != MAGIC) throw IOException("not a .$EXTENSION file")
            val version = header.readInt()
            if (version > VERSION) throw IOException(".$EXTENSION version $version is newer than this engine reads ($VERSION)")
            if (version < 1) throw IOException("bad .$EXTENSION version $version")
            DataInputStream(InflaterInputStream(ByteArrayInputStream(bytes, 8, bytes.size - 8))).use { d ->
                val originX = d.readFloat()
                val originZ = d.readFloat()
                val cellSize = d.readFloat()
                val sizeX = d.readInt()
                val sizeZ = d.readInt()
                val stepHeight = d.readFloat()
                val sourceHash = d.readLong()
                val spanCount = d.readInt()
                if (sizeX <= 0 || sizeZ <= 0 || sizeX.toLong() * sizeZ > MAX_COLUMNS || spanCount !in 0..MAX_COLUMNS * 8) {
                    throw IOException("bad .$EXTENSION size ${sizeX}x$sizeZ, $spanCount spans")
                }
                val columnStart = IntArray(sizeX * sizeZ + 1)
                for (c in 0 until sizeX * sizeZ) columnStart[c + 1] = columnStart[c] + d.readInt()
                if (columnStart.last() != spanCount) throw IOException("bad .$EXTENSION column table")
                val spanY = FloatArray(spanCount) { d.readFloat() }
                val walkable = BooleanArray(spanCount) { d.readBoolean() }
                return NavGrid(originX, originZ, cellSize, sizeX, sizeZ, stepHeight, columnStart, spanY, walkable, sourceHash)
            }
        } catch (e: EOFException) {
            throw IOException(".$EXTENSION file is cut short", e)
        }
    }

    /** Saves [grid] to [file] through a temporary file, so a reader never sees half of it. */
    fun write(file: File, grid: NavGrid) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".part")
        try {
            temp.writeBytes(encode(grid))
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }
}

/** Baked `.nav` grids by GUID (a `NavigationComponent.navData`), with hot reload in the editor. */
object NavAssets : GuidAssetCache<NavGrid>(NavFormat.EXTENSION, NavFormat::decode)
