package com.pafoid.skate.android

import android.util.Log
import com.pafoid.skate.android.host.AndroidPlatformHost
import com.pafoid.skate.engine.platform.host.HostApp
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice

/** What the player runs on its frame thread. */
fun interface PlayerGame {
    /**
     * The GL ES context is current ([AndroidPlatformHost.attach] ran): build the graphics device and the game, then
     * hand the frame loop to [AndroidPlatformHost.run]. Returning ends the activity.
     */
    fun run(host: AndroidPlatformHost, files: PlayerFiles)
}

/** The GL ES device on the host's context: it rebuilds its resources when the host replaces the context. */
fun AndroidPlatformHost.createGlesDevice(): GlesDevice = GlesDevice.create(AndroidGlesApi).also { device ->
    graphics = object : AndroidPlatformHost.Graphics {
        override fun contextLost() = device.onContextLost()

        override fun contextRestored() = device.restore()
    }
}

/**
 * Until the engine runtime builds for Android, the player clears the screen and says whether the APK carries a pack.
 * The engine's game loop replaces it.
 */
class PlaceholderGame : PlayerGame {
    override fun run(host: AndroidPlatformHost, files: PlayerFiles) {
        val device = host.createGlesDevice()
        Log.i(PlayerActivity.TAG, "Player on ${device.caps.backend} (${device.caps.version}), " +
            "pack: ${files.openPack()?.use { "found" } ?: "none"}")
        host.run(object : HostApp {
            override fun frame(dt: Float) {
                val size = host.surfaceSize()
                device.beginFrame()
                val cmd = device.commandList()
                cmd.beginPass(null, clear = ClearValues(CLEAR_COLOR, 1f), viewport = IntRect(0, 0, size.width, size.height))
                cmd.endPass()
                device.endFrame()
            }

            override fun closing() {
                device.close()
                RhiContext.device = null
            }
        })
    }

    private companion object {
        val CLEAR_COLOR = floatArrayOf(0.10f, 0.12f, 0.16f, 1f)
    }
}
