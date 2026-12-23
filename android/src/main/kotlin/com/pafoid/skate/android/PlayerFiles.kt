package com.pafoid.skate.android

import android.content.Context
import com.pafoid.skate.android.video.AndroidVideoStore
import com.pafoid.skate.android.video.MediaStoreGallery
import com.pafoid.skate.engine.assets.pack.FileChannelPackSource
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.video.VideoStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import java.io.File
import java.io.FileNotFoundException

class PlayerFiles(private val context: Context) {
    fun openPack(name: String = PACK_ASSET): PackSource? {
        val descriptor = try {
            context.assets.openFd(name)
        } catch (_: FileNotFoundException) {
            return null
        }
        return descriptor.use { FileChannelPackSource(File(context.packageCodePath), it.startOffset, it.length) }
    }

    fun readAsset(path: String): ByteArray? = try {
        context.assets.open(path).use { it.readBytes() }
    } catch (_: FileNotFoundException) {
        null
    }

    fun saves(gameName: String): File = File(context.filesDir, "saves/$gameName")

    fun videos(gameName: String): VideoStore {
        val gallery = MediaStoreGallery(context.contentResolver, gameName, context.packageName)
        return AndroidVideoStore(gameName, gallery, File(context.cacheDir, "VideoExport"))
    }

    fun settings(): File = gameSettingsFileIn(context.filesDir)

    companion object {
        const val PACK_ASSET = "game.bin"
    }
}
