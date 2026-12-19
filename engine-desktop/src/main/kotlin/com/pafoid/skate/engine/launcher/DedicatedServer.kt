package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.platform.Platform
import com.pafoid.skate.engine.platform.PlatformRuntime
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.utils.Atlas
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The game started with `--server`: the game's pack on a headless [Engine] (every simulation system, no window, GL or
 * audio) that hosts one session with no local player.
 */
object DedicatedServer {
    const val FLAG = "--server"

    fun requested(args: Array<String>): Boolean = FLAG in args

    private class Opened(val project: Project, val source: PackSource, val header: Atlas, val headerSize: Int)

    /** Runs until [stop] is set; false when the game could not be opened. */
    fun run(engine: Engine, stop: AtomicBoolean = AtomicBoolean(false)): Boolean {
        val opened = open(engine) ?: return false
        engine.startHeadless()
        try {
            return play(engine, opened, stop)
        } finally {
            engine.destroy()
        }
    }

    private fun open(engine: Engine): Opened? {
        val pack = GameBin.read(engine.logger) ?: return null
        val (header, headerSize) = readFileHeader(pack.source)
        val project = header?.takeIf { headerSize > 0 }?.let { loadProjectAndIcon(pack.source, it, headerSize).first }
        return if (header != null && project != null) Opened(project, pack.source, header, headerSize) else null
    }

    private fun play(engine: Engine, game: Opened, stop: AtomicBoolean): Boolean {
        val hosting = openScene(engine, game) && startSession(engine, game.project)
        if (hosting) ServerLoop(game.project.network.tickRate, update = engine::update, shouldStop = stop::get).run()
        return hosting
    }

    private fun openScene(engine: Engine, game: Opened): Boolean {
        val project = game.project
        if (project.physicsFPS > 0) engine.systemManager.fixedTimeStep = 1f / project.physicsFPS
        val module = GameModuleStartup.register(
            project.name,
            GameModuleStartup.reader(game.source, game.header, game.headerSize),
            engine.serializer,
            engine.logger,
        )
        val opened = ProjectRuntime(engine).openPacked(project, game.source, game.header, game.headerSize)
        if (opened) {
            module?.startPlay(engine)
            engine.runtimePlaying = true
        }
        return opened
    }

    private fun startSession(engine: Engine, project: Project): Boolean {
        val runtime = PlatformRuntime(
            addSystem = { engine.systemManager.addSystem(it) },
            removeSystem = { engine.systemManager.removeSystem(it) },
            onFallback = { engine.logger.logGame("Running without Steam: $it") },
            onWarning = { engine.logger.logGame(it, LoggerService.LogLevel.WARN) },
            net = engine::newNetSession,
        )
        GameStartup.startPlatform(project, runtime)
        return Platform.session?.host() == true
    }
}
