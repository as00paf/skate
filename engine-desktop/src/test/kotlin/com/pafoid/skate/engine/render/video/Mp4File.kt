package com.pafoid.skate.engine.render.video

import java.io.File
import java.nio.ByteBuffer

/** The tracks of an MP4 file, read from its boxes. */
class Mp4File(file: File) {
    class Track(val codec: String, val seconds: Double, val samples: Int, val width: Int, val height: Int)

    private class Box(val type: String, val start: Int, val end: Int)

    private val bytes = ByteBuffer.wrap(file.readBytes())
    private val top = boxes(0, bytes.capacity())
    val order: List<String> = top.map { it.type }
    val tracks: List<Track> = boxes(top.first { it.type == "moov" }).filter { it.type == "trak" }.map(::track)

    /** `colr` of the first track: primaries, transfer and matrix, as ISO 23001-8 numbers. */
    val colour: List<Int> by lazy {
        val at = String(bytes.array(), Charsets.ISO_8859_1).indexOf("colrnclx") + 8
        listOf(0, 2, 4).map { bytes.getShort(at + it).toInt() }
    }

    private fun track(trak: Box): Track {
        val media = boxes(trak).first { it.type == "mdia" }
        val header = boxes(media).first { it.type == "mdhd" }.start
        val table = boxes(boxes(boxes(media).first { it.type == "minf" }).first { it.type == "stbl" })
        val entry = table.first { it.type == "stsd" }.start + 8
        val codec = type(entry)
        val video = codec == "avc1"
        return Track(
            codec,
            bytes.getInt(header + 16).toDouble() / bytes.getInt(header + 12),
            bytes.getInt(table.first { it.type == "stsz" }.start + 8),
            if (video) bytes.getShort(entry + 32).toInt() else 0,
            if (video) bytes.getShort(entry + 34).toInt() else 0,
        )
    }

    private fun type(box: Int) = String(bytes.array(), box + 4, 4, Charsets.US_ASCII)

    private fun boxes(parent: Box): List<Box> = boxes(parent.start, parent.end)

    private fun boxes(from: Int, to: Int): List<Box> = buildList {
        var at = from
        while (at < to) {
            val size = bytes.getInt(at)
            check(size >= 8 && at + size <= to) { "box ${type(at)} at $at has size $size" }
            add(Box(type(at), at + 8, at + size))
            at += size
        }
    }
}
