package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.replay.ReplayPlayer
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.BuiltInFeature
import com.pafoid.skate.engine.input.ActionInputReader

/**
 * Replays in every project: a scene with a [ReplayComponent] records, and in replay mode the replay cameras film it.
 * Entering replay mode is the game's (the pause menu's Replay screen, a script).
 */
class ReplayFeature : BuiltInFeature {
    override fun register() = Unit

    override fun install(engine: Engine) {
        val systems = engine.systemManager
        val reader = systems.getSystem<InputSystem>()?.reader
        (reader as? ActionInputReader)?.actions?.let(ReplayActions::bindDefaults)
        val recording = systems.getSystem<SceneReplaySystem>()
            ?: SceneReplaySystem(
                activeCamera = { engine.cameraManager.camera.gameObject },
                extraTracks = { listOfNotNull(systems.getSystem<AudioSystem>()?.replayTrack) },
                warn = { engine.logger.log(it, LogLevel.WARN) },
                options = engine::replayOptions,
            ).also(systems::addSystem)
        if (systems.getSystem<ReplayPlayer>() == null) systems.addSystem(ReplayPlayer())
        if (systems.getSystem<ReplayCameraSystem>() == null) {
            systems.addSystem(ReplayCameraSystem(reader?.let(::ReaderReplayCameraInput), recording::playback))
        }
    }
}
