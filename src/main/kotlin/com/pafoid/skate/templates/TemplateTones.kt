package com.pafoid.skate.templates

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** A generated sound for sample templates: a tone sliding from [hz] to [toHz] over [seconds], played at [volume]. */
internal class Tone(val hz: Double, val toHz: Double, val seconds: Double, val volume: Float)

/** Writes [tone] as a 16-bit mono 22 kHz WAV that fades out, creating the parent folder. */
internal fun writeTone(file: File, tone: Tone) {
    val rate = 22050
    val n = (rate * tone.seconds).toInt()
    val data = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
    var phase = 0.0
    repeat(n) {
        val t = it.toDouble() / n
        phase += 2 * PI * (tone.hz + (tone.toHz - tone.hz) * t) / rate
        data.putShort((sin(phase) * 9000 * (1.0 - t)).toInt().toShort())
    }
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    header.put("RIFF".toByteArray()).putInt(36 + data.capacity()).put("WAVEfmt ".toByteArray())
        .putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        .put("data".toByteArray()).putInt(data.capacity())
    file.parentFile?.mkdirs()
    file.writeBytes(header.array() + data.array())
}
