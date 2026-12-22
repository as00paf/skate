package com.pafoid.skate.engine.render.rhi

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Fails unless [RhiDevice.readPixelsAsync] gives the bytes [RhiDevice.readPixels] gives for each target [draw] fills,
 * whole and in part, even though every target is cleared before the readbacks are read.
 */
fun assertAsyncReadbackEqualsReadPixels(
    device: RhiDevice,
    draw: () -> Unit,
    targets: List<Pair<RhiRenderTarget, PixelFormat>>,
) {
    check(device.caps.asyncReadback) { "the device does not claim async readback" }
    repeat(2) { round ->
        draw()
        val reads = targets.flatMap { (target, format) ->
            listOf(
                Read(target, format, IntRect(0, 0, target.width, target.height)),
                Read(target, format, IntRect(3, 2, target.width / 2 - 1, target.height / 2)),
            )
        }
        val expected = reads.map { read ->
            direct(read).also { device.readPixels(read.target, 0, read.area, read.format, it) }
        }
        val pending = reads.map { device.readPixelsAsync(it.target, 0, it.area, it.format) }
        for ((target, _) in targets) {
            device.beginFrame()
            val cmd = device.commandList()
            cmd.beginPass(target, clear = ClearValues(floatArrayOf(0.9f, 0.8f, 0.7f, 1f), 1f))
            cmd.endPass()
            device.endFrame()
        }
        for (i in reads.indices.reversed()) {
            val read = reads[i]
            val actual = direct(read)
            check(pending[i].size == actual.capacity()) { "size ${pending[i].size}, expected ${actual.capacity()}" }
            pending[i].read(actual)
            pending[i].close()
            val wanted = bytes(expected[i])
            check(wanted.toSet().size > 8) { "round $round: ${read.format} ${read.area} is flat" }
            check(wanted.contentEquals(bytes(actual))) { "round $round: ${read.format} ${read.area} differs" }
            device.readPixels(read.target, 0, read.area, read.format, actual)
            check(!wanted.contentEquals(bytes(actual))) { "the target was not cleared" }
        }
    }
}

private class Read(val target: RhiRenderTarget, val format: PixelFormat, val area: IntRect)

private fun direct(read: Read): ByteBuffer {
    val pixel = if (read.format == PixelFormat.RGBA16F) 16 else 4
    return ByteBuffer.allocateDirect(read.area.width * read.area.height * pixel).order(ByteOrder.nativeOrder())
}

private fun bytes(buffer: ByteBuffer) = ByteArray(buffer.capacity()) { buffer.get(it) }
