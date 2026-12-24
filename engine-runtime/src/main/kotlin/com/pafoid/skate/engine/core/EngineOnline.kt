package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.net.online.OnlineJoinCodes
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.net.session.NetWorld
import com.pafoid.skate.engine.platform.PlatformServices
import com.pafoid.skate.engine.scripting.runtime.ScriptNetEntities

internal fun onlineSession(engine: Engine, platform: PlatformServices): NetSession {
    val logger = engine.logger
    return NetSession(
        platform,
        NetWorld(
            loadScene = { name, opened ->
                engine.systemManager.getSystem<ScriptingSystem>()?.requestScene?.invoke(name, opened) ?: false
            },
            entities = ScriptNetEntities(engine.scriptSpawner, { engine.sceneManager.currentScene }) {
                logger.log(it, LogLevel.WARN)
            },
            input = { engine.systemManager.getSystem<InputSystem>()?.reader },
        ),
        joinCodes = OnlineJoinCodes.create(),
        log = { logger.logGame("Online: $it", LogLevel.WARN) },
    )
}
