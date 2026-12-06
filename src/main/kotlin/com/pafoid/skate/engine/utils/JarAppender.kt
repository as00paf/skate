package com.pafoid.skate.engine.utils

import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.time.LocalDateTime
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipFile

/**
 * One entry [JarAppender] adds. A [stored] entry keeps its bytes unchanged and contiguous in the jar, so they can be
 * read in place at the offset [JarAppender.append] returns (AST-43). [content] gets the data offsets of the entries
 * written before it, so an index can point at them.
 */
class JarAddition private constructor(
    val name: String,
    val stored: Boolean,
    val file: File?,
    val content: ((Map<String, Long>) -> ByteArray)?,
) {
    companion object {
        fun storedFile(name: String, file: File) = JarAddition(name, stored = true, file = file, content = null)
        fun deflated(name: String, bytes: ByteArray) = JarAddition(name, stored = false, file = null, content = { bytes })
        fun deflated(name: String, content: (Map<String, Long>) -> ByteArray) = JarAddition(name, stored = false, file = null, content = content)
    }
}

/**
 * Writes a copy of a jar with entries appended, without recompressing the existing ones (AST-43): the bytes up to
 * the central directory are copied unchanged, the new entries follow, then the old central directory records, the
 * new ones and a new end record (ZIP64 when the entry count or an offset needs it).
 */
object JarAppender {
    private const val LOCAL_SIG = 0x04034b50
    private const val CENTRAL_SIG = 0x02014b50
    private const val END_SIG = 0x06054b50
    private const val ZIP64_END_SIG = 0x06064b50
    private const val ZIP64_LOCATOR_SIG = 0x07064b50
    private const val END_SIZE = 22
    private const val ZIP64_LOCATOR_SIZE = 20
    private const val MAX_U16 = 0xFFFF
    private const val MAX_U32 = 0xFFFFFFFFL
    private const val UTF8_FLAG = 0x0800
    private const val STORED = 0
    private const val DEFLATED = 8

    /** Where a jar's central directory is: [offset], [size] and [entries]. */
    internal data class CentralDirectory(val offset: Long, val size: Long, val entries: Long)

    /** Writes [target] as [source] plus [additions], in order; returns each addition's data offset in [target]. */
    fun append(source: File, target: File, additions: List<JarAddition>): Map<String, Long> {
        require(source.canonicalFile != target.canonicalFile) { "the jar cannot be appended in place" }
        ZipFile(source).use { zip ->
            additions.firstOrNull { zip.getEntry(it.name) != null }?.let { throw IOException("${source.name} already has an entry ${it.name}") }
        }
        require(additions.map { it.name }.toSet().size == additions.size) { "duplicate entry names" }
        target.parentFile?.mkdirs()
        val offsets = LinkedHashMap<String, Long>()
        FileChannel.open(source.toPath(), StandardOpenOption.READ).use { input ->
            val cd = centralDirectory(input)
            val oldCentral = ByteBuffer.allocate(Math.toIntExact(cd.size)).also { readFully(input, it, cd.offset) }.array()
            FileChannel.open(target.toPath(), StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE).use { output ->
                var copied = 0L
                while (copied < cd.offset) copied += input.transferTo(copied, cd.offset - copied, output)
                val out = CountingStream(BufferedOutputStream(Channels.newOutputStream(output), 1 shl 16), cd.offset)
                val central = ByteArrayOutputStreamLE()
                val (time, date) = dosDateTime(LocalDateTime.now())
                additions.forEach { addition ->
                    val headerAt = out.position
                    val entry = write(addition, out, time, date, offsets)
                    offsets[addition.name] = entry.dataOffset
                    central.centralRecord(entry, headerAt, time, date)
                }
                val centralAt = out.position
                out.write(oldCentral)
                out.write(central.toByteArray())
                val centralSize = out.position - centralAt
                writeEnd(out, cd.entries + additions.size, centralSize, centralAt)
                out.flush()
            }
        }
        return offsets
    }

    private class Written(val name: ByteArray, val method: Int, val crc: Long, val compressedSize: Long, val size: Long, val dataOffset: Long)

    private fun write(addition: JarAddition, out: CountingStream, time: Int, date: Int, offsets: Map<String, Long>): Written {
        val name = addition.name.toByteArray(Charsets.UTF_8)
        val raw = addition.content?.invoke(offsets)
        val crc = CRC32()
        val size: Long
        val data: ByteArray?
        if (raw != null) {
            crc.update(raw)
            size = raw.size.toLong()
            data = if (addition.stored) raw else deflate(raw)
        } else {
            val file = addition.file!!
            file.inputStream().buffered().use { stream ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    crc.update(buffer, 0, n)
                }
            }
            size = file.length()
            data = null
        }
        val compressedSize = data?.size?.toLong() ?: size
        val zip64 = size >= MAX_U32 || compressedSize >= MAX_U32
        val header = ByteArrayOutputStreamLE().apply {
            int(LOCAL_SIG)
            short(if (zip64) 45 else 20)
            short(UTF8_FLAG)
            short(if (addition.stored) STORED else DEFLATED)
            short(time)
            short(date)
            int(crc.value.toInt())
            int(if (zip64) -1 else compressedSize.toInt())
            int(if (zip64) -1 else size.toInt())
            short(name.size)
            short(if (zip64) 20 else 0)
            write(name)
            if (zip64) {
                short(1); short(16); long(size); long(compressedSize)
            }
        }.toByteArray()
        out.write(header)
        val dataOffset = out.position
        if (data != null) out.write(data) else addition.file!!.inputStream().use { it.copyTo(out, 1 shl 16) }
        return Written(name, if (addition.stored) STORED else DEFLATED, crc.value, compressedSize, size, dataOffset)
    }

    private fun ByteArrayOutputStreamLE.centralRecord(entry: Written, headerAt: Long, time: Int, date: Int) {
        val bigSize = entry.size >= MAX_U32 || entry.compressedSize >= MAX_U32
        val bigOffset = headerAt >= MAX_U32
        val extra = ByteArrayOutputStreamLE().apply {
            if (bigSize || bigOffset) {
                short(1)
                short((if (bigSize) 16 else 0) + (if (bigOffset) 8 else 0))
                if (bigSize) { long(entry.size); long(entry.compressedSize) }
                if (bigOffset) long(headerAt)
            }
        }.toByteArray()
        int(CENTRAL_SIG)
        short(if (extra.isEmpty()) 20 else 45)
        short(if (extra.isEmpty()) 20 else 45)
        short(UTF8_FLAG)
        short(entry.method)
        short(time)
        short(date)
        int(entry.crc.toInt())
        int(if (bigSize) -1 else entry.compressedSize.toInt())
        int(if (bigSize) -1 else entry.size.toInt())
        short(entry.name.size)
        short(extra.size)
        short(0)
        short(0)
        short(0)
        int(0)
        int(if (bigOffset) -1 else headerAt.toInt())
        write(entry.name)
        write(extra)
    }

    private fun writeEnd(out: CountingStream, entries: Long, centralSize: Long, centralAt: Long) {
        val zip64 = entries >= MAX_U16 || centralSize >= MAX_U32 || centralAt >= MAX_U32
        val bytes = ByteArrayOutputStreamLE().apply {
            if (zip64) {
                val zip64EndAt = out.position
                int(ZIP64_END_SIG); long(44); short(45); short(45); int(0); int(0)
                long(entries); long(entries); long(centralSize); long(centralAt)
                int(ZIP64_LOCATOR_SIG); int(0); long(zip64EndAt); int(1)
            }
            int(END_SIG); short(0); short(0)
            short(if (zip64) MAX_U16 else entries.toInt())
            short(if (zip64) MAX_U16 else entries.toInt())
            int(if (zip64) -1 else centralSize.toInt())
            int(if (zip64) -1 else centralAt.toInt())
            short(0)
        }.toByteArray()
        out.write(bytes)
    }

    /** Reads the end record (and the ZIP64 one when present); refuses jars with data before their first entry. */
    internal fun centralDirectory(channel: FileChannel): CentralDirectory {
        val size = channel.size()
        val tailLength = minOf(size, (END_SIZE + MAX_U16).toLong()).toInt()
        val tail = ByteBuffer.allocate(tailLength).order(ByteOrder.LITTLE_ENDIAN).also { readFully(channel, it, size - tailLength) }
        val endAt = (tailLength - END_SIZE downTo 0).firstOrNull { i ->
            tail.getInt(i) == END_SIG && i + END_SIZE + (tail.getShort(i + 20).toInt() and MAX_U16) == tailLength
        } ?: throw IOException("not a zip file: no end of central directory")
        var entries = (tail.getShort(endAt + 10).toInt() and MAX_U16).toLong()
        var cdSize = tail.getInt(endAt + 12).toLong() and MAX_U32
        var cdOffset = tail.getInt(endAt + 16).toLong() and MAX_U32
        val endPosition = size - tailLength + endAt
        var cdEnd = endPosition
        val locatorAt = endAt - ZIP64_LOCATOR_SIZE
        if (locatorAt >= 0 && tail.getInt(locatorAt) == ZIP64_LOCATOR_SIG) {
            val zip64EndAt = tail.getLong(locatorAt + 8)
            val record = ByteBuffer.allocate(56).order(ByteOrder.LITTLE_ENDIAN).also { readFully(channel, it, zip64EndAt) }
            if (record.getInt(0) != ZIP64_END_SIG) throw IOException("broken ZIP64 end of central directory")
            entries = record.getLong(32)
            cdSize = record.getLong(40)
            cdOffset = record.getLong(48)
            cdEnd = zip64EndAt
        }
        if (cdOffset + cdSize != cdEnd) throw IOException("zip with data before or after its central directory is not supported")
        return CentralDirectory(cdOffset, cdSize, entries)
    }

    private fun readFully(channel: FileChannel, buffer: ByteBuffer, position: Long) {
        var at = position
        while (buffer.hasRemaining()) {
            val n = channel.read(buffer, at)
            if (n < 0) throw IOException("unexpected end of zip at $at")
            at += n
        }
        buffer.flip()
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            deflater.setInput(bytes)
            deflater.finish()
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    internal fun dosDateTime(at: LocalDateTime): Pair<Int, Int> {
        val t = if (at.year < 1980) LocalDateTime.of(1980, 1, 1, 0, 0) else at
        val time = (t.hour shl 11) or (t.minute shl 5) or (t.second / 2)
        val date = ((t.year - 1980) shl 9) or (t.monthValue shl 5) or t.dayOfMonth
        return time to date
    }

    private class CountingStream(private val out: OutputStream, var position: Long) : OutputStream() {
        override fun write(b: Int) { out.write(b); position++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); position += len }
        override fun flush() = out.flush()
        override fun close() = out.close()
    }

    private class ByteArrayOutputStreamLE : java.io.ByteArrayOutputStream() {
        fun short(v: Int) { write(v and 0xFF); write((v ushr 8) and 0xFF) }
        fun int(v: Int) { short(v and MAX_U16); short((v ushr 16) and MAX_U16) }
        fun long(v: Long) { int(v.toInt()); int((v ushr 32).toInt()) }
    }
}
