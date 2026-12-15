package com.pafoid.skate.engine.export.android

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Reads an APK's compiled resource table (`resources.arsc`) far enough to find where a file resource lives in the
 * APK. A release build shortens resource paths (`res/mipmap-hdpi-v4/ic_launcher.png` becomes `res/9w.png`), so
 * only the table knows which entries are, say, the launcher icon.
 */
object ResourceTable {

    /**
     * Every APK path the table gives the resource `<type>/<name>` (for example `mipmap`, `ic_launcher`), one per
     * configuration, in table order. Empty when no package defines it as a file.
     */
    fun filePaths(arsc: ByteArray, type: String, name: String): List<String> {
        val buf = ByteBuffer.wrap(arsc).order(ByteOrder.LITTLE_ENDIAN)
        if (arsc.size < TABLE_HEADER || buf.getShort(0).toInt() != RES_TABLE) throw IOException("not a resource table")
        val tableEnd = chunkEnd(buf, 0)
        var globalStrings: List<String> = emptyList()
        val paths = mutableListOf<String>()
        var at = buf.getShort(2).toUShort().toInt()
        while (at + CHUNK_HEADER <= tableEnd) {
            when (buf.getShort(at).toInt()) {
                RES_STRING_POOL -> globalStrings = strings(buf, at)
                RES_TABLE_PACKAGE -> packagePaths(buf, at, type, name, globalStrings, paths)
            }
            at = chunkEnd(buf, at)
        }
        return paths
    }

    private fun packagePaths(buf: ByteBuffer, pkg: Int, type: String, name: String, global: List<String>, out: MutableList<String>) {
        val end = chunkEnd(buf, pkg)
        val types = strings(buf, pkg + buf.getInt(pkg + PACKAGE_TYPE_STRINGS))
        val keys = strings(buf, pkg + buf.getInt(pkg + PACKAGE_KEY_STRINGS))
        val typeId = types.indexOf(type) + 1
        val keyIndex = keys.indexOf(name)
        if (typeId == 0 || keyIndex < 0) return
        var at = pkg + buf.getShort(pkg + 2).toUShort().toInt()
        while (at + CHUNK_HEADER <= end) {
            if (buf.getShort(at).toInt() == RES_TABLE_TYPE && buf.get(at + CHUNK_HEADER).toUByte().toInt() == typeId) {
                typePaths(buf, at, keyIndex, global, out)
            }
            at = chunkEnd(buf, at)
        }
    }

    /** The paths of the type chunk at [chunk]'s entries keyed [keyIndex] whose value is a global string. */
    private fun typePaths(buf: ByteBuffer, chunk: Int, keyIndex: Int, global: List<String>, out: MutableList<String>) {
        val headerSize = buf.getShort(chunk + 2).toUShort().toInt()
        val flags = buf.get(chunk + 9).toInt()
        val count = buf.getInt(chunk + 12)
        val entriesStart = chunk + buf.getInt(chunk + 16)
        val offsets = chunk + headerSize
        for (i in 0 until count) {
            val offset = when {
                flags and FLAG_SPARSE != 0 -> buf.getShort(offsets + i * 4 + 2).toUShort().toInt() * 4
                flags and FLAG_OFFSET16 != 0 -> buf.getShort(offsets + i * 2).toUShort().toInt()
                    .let { if (it == 0xFFFF) -1 else it * 4 }
                else -> buf.getInt(offsets + i * 4)
            }
            if (offset < 0) continue
            val entry = entriesStart + offset
            val entryFlags = buf.getShort(entry + 2).toUShort().toInt()
            val (key, dataType, data) = if (entryFlags and ENTRY_COMPACT != 0) {
                Triple(buf.getShort(entry).toUShort().toInt(), entryFlags ushr 8, buf.getInt(entry + 4))
            } else {
                if (entryFlags and ENTRY_COMPLEX != 0) continue
                val size = buf.getShort(entry).toUShort().toInt()
                Triple(buf.getInt(entry + 4), buf.get(entry + size + 3).toUByte().toInt(), buf.getInt(entry + size + 4))
            }
            if (key == keyIndex && dataType == TYPE_STRING) global.getOrNull(data)?.let(out::add)
        }
    }

    private fun strings(buf: ByteBuffer, pool: Int): List<String> {
        if (buf.getShort(pool).toInt() != RES_STRING_POOL) throw IOException("expected a string pool at $pool")
        val headerSize = buf.getShort(pool + 2).toUShort().toInt()
        val count = buf.getInt(pool + 8)
        val utf8 = buf.getInt(pool + 16) and UTF8_FLAG != 0
        val start = pool + buf.getInt(pool + 20)
        return List(count) { i ->
            val at = start + buf.getInt(pool + headerSize + i * 4)
            if (utf8) utf8String(buf, at) else utf16String(buf, at)
        }
    }

    private fun utf8String(buf: ByteBuffer, at: Int): String {
        var p = at + if (buf.get(at).toInt() and 0x80 != 0) 2 else 1 // the length in characters
        val first = buf.get(p).toUByte().toInt()
        val length = if (first and 0x80 != 0) ((first and 0x7F) shl 8) or buf.get(p + 1).toUByte().toInt() else first
        p += if (first and 0x80 != 0) 2 else 1
        val bytes = ByteArray(length)
        buf.get(p, bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun utf16String(buf: ByteBuffer, at: Int): String {
        val first = buf.getShort(at).toUShort().toInt()
        val (length, start) = if (first and 0x8000 != 0) {
            (((first and 0x7FFF) shl 16) or buf.getShort(at + 2).toUShort().toInt()) to at + 4
        } else {
            first to at + 2
        }
        return String(CharArray(length) { buf.getChar(start + it * 2) })
    }

    private fun chunkEnd(buf: ByteBuffer, chunk: Int): Int {
        val size = buf.getInt(chunk + 4)
        if (size < CHUNK_HEADER || chunk + size > buf.limit()) throw IOException("bad resource chunk at $chunk")
        return chunk + size
    }

    private const val CHUNK_HEADER = 8
    private const val TABLE_HEADER = 12
    private const val RES_STRING_POOL = 0x0001
    private const val RES_TABLE = 0x0002
    private const val RES_TABLE_PACKAGE = 0x0200
    private const val RES_TABLE_TYPE = 0x0201
    private const val PACKAGE_TYPE_STRINGS = 268 // after the id (4) and the 128 UTF-16 characters of the name
    private const val PACKAGE_KEY_STRINGS = 276
    private const val UTF8_FLAG = 1 shl 8
    private const val FLAG_SPARSE = 0x01
    private const val FLAG_OFFSET16 = 0x02
    private const val ENTRY_COMPLEX = 0x0001
    private const val ENTRY_COMPACT = 0x0008
    private const val TYPE_STRING = 0x03
}
