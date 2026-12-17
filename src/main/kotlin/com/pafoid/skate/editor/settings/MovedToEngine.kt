package com.pafoid.skate.editor.settings

import com.pafoid.skate.engine.settings.AudioSettings as EngineAudioSettings
import com.pafoid.skate.engine.settings.GraphicsQuality as EngineGraphicsQuality
import com.pafoid.skate.engine.settings.GraphicsSettings as EngineGraphicsSettings
import com.pafoid.skate.engine.settings.ShadowQuality as EngineShadowQuality
import com.pafoid.skate.engine.settings.TextureQuality as EngineTextureQuality

/* These types moved to the engine so the runtime imports no editor package. */

typealias GraphicsQuality = EngineGraphicsQuality
typealias ShadowQuality = EngineShadowQuality
typealias TextureQuality = EngineTextureQuality
typealias GraphicsSettings = EngineGraphicsSettings
typealias AudioSettings = EngineAudioSettings
