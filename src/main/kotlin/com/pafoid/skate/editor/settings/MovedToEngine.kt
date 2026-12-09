package com.pafoid.skate.editor.settings

import com.pafoid.skate.engine.settings.GraphicsQuality as EngineGraphicsQuality
import com.pafoid.skate.engine.settings.ShadowQuality as EngineShadowQuality
import com.pafoid.skate.engine.settings.TextureQuality as EngineTextureQuality
import com.pafoid.skate.engine.settings.GraphicsSettings as EngineGraphicsSettings
import com.pafoid.skate.engine.settings.AudioSettings as EngineAudioSettings

/*
 * ECS-48 (TLG-12 §6 slice 1): these types moved to the engine so the runtime imports no editor package. The aliases
 * keep branches written before the move compiling; new code imports the engine types. Remove once those branches have
 * merged. Runtime code (engine/, game/) may not use them: RuntimeEditorIndependenceGuardTest.
 */

typealias GraphicsQuality = EngineGraphicsQuality
typealias ShadowQuality = EngineShadowQuality
typealias TextureQuality = EngineTextureQuality
typealias GraphicsSettings = EngineGraphicsSettings
typealias AudioSettings = EngineAudioSettings
