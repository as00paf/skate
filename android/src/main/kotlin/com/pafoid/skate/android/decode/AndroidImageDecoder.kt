package com.pafoid.skate.android.decode

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.pafoid.skate.engine.assets.decode.DecodedImage
import com.pafoid.skate.engine.assets.decode.ImageDecoder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AndroidImageDecoder : ImageDecoder {
    private val failure = ThreadLocal<String?>()

    override fun decode(encoded: ByteBuffer, flip: Boolean, channels: Int): DecodedImage? {
        val bytes = ByteArray(encoded.remaining())
        encoded.duplicate().get(bytes)
        return decodeBytes(bytes, flip, channels)
    }

    override fun decodeFile(path: String, flip: Boolean, channels: Int): DecodedImage? {
        val bytes = try {
            File(path).readBytes()
        } catch (e: Exception) {
            failure.set("cannot read $path: ${e.message}")
            return null
        }
        return decodeBytes(bytes, flip, channels)
    }

    override fun failureReason(): String? = failure.get()

    override fun free(pixels: ByteBuffer) = Unit

    private fun decodeBytes(bytes: ByteArray, flip: Boolean, channels: Int): DecodedImage? {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPremultiplied = false
            inScaled = false
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (bitmap == null) {
            failure.set("not an image Android can decode")
            return null
        }
        try {
            val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
            val width = argb.width
            val height = argb.height
            val rgba = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
            argb.copyPixelsToBuffer(rgba)
            rgba.position(0)
            if (argb !== bitmap) argb.recycle()
            val count = if (channels == 0) (if (bitmap.hasAlpha()) 4 else 3) else channels
            val pixels = if (count == 4) {
                rgba.also { if (flip) RgbaPixels.flipRows(it, width * 4, height) }
            } else {
                RgbaPixels.convert(rgba, width, height, count, flip)
            }
            failure.set(null)
            return DecodedImage(width, height, count, pixels)
        } finally {
            bitmap.recycle()
        }
    }
}
