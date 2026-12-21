package com.pafoid.skate.android

import com.pafoid.skate.android.host.AndroidPlatformHost
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice

fun interface PlayerGame {
    fun run(host: AndroidPlatformHost, files: PlayerFiles)
}

fun AndroidPlatformHost.createGlesDevice(): GlesDevice = GlesDevice.create(AndroidGlesApi).also { device ->
    graphics = object : AndroidPlatformHost.Graphics {
        override fun contextLost() = device.onContextLost()

        override fun contextRestored() = device.restore()
    }
}
