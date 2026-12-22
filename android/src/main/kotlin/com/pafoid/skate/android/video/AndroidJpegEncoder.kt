package com.pafoid.skate.android.video

import android.graphics.Bitmap
import com.pafoid.skate.engine.render.video.JpegEncoder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer

class AndroidJpegEncoder : JpegEncoder {
    override fun encode(rgba: ByteBuffer, width: Int, height: Int, quality: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.copyPixelsFromBuffer(rgba.duplicate())
            val out = ByteArrayOutputStream(width * height / 2)
            val written = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (!written) throw IOException("could not encode a $width x $height frame as JPEG")
            return out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }
}
