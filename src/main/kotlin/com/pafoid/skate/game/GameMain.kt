package com.pafoid.skate.game

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.game.player.SkateGameplay
import com.pafoid.skate.engine.core.Window
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.fileExtension
import com.pafoid.skate.engine.platform.PlatformRuntime
import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.ui.GameSettings
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.core.DesktopPlatformHost
import com.pafoid.skate.engine.platform.host.PlatformHost
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.utils.ProjectExporter
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQualityPreset
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings
import com.pafoid.skate.engine.core.DebrisSettings
import java.nio.ByteBuffer
import com.pafoid.skate.engine.ui.gameSettingsFileIn

private val engine = Engine()

/** Paces the game loop to the project's target FPS or the player's pause menu choice (AST-29, GUI-17). */
private val frameLimiter = FrameLimiter()

fun main(args: Array<String>) {
    SkateGameplay.register()
    val pack = GameBin.read(engine.logger) ?: return
    // A jar cannot carry -Dskate.debug; a Debug export with the pack inside the jar records it in the pack index (AST-43).
    if (pack.debug && System.getProperty(ProjectExporter.DEBUG_PROPERTY) == null) System.setProperty(ProjectExporter.DEBUG_PROPERTY, "true")
    val binFile = pack.source
    val (header, headerSize) = readFileHeader(binFile)
    if (header == null || headerSize <= 0) return

    val (project, icon) = loadProjectAndIcon(binFile, header, headerSize)
    if (project == null) return

    val projectRuntime = ProjectRuntime(engine)
    // game.settings.json next to the pack (or the jar holding it): the player's backend choice (AST-12) and locale (GUI-10).
    val settings = GameSettingsStore(gameSettingsFileIn(pack.dir), engine.logger, pack.settingsDefaults)

    // The player's language, else the editor's game language the export saved (GUI-15, GUI-20).
    GameStartup.applyLanguage(project, settings)

    val requested = GameGraphics.requested(project.graphicsBackend, settings)
    val window = GameGraphics.start(requested, engine.logger, settings) { backend ->
        Window(
            initialWidth = project.resolution.x,
            initialHeight = project.resolution.y,
            title = project.name,
            icon = icon,
            backend = backend,
            fullscreen = project.fullscreen,
            vsync = project.vsync,
        )
    }.window

    window.windowController.setFullscreen(project.fullscreen)
    engine.start(window.glfwWindow, window.device)

    if (project.physicsFPS > 0) {
        engine.systemManager.fixedTimeStep = 1f / project.physicsFPS
    }
    SkateGameplay.install(engine)
    GameStartup.installFrameRate(engine.gameOptions, frameLimiter, project, settings)

    // ECS-44: the scene's foliage density masks are read next to it in the pack.
    GameStartup.useScenePath(engine.foliageSystem, project)
    if (projectRuntime.openPacked(project, binFile, header, headerSize)) {
        // The project's mixer (bus volumes and mutes set in the editor) applies to the exported game too (EDT-14).
        engine.audioEngine.applyConfig(project.gameplaySettings.audio.toConfig())
        applyGameGraphicsSettings(settings.settings, project)
        engine.runtimePlaying = true
        // Pause menu Save/Load and scripts' ctx.saves share the player's save folder, outside the pack (GUI-27, GUI-28).
        engine.openGameSaves(project.name)
        // NET-13: Steam (or the no-op fallback) from the project's Steam settings, pumped each frame until exit.
        GameStartup.startPlatform(project, PlatformRuntime(
            addSystem = { engine.systemManager.addSystem(it) },
            removeSystem = { engine.systemManager.removeSystem(it) },
            onFallback = { engine.logger.logGame("Running without Steam: $it") },
            onWarning = { engine.logger.logGame(it, LoggerService.LogLevel.WARN) },
        ))
        // ECS-14: -Dskate.seed, then game.settings.json "randomSeed", then the project's seed.
        engine.random.reseed(resolveSeed(project.randomSeed, settings.settings.randomSeed))
        val host = DesktopPlatformHost(window)
        installGameUi(host, settings, project)
        host.run(GameLoop(host, gameLoopTarget()))
    }
}

/** [GameLoop]'s view of the engine: the frame, the present step and the pause menu (ECS-50). */
private fun gameLoopTarget() = object : GameLoop.Target {
    override fun setPointerArea(width: Int, height: Int) =
        engine.inputProvider.mouseListener.setViewRect(ViewRect(0f, 0f, width.toFloat(), height.toFloat()))

    override fun framebufferSize() = engine.renderer.frameBuffer.let { it.width to it.height }

    override fun resizeFramebuffer(width: Int, height: Int) = engine.resizeFrameBuffer(width, height)

    override fun update(dt: Float) = engine.update(dt)

    override fun present() = presentFrame()

    override fun frameDone() {
        frameLimiter.endFrame()
    }

    override var pauseMenuOpen: Boolean
        get() = engine.systemManager.getSystem<PauseMenuSystem>()?.isOpen == true
        set(open) {
            val menu = engine.systemManager.getSystem<PauseMenuSystem>() ?: return
            if (open) menu.open() else menu.close()
        }

    // Engine first: on Vulkan the device and its window are released right after (VK-01 shutdown order).
    override fun shutdown() = engine.destroy()
}

/**
 * The engine's pause menu (GUI-09), which behaves as in editor Play; only Restart and Quit are the game's: Restart
 * reloads the scene as it was at launch, Quit closes the window. The game adds no HUD of its own: the scene's HUD
 * shows, as in editor Play (GUI-20).
 */
private fun installGameUi(host: PlatformHost, settings: GameSettingsStore, project: Project) {
    val scene = engine.sceneManager.currentScene ?: return
    loadGameStrings()
    // The player's language choice is kept in the same game.settings.json (GUI-10).
    engine.gameLocale.attach(settings)
    val launchState = ScenePlaySnapshot.capture(scene, engine.serializer)
    engine.pauseActions.restart = {
        engine.sceneManager.currentScene?.let { launchState.restore(engine.sceneManager, engine.serializer, it) }
        // A restart replays the run: same random values as at launch.
        engine.random.restart()
    }
    engine.pauseActions.quit = host::requestClose
    applyPostProcessQuality(settings.settings.graphicsQuality)
}

/** Applies the post-processing quality preset to the game's post-process pass. */
private fun applyPostProcessQuality(qualityName: String?) {
    if (qualityName == null) return
    val quality = PostProcessQuality.fromGraphicsQuality(qualityName)
    val settings = engine.renderer.renderResources.renderPasses.postProcess.getSettings()
    PostProcessQualityPreset.apply(quality, settings)
}

/** Game UI text ships only inside game.bin (AST-07); nothing is read from the working directory. */
private fun loadGameStrings() {
    val packed = engine.assetsManager.assetsResolver.readAll(PackedStrings::isTable)
    if (packed.isEmpty()) {
        engine.logger.logGame("game.bin has no string tables; UI text shows its keys", LoggerService.LogLevel.WARN)
        return
    }
    engine.gameStrings.addStrings(PackedStrings.source(packed))
}

/**
 * Presents the scene framebuffer over the whole window. It has the window's framebuffer size ([GameView]); the
 * Window's own width/height are only its initial size and stay 1920x1080 after going fullscreen.
 */
private fun presentFrame() {
    val frameBuffer = engine.renderer.frameBuffer
    presentRect = GameView.presentRect(frameBuffer.width, frameBuffer.height, presentRect)
    engine.device.commandList().blit(frameBuffer.target, null, dstRect = presentRect, filter = Filter.LINEAR)
}

private var presentRect = IntRect(0, 0, 0, 0)

fun readFileHeader(binFile: ByteArray): Pair<Atlas?, Int> = readFileHeader(ByteArrayPackSource(binFile))

/** Reads the atlas header (its size, then the atlas) from [binFile]; the entries after it are not read (AST-40). */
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

fun loadProjectAndIcon(binFile: ByteArray, atlas: Atlas, offset: Int): Pair<Project?, ByteArray?> =
    loadProjectAndIcon(ByteArrayPackSource(binFile), atlas, offset)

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

/**
 * Applies graphics settings from [gameSettings] to the engine's static settings.
 *
 * This allows the player to override the project's graphics settings via game.settings.json.
 * When a setting is null, the project's value (or engine default) is kept.
 */
private fun applyGameGraphicsSettings(gameSettings: GameSettings, project: Project?) {
    // GPL-63: the project's terrain and water LOD; empty values follow the quality tier set below.
    GameStartup.applyLod(project)
    // GUI-19: terrain streaming rings (and the loading screen's prefetch) follow the player's quality, else the project's.
    TerrainStreamingSettings.applyQuality(
        gameSettings.graphicsQuality ?: project?.graphicsQuality?.name
    )
    // ECS-41: the live debris budget follows the same quality.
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