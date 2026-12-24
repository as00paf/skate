package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.video.DesktopVideoStore
import com.pafoid.skate.engine.assets.video.replayVideosDirectory
import com.pafoid.skate.engine.core.DebrisSettings
import com.pafoid.skate.engine.core.DesktopPlatformHost
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.Window
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.fileExtension
import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.platform.FileBrowser
import com.pafoid.skate.engine.platform.LwjglNatives
import com.pafoid.skate.engine.platform.PlatformRuntime
import com.pafoid.skate.engine.platform.host.PlatformHost
import com.pafoid.skate.engine.project.DisplaySettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQualityPreset
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.GameSettings
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.PauseSource
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import com.pafoid.skate.engine.ui.isShowing
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.utils.ProjectExporter
import java.io.File
import java.nio.ByteBuffer
import kotlin.system.exitProcess

private val engine = run {
    LwjglNatives.prepare()
    Engine()
}

private val frameLimiter = FrameLimiter()

/** The command line, for a launch from a Steam invite (`+connect_lobby <id>`). */
private var launchArgs: List<String> = emptyList()

fun main(args: Array<String>) {
    launchArgs = args.toList()
    if (DedicatedServer.requested(args)) {
        if (!DedicatedServer.run(engine, args.toList())) exitProcess(1)
        return
    }
    val automation = startAutomation()
    GameAutomation.guard(automation) { runGame(automation) }
}

/** `project.play`'s automation file ([GameAutomationConfig.ENV]); one that cannot be read stops the game (exit 2). */
private fun startAutomation(): GameAutomation? {
    val config = try {
        GameAutomationConfig.fromEnvironment()
    } catch (e: Exception) {
        engine.logger.logError("Could not read the automation file", e, source = "game")
        exitProcess(2)
    } ?: return null
    return GameAutomation(config, engine.logger).also { it.start() }
}

private fun runGame(automation: GameAutomation?) {
    val pack = GameBin.read(engine.logger) ?: return
    // A jar cannot carry -Dskate.debug, so a Debug export with the pack inside the jar records it in the pack index.
    if (pack.debug && System.getProperty(ProjectExporter.DEBUG_PROPERTY) == null) System.setProperty(ProjectExporter.DEBUG_PROPERTY, "true")
    val binFile = pack.source
    val (header, headerSize) = readFileHeader(binFile)
    if (header == null || headerSize <= 0) return

    val (project, icon) = loadProjectAndIcon(binFile, header, headerSize)
    if (project == null) return
    automation?.config?.scene?.let { name -> project.defaultScene = automationScene(name, header) }

    val projectRuntime = ProjectRuntime(engine)
    val settings = GameSettingsStore(gameSettingsFileIn(pack.dir), engine.logger, pack.settingsDefaults)

    GameStartup.applyLanguage(project, settings)

    val requested = GameGraphics.requested(project.graphicsBackend, settings)
    val (width, height) = automation?.config?.windowSize(project.resolution.x, project.resolution.y) ?: (project.resolution.x to project.resolution.y)
    // The player's F11 / Alt+Enter choice wins over the project's; automation's window size wins over both.
    val startFullscreen = GameFullscreen.startFullscreen(settings.settings, project.fullscreen)
    val fullscreen = automation?.config?.fullscreen(startFullscreen) ?: startFullscreen
    val window = GameGraphics.start(requested, engine.logger, settings) { backend ->
        Window(
            initialWidth = width,
            initialHeight = height,
            title = project.name,
            icon = icon,
            backend = backend,
            fullscreen = fullscreen,
            vsync = project.vsync,
            visible = automation?.config?.hidden != true,
        )
    }.window

    window.windowController.setFullscreen(fullscreen)
    val fullscreenSwitch = GameFullscreen(settings, fullscreen, window.windowController::setFullscreen)
    engine.start(window.glfwWindow, window.device)

    if (project.physicsFPS > 0) engine.systemManager.fixedTimeStep = 1f / project.physicsFPS
    GameStartup.installFrameRate(engine.gameOptions, frameLimiter, project, settings)
    GameStartup.installFullscreen(engine.gameOptions, project, fullscreenSwitch, automation?.config)

    GameStartup.useScenePath(engine.foliageSystem, project)
    // The game module registers before the first scene, so the scenes' module components load.
    val gameModule = GameModuleStartup.register(project.name, GameModuleStartup.reader(binFile, header, headerSize), engine.serializer, engine.logger)
    engine.gameLocale.attach(settings)
    if (projectRuntime.openPacked(project, binFile, header, headerSize)) {
        // install after the engine starts: the module's systems, options and event handlers.
        gameModule?.startPlay(engine)
        engine.audioEngine.applyConfig(project.gameplaySettings.audio.toConfig())
        applyGameGraphicsSettings(settings.settings, project)
        engine.runtimePlaying = true
        // The save folder is the player's, outside the pack; project.play's own folder under automation.
        val savesDir = automation?.config?.savesDir
        if (savesDir != null) engine.openGameSaves(project.name, savesDir) else engine.openGameSaves(project.name)
        openReplayVideos(project, savesDir?.absoluteFile?.parentFile)
        GameStartup.startPlatform(project, platformRuntime(), launchArgs)
        // -Dskate.seed, then game.settings.json "randomSeed", then the project's seed.
        engine.random.reseed(resolveSeed(project.randomSeed, settings.settings.randomSeed))
        val host = DesktopPlatformHost(window)
        installGameUi(host, settings)
        val target = gameLoopTarget(host, automation, project.display, fullscreenSwitch)
        val loop = GameLoop(host, target, project.display)
        GameStartup.runWithSplash(project, engine.renderer::showSplash) { host.run(loop) }
    }
}

private fun platformRuntime() = PlatformRuntime(
    addSystem = { engine.systemManager.addSystem(it) },
    removeSystem = { engine.systemManager.removeSystem(it) },
    onFallback = { engine.logger.logGame("Running without Steam: $it") },
    onWarning = { engine.logger.logGame(it, LoggerService.LogLevel.WARN) },
    net = engine::newNetSession,
)

private fun openReplayVideos(project: Project, runFolder: File?) {
    engine.replayVideo.store = if (runFolder == null) {
        DesktopVideoStore(project.name, replayVideosDirectory(project.replay.outputFolder))
    } else {
        DesktopVideoStore(project.name, videos = File(runFolder, "Videos"), cache = File(runFolder, "Cache"))
    }
    engine.replayVideo.showInFolder = FileBrowser::reveal
}

/** The packed scene the automation names; an unknown name stops the game with the pack's scenes in the message. */
private fun automationScene(name: String, header: Atlas): String {
    val scenes = FileType.SCENE.extensions.flatMap { header[it].orEmpty() }.map { it.path }
    return GameAutomationConfig.scenePath(name, scenes) ?: throw IllegalArgumentException(
        "Scene '$name' is not in the game's pack (scenes: ${scenes.joinToString(transform = GameAutomationConfig::sceneName).ifEmpty { "none" }})",
    )
}

private fun gameLoopTarget(
    host: PlatformHost,
    automation: GameAutomation?,
    display: DisplaySettings,
    fullscreen: GameFullscreen,
) = object : GameLoop.Target {
    private val barColor = ClearValues(color = display.barRgba())

    override fun setPointerArea(width: Int, height: Int) =
        engine.inputProvider.mouseListener.setViewRect(ViewRect(0f, 0f, width.toFloat(), height.toFloat()))

    override fun setPointerRect(rect: ViewRect) = engine.inputProvider.mouseListener.setViewRect(rect)

    override fun framebufferSize() = engine.renderer.frameBuffer.let { it.width to it.height }

    override fun resizeFramebuffer(width: Int, height: Int) = engine.resizeFrameBuffer(width, height)

    override fun update(dt: Float) {
        // Before engine.update: it ends the input frame.
        fullscreen.update(engine.inputProvider::isKeyPressed, engine.inputProvider::keyBeginPress)
        automation?.frame(
            dt,
            playTimeline = { engine.systemManager.getSystem<InputSystem>()?.playTimeline(it) },
            undefinedActions = { timeline ->
                engine.systemManager.getSystem<InputSystem>()?.let { timeline.unknownActions(it.actionMap) }.orEmpty()
            },
            // As the pause menu's Quit (engine.pauseActions.quit is host::requestClose).
            requestClose = host::requestClose,
            positionOf = { path -> engine.sceneManager.currentScene?.let { GameAutomation.worldPosition(it, path) } },
        )
        engine.update(dt)
    }

    override fun present() = presentFrame()

    override fun present(window: IntRect, view: IntRect) = presentFrame(window, view, barColor)

    override fun frameDone() {
        frameLimiter.endFrame()
    }

    override fun pauseRequested(source: PauseSource) = engine.requestPause(source)

    override var pauseMenuOpen: Boolean
        get() = engine.systemManager.getSystem<PauseMenuSystem>()?.isShowing == true
        set(open) {
            engine.systemManager.getSystem<PauseMenuSystem>()?.isShowing = open
        }

    // Engine first: on Vulkan the device and its window are released right after.
    override fun shutdown() = engine.destroy()
}

/**
 * Only Restart and Quit are the game's: Restart reloads the current scene as it was when it became current.
 * [settings] are attached before the first scene loads, so it starts with the player's options, and again here: the
 * project's audio levels and the game module's own options came after that.
 */
private fun installGameUi(host: PlatformHost, settings: GameSettingsStore) {
    if (engine.sceneManager.currentScene == null) return
    loadGameStrings()
    engine.gameLocale.attach(settings)
    // Restart restores the scene that is current then, as it was when it became current.
    val sceneRestart = GameSceneRestart(engine.sceneManager, engine.serializer, engine.eventSystem)
    engine.pauseActions.restart = {
        sceneRestart.restart()
        // A restart replays the run: same random values as at launch.
        engine.random.restart()
    }
    engine.pauseActions.quit = host::requestClose
    applyPostProcessQuality(settings.settings.graphicsQuality)
}

private fun applyPostProcessQuality(qualityName: String?) {
    if (qualityName == null) return
    val quality = PostProcessQuality.fromGraphicsQuality(qualityName)
    val settings = engine.renderer.renderResources.renderPasses.postProcess.getSettings()
    PostProcessQualityPreset.apply(quality, settings)
}

/** Nothing is read from the working directory. */
private fun loadGameStrings() {
    val packed = engine.assetsManager.assetsResolver.readAll(PackedStrings::isTable)
    if (packed.isEmpty()) {
        engine.logger.logGame("game.bin has no string tables; UI text shows its keys", LoggerService.LogLevel.WARN)
        return
    }
    engine.gameStrings.addStrings(PackedStrings.source(packed))
}

/** The Window's own width/height stay 1920x1080 after going fullscreen; the framebuffer has the real size. */
private fun presentFrame() {
    val frameBuffer = engine.renderer.frameBuffer
    presentRect = GameView.presentRect(frameBuffer.width, frameBuffer.height, presentRect)
    engine.device.commandList().blit(frameBuffer.target, null, dstRect = presentRect, filter = Filter.LINEAR)
}

/**
 * A FIXED aspect ([view] smaller than [window]): the back buffer is cleared to the bar colour, then the frame goes in
 * [view] ([GameView.presentLetterboxed]). An empty [view] (minimised window) presents as [presentFrame] does.
 */
private fun presentFrame(window: IntRect, view: IntRect, bars: ClearValues) {
    if (view.isEmpty || view == window) return presentFrame()
    GameView.presentLetterboxed(engine.device.commandList(), engine.renderer.frameBuffer.target, window, view, bars)
}

private var presentRect = IntRect(0, 0, 0, 0)

/** The entries after the header are not read. */
fun readFileHeader(binFile: PackSource): Pair<Atlas?, Int> {
    val headerSizeData = ByteBuffer.wrap(binFile.read(0, Int.SIZE_BYTES))
    val headerSize = headerSizeData.int + Int.SIZE_BYTES
    val rawData = binFile.read(Int.SIZE_BYTES.toLong(), headerSize - Int.SIZE_BYTES)
    val data = rawData.toString(Charsets.UTF_8)
    try {
        val parsedData = engine.serializer.decode<Atlas?>(data)
        return Pair(parsedData, headerSize)
    } catch (ex: Exception) {
        engine.logger.logError("Could not read the game.bin header", ex, source = "game")
    }
    return null to 0
}

fun loadProjectAndIcon(binFile: PackSource, atlas: Atlas, offset: Int): Pair<Project?, ByteArray?> {
    var currentOffset = offset
    var project: Project? = null
    atlas.keys.forEach { key ->
        atlas[key]?.forEach { info ->
            if (key in FileType.PROJECT_FILE.extensions) {
                val data = PackBuilder.unpack(binFile.read(info.position.toLong() + offset, info.size), info.compressed)
                    .toString(Charsets.UTF_8)
                try {
                    project = engine.serializer.decodeFile<Project?>(FileKind.PROJECT, data)
                } catch (e: Exception) {
                    engine.logger.logError("Could not load the project file from game.bin", e, source = "game")
                }
            }
            currentOffset += info.size
        }
    }

    val icon = project?.iconPath?.let { iconPath ->
        val extension = iconPath.fileExtension()
        val info = atlas.get(extension)?.firstOrNull {
            it.path == iconPath
        }
        info?.let {
            PackBuilder.unpack(binFile.read(info.position.toLong() + offset, info.size), info.compressed)
        }
    }

    return project to icon
}

/** A null setting keeps the project's value, or the engine default. */
private fun applyGameGraphicsSettings(gameSettings: GameSettings, project: Project?) {
    // Empty LOD values follow the quality tier set below.
    GameStartup.applyLod(project)
    TerrainStreamingSettings.applyQuality(
        gameSettings.graphicsQuality ?: project?.graphicsQuality?.name
    )
    DebrisSettings.applyQuality(gameSettings.graphicsQuality ?: project?.graphicsQuality?.name)
    if (gameSettings.graphicsQuality == null && project != null) {
        val quality = GraphicsQuality.valueOf(project.graphicsQuality.name)
        ShadowSettings.quality = quality.shadowQualityLevel
        PostProcessQualityPreset.apply(
            PostProcessQuality.fromGraphicsQuality(quality.name),
            engine.renderer.renderResources.renderPasses.postProcess.getSettings()
        )
    }
    if (gameSettings.msaaSamples == null && project != null) {
        MsaaSettings.samples = project.msaaSamples.coerceIn(0, 8)
    }
    if (gameSettings.textureQuality == null && project != null) {
        val level = TextureQualityLevel.fromName(project.textureQuality.name)
        TextureQualitySettings.apply(level, emptyList())
    }

    gameSettings.msaaSamples?.let {
        MsaaSettings.samples = it.coerceIn(0, 8)
    }
    gameSettings.textureQuality?.let {
        val level = TextureQualityLevel.fromName(it)
        TextureQualitySettings.apply(level, emptyList())
    }
    gameSettings.graphicsQuality?.let {
        val quality = GraphicsQuality.valueOf(it)
        ShadowSettings.quality = quality.shadowQualityLevel
        applyPostProcessQuality(it)
    }
}

private val GraphicsQuality.shadowQualityLevel: ShadowQualityLevel
    get() = ShadowQualityLevel.fromName(name)
