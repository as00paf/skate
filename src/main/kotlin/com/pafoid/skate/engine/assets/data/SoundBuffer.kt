package com.pafoid.skate.engine.assets.data

import com.pafoid.skate.engine.audio.AudioDevice
import com.pafoid.skate.engine.audio.AudioDevices

class SoundBuffer(val filePath: String) {

    var bufferId: Int = -1
    var durationInSeconds: Float = 0f

    /** Frees the buffer on [device] (the one it was loaded on). */
    fun delete(device: AudioDevice = AudioDevices.default) {
        if (bufferId != -1) device.deleteBuffer(bufferId)
        bufferId = -1
    }
}
