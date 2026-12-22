package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.defaults.EngineDefaults

object Assets {
    /** Aliases of [EngineDefaults.Shaders], kept for existing callers. */
    object Shaders {
        const val SPLASH = EngineDefaults.Shaders.SPLASH
        const val SHADER_3D_DEFAULT = EngineDefaults.Shaders.DEFAULT_3D
        const val SHADER_2D_BATCH = EngineDefaults.Shaders.BATCH_2D
        const val PICKING = EngineDefaults.Shaders.PICKING
        const val PICKING_3D = EngineDefaults.Shaders.PICKING_3D
        const val DEBUG = EngineDefaults.Shaders.DEBUG_LINES_2D
        const val SKY_DOME = EngineDefaults.Shaders.SKY_DOME
        const val SHADOW = EngineDefaults.Shaders.SHADOW
    }
    object Items {
        const val HAT = EngineDefaults.Items.HAT
        const val GLASSES = EngineDefaults.Items.GLASSES
        const val JACKET = EngineDefaults.Items.JACKET
    }
    object Fonts {
        const val FONTS_FILE = "/fonts/Font Awesome 7 Free-Solid-900.otf"
        const val TEXT_GLYPHS_FILE = "/fonts/VictorMono-Regular.ttf"
    }
    object Themes {
        /** Source folder for dev runs and tests; the jar has them under `/editor/themes`, read through `EditorResources`. */
        const val DIR = "src/main/resources/editor/themes"
    }

    object Strings {
        /** Source folder; the jar has them under `/editor/strings`, read through `EditorResources`. */
        const val EDITOR_STRINGS = "src/main/resources/editor/strings"
        const val GAME_STRINGS = "assets/Data/strings/game"
    }

    /** A project copy in `Assets/Data` or `Assets/Animations` overrides them. */
    object Configs {
        const val SKATER_CHARACTER = EngineDefaults.Data.SKATER_CHARACTER
        const val SKATER_CONTROLLER = EngineDefaults.Animations.SKATER_CONTROLLER
    }

    object Classpath {
        const val APP_ICON = "/app_icon.png"
        const val DEFAULT_TEXTURE = "/textures/default.png"
    }
}
