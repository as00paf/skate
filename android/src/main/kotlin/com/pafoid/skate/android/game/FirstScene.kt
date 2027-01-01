package com.pafoid.skate.android.game

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.ui.GameSettingsStore

object FirstScene {
    fun open(engine: Engine, game: PackedGame, settings: GameSettingsStore): Boolean {
        engine.audioEngine.applyConfig(game.project.gameplaySettings.audio.toConfig())
        engine.gameLocale.attach(settings)
        return ProjectRuntime(engine).openPacked(game.project, game.pack, game.atlas, game.headerSize)
    }
}
