package com.pafoid.skate.android

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream

object LogScreenshot {
    private const val DOWNSCALE = 3
    private const val QUALITY = 70
    private const val CHUNK = 3000

    fun take(tag: String, name: String): String {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: return "no screenshot $name"
        val small = Bitmap.createScaledBitmap(bitmap, bitmap.width / DOWNSCALE, bitmap.height / DOWNSCALE, true)
        val bytes = ByteArrayOutputStream()
            .also { small.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            .toByteArray()
        val chunks = Base64.encodeToString(bytes, Base64.NO_WRAP).chunked(CHUNK)
        chunks.forEachIndexed { i, chunk -> Log.i(PlayerActivity.TAG, "$tag $name ${i + 1}/${chunks.size} $chunk") }
        return "shot $name ${small.width}x${small.height}, ${bytes.size} B"
    }
}
