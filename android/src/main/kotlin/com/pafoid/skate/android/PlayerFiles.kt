package com.pafoid.skate.android

import android.content.Context
import com.pafoid.skate.engine.assets.pack.FileChannelPackSource
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import java.io.File
import java.io.FileNotFoundException

/**
 * Where the player's files are. The game's pack is the `game.bin` asset, stored uncompressed in the APK, so it is read
 * in place: a window of the APK file, without a copy. Saves go to the app's private files folder.
 */
class PlayerFiles(private val context: Context) {
    /** The pack, or null when the APK carries none. */
    fun openPack(name: String = PACK_ASSET): PackSource? {
        val descriptor = try {
            context.assets.openFd(name)
        } catch (_: FileNotFoundException) {
            // Also thrown for a compressed asset, which has no file window
            return null
        }
        return descriptor.use { FileChannelPackSource(File(context.packageCodePath), it.startOffset, it.length) }
    }

    /** An APK asset's bytes (the scripts' dex beside the pack), or null when the APK has none at [path]. */
    fun readAsset(path: String): ByteArray? = try {
        context.assets.open(path).use { it.readBytes() }
    } catch (_: FileNotFoundException) {
        null
    }

    /** A game's save folder: removed with the app, never backed up (allowBackup is off). */
    fun saves(gameName: String): File = File(context.filesDir, "saves/$gameName")

    /** The player's `game.settings.json` (language, quality), next to the saves. */
    fun settings(): File = gameSettingsFileIn(context.filesDir)

    companion object {
        const val PACK_ASSET = "game.bin"
    }
}
