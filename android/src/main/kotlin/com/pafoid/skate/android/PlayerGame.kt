package com.pafoid.skate.android

import com.pafoid.skate.android.host.AndroidPlatformHost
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
