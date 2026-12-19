package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.net.NetSettings
import com.pafoid.skate.engine.net.session.CODE
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.platform.Platform
import com.pafoid.skate.engine.platform.PlatformRuntime
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.utils.Atlas
import java.io.File

/**
 * The game started with `--server`: the game's pack on a headless [Engine] (every simulation system, no window, GL or
 * audio) that hosts one session with no local player. [ServerSettings] come from `server.properties` and the flags.
 * It stops on `stop` (or `quit`) typed on its input, or on a termination signal; clients then see the session end.
 */
object DedicatedServer {
    const val FLAG = "--server"

    fun requested(args: Array<String>): Boolean = FLAG in args

    private class Opened(
        val project: Project,
        val source: PackSource,
        val header: Atlas,
        val headerSize: Int,
        val dir: File,
    )

    /** Runs until [stop] is set; false when the game could not be opened or the settings are wrong. */
    fun run(engine: Engine, args: List<String> = emptyList(), stop: ServerStop = ServerStop()): Boolean {
        val (opened, settings) = prepare(engine, args) ?: return false
        engine.startHeadless()
        stop.listen()
        try {
            return play(engine, opened, settings, stop)
        } finally {
            engine.destroy()
            stop.finished()
        }
    }

    private fun prepare(engine: Engine, args: List<String>): Pair<Opened, ServerSettings>? {
        val opened = open(engine)
        val settings = opened?.let { settingsFor(engine, it, args) }
        if (opened == null || settings == null) return null
        settings.scene?.let { name -> scenePath(name, opened.header)?.let { opened.project.defaultScene = it } }
        return opened to settings
    }

    private fun settingsFor(engine: Engine, game: Opened, args: List<String>): ServerSettings? = try {
        ServerSettings.withArgs(ServerSettings.read(File(game.dir, ServerSettings.FILE_NAME)), args).also {
            val scene = it.scene
            require(scene == null || scenePath(scene, game.header) != null) { "Scene '$scene' is not in the pack" }
        }
    } catch (e: IllegalArgumentException) {
        engine.logger.logGame("Dedicated server settings: ${e.message}", LoggerService.LogLevel.ERROR)
        null
    }

    private fun scenePath(name: String, header: Atlas): String? {
        val scenes = FileType.SCENE.extensions.flatMap { header[it].orEmpty() }.map { it.path }
        return GameAutomationConfig.scenePath(name, scenes)
    }

    private fun open(engine: Engine): Opened? {
        val pack = GameBin.read(engine.logger) ?: return null
        val (header, headerSize) = readFileHeader(pack.source)
        val project = header?.takeIf { headerSize > 0 }?.let { loadProjectAndIcon(pack.source, it, headerSize).first }
        return header?.let { atlas -> project?.let { Opened(it, pack.source, atlas, headerSize, pack.dir) } }
    }

    private fun play(engine: Engine, game: Opened, settings: ServerSettings, stop: ServerStop): Boolean {
        val hosting = openScene(engine, game) && startSession(engine, game.project, settings)
        if (hosting) {
            engine.logger.logGame("Dedicated server running; type 'stop' to end it")
            ServerLoop(NetSettings.config.tickRate, update = engine::update, shouldStop = stop.requested::get).run()
            Platform.session?.leave()
        }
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

    private fun startSession(engine: Engine, project: Project, settings: ServerSettings): Boolean {
        val config = NetSettings.config
        NetSettings.config = config.copy(
            port = settings.port ?: config.port,
            maxPlayers = maxOf(config.maxPlayers, settings.maxPlayers ?: 0),
        )
        val runtime = PlatformRuntime(
            addSystem = { engine.systemManager.addSystem(it) },
            removeSystem = { engine.systemManager.removeSystem(it) },
            onFallback = { engine.logger.logGame("Running without Steam: $it") },
            onWarning = { engine.logger.logGame(it, LoggerService.LogLevel.WARN) },
            net = engine::newNetSession,
        )
        GameStartup.startPlatform(project, runtime)
        val session = Platform.session ?: return false
        session.addListener { name, data ->
            if (name == CODE) engine.logger.logGame("Join code: ${data["code"]}")
        }
        val hosting = session.host(settings.hostOptions())
        if (hosting) logEndpoints(engine, session)
        return hosting
    }

    private fun logEndpoints(engine: Engine, session: NetSession) {
        session.addresses.forEach { engine.logger.logGame("Join by address: $it") }
        session.code?.let { engine.logger.logGame("Join code: $it") }
    }
}
