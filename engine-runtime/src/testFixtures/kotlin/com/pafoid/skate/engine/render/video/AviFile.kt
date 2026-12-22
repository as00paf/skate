package com.pafoid.skate.engine.render.video

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A parsed AVI: its header fields, the JPEG of each frame, the PCM bytes, and each index entry resolved. */
class AviFile(file: File) {
    private val bytes: ByteBuffer = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    var width = 0
        private set
    var height = 0
        private set
    var frameCount = 0
        private set
    var fps = 0
        private set
    var audioRate = 0
        private set
    var audioSamples = 0
        private set
    val frames = ArrayList<ByteArray>()
    val order = ArrayList<String>()
    private val pcm = ArrayList<ByteArray>()
    val audio: ByteArray get() = pcm.fold(ByteArray(0), ByteArray::plus)
    private var moviStart = 0

    /** Every index entry points at the chunk it names, in file order. */
    var indexMatches = false
        private set

    init {
        check(id(0) == "RIFF" && id(8) == "AVI ") { "not an AVI" }
        check(bytes.getInt(4) == bytes.capacity() - 8) { "RIFF size ${bytes.getInt(4)}, file ${bytes.capacity()}" }
        walk(12, bytes.capacity())
    }

    private fun id(at: Int) = String(bytes.array(), at, 4, Charsets.US_ASCII)

    private fun data(at: Int) = bytes.array().copyOfRange(at + 8, at + 8 + bytes.getInt(at + 4))

    private fun walk(from: Int, to: Int) {
        var at = from
        while (at < to) {
            val size = bytes.getInt(at + 4)
            when (id(at)) {
                "LIST" -> {
                    if (id(at + 8) == "movi") moviStart = at + 8
                    walk(at + 12, at + 8 + size)
                }
                "avih" -> {
                    frameCount = bytes.getInt(at + 8 + 16)
                    width = bytes.getInt(at + 8 + 32)
                    height = bytes.getInt(at + 8 + 36)
                }
                "strh" -> stream(at + 8)
                "00dc" -> frames += data(at).also { order += "video" }
                "01wb" -> pcm += data(at).also { order += "audio" }
                "idx1" -> indexMatches = checkIndex(at + 8, size)
            }
            at += 8 + size + size % 2
        }
        check(at == to) { "chunks end at $at, not $to" }
    }

    private fun stream(at: Int) {
        val scale = bytes.getInt(at + 20)
        val rate = bytes.getInt(at + 24)
        if (id(at) == "vids") {
            fps = rate / scale
        } else {
            audioRate = rate / scale
            audioSamples = bytes.getInt(at + 32)
        }
    }

    private fun checkIndex(at: Int, size: Int): Boolean {
        val kinds = order.map { if (it == "video") "00dc" else "01wb" }
        return size == kinds.size * 16 && kinds.indices.all { i ->
            val entry = at + i * 16
            val chunk = moviStart + bytes.getInt(entry + 8)
            id(entry) == kinds[i] && id(chunk) == kinds[i] && bytes.getInt(chunk + 4) == bytes.getInt(entry + 12)
        }
    }
}
