package com.pafoid.skate.editor.settings

import kotlinx.serialization.Serializable
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.settings.AudioSettings

@Serializable
data class HardwareSettings(
    val display: DisplaySettings = DisplaySettings(),
    val audio: AudioSettings = AudioSettings()
) {
}