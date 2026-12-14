package com.pafoid.skate.android.game

import android.util.Log
import com.pafoid.skate.android.PlayerActivity
import com.pafoid.skate.android.PlayerFiles
import com.pafoid.skate.android.PlayerGame
import com.pafoid.skate.android.createGlesDevice
import com.pafoid.skate.android.scripts.DexScriptLoader
import com.pafoid.skate.android.host.AndroidPlatformHost
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.platform.PlatformRuntime
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQualityPreset
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings
import com.pafoid.skate.engine.core.DebrisSettings
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.game.GameLoop
import com.pafoid.skate.game.GameView
import com.pafoid.skate.game.player.SkateGameplay

/**
 * The exported game: the engine runtime on the host's GL ES context, playing the pack's default scene, as the
 * desktop's `GameMain` does with a window. No Steam (the platform runtime finds no provider and runs without). Input
 * and audio are the Android backends' services: `AndroidInputBackend` (gamepads, touch as the UI pointer) and
 * `AndroidAudioDevice` (OpenAL Soft).
 *
 * [openPack] is the APK's `game.bin` by default; tests read theirs. [onFrame] runs on the frame thread after each
 * frame is presented and before it is ended, with the device still able to read the window back.
 */
class EngineGame(
    private val openPack: (PlayerFiles) -> PackSource? = { it.openPack() },
    /** The precompiled scripts' dex files, APK assets beside the pack. */
    private val readScriptAsset: (PlayerFiles, String) -> ByteArray? = { files, path -> files.readAsset(path) },
    private val onFrame: ((Frame) -> Unit)? = null,
) : PlayerGame {
    /** What a frame hook sees. */
    class Frame(val engine: Engine, val device: GlesDevice, val width: Int, val height: Int)

    override fun run(host: AndroidPlatformHost, files: PlayerFiles) {
        val pack = checkNotNull(openPack(files)) { "the APK carries no game pack (${PlayerFiles.PACK_ASSET}, stored)" }
        pack.use { play(host, files, it) }
    }

    private fun play(host: AndroidPlatformHost, files: PlayerFiles, pack: PackSource) {
        val engine = Engine()
        engine.logger.consoleSink = { text, level -> Log.println(level.priority, ENGINE_TAG, text) }
        SkateGameplay.register()
        val game = PackedGame.read(pack, engine.serializer)
        val project = game.project
        val device = host.createGlesDevice()
        Log.i(PlayerActivity.TAG, "Player on ${device.caps.backend} (${device.caps.version}): ${project.name}")
        val settings = GameSettingsStore(files.settings(), engine.logger)
        settings.update {
            it.copy(supportedLanguages = project.supportedLanguages, locale = it.startLocale(project.supportedLanguages))
        }

        // 0: no GLFW window; the input backend is the platform's (AndroidInputBackend)
        engine.start(0L, device)
        // Before the scene opens: its scripts load as it does
        engine.systemManager.getSystem<ScriptingSystem>()?.registerHost(
            DexScriptLoader.host(engine.serializer.assetPaths::readBytes) { path -> readScriptAsset(files, path) },
        )
        if (project.physicsFPS > 0) engine.systemManager.fixedTimeStep = 1f / project.physicsFPS
        SkateGameplay.install(engine)
        engine.foliageSystem.scenePath = project.defaultScene.takeIf { it.isNotBlank() }
        if (!ProjectRuntime(engine).openPacked(project, game.pack, game.atlas, game.headerSize)) {
            closeEngine(engine, device)
            error("the pack's default scene '${project.defaultScene}' did not load")
        }
        engine.audioEngine.applyConfig(project.gameplaySettings.audio.toConfig())
        applyProjectGraphics(engine, project)
        engine.runtimePlaying = true
        engine.openGameSaves(project.name, files.saves(project.name))
        PlatformRuntime(
            addSystem = { engine.systemManager.addSystem(it) },
            removeSystem = { engine.systemManager.removeSystem(it) },
            onFallback = { engine.logger.logGame("Running without platform services: $it") },
            onWarning = { engine.logger.logGame(it, LogLevel.WARN) },
        ).start(project.steam)
        engine.random.reseed(resolveSeed(project.randomSeed, settings.settings.randomSeed))
        installGameUi(engine, host, settings)

        // An exported game's install test waits for this line (ExportedApkTest)
        Log.i(PlayerActivity.TAG, "$PLAYING_LOG '${engine.sceneManager.currentScene?.name}'")
        host.run(GameLoop(host, Target(engine, device)))
    }

    private inner class Target(private val engine: Engine, private val device: GlesDevice) : GameLoop.Target {
        private var presentRect = IntRect(0, 0, 0, 0)

        override fun setPointerArea(width: Int, height: Int) =
            engine.inputProvider.mouseListener.setViewRect(ViewRect(0f, 0f, width.toFloat(), height.toFloat()))

        override fun framebufferSize() = engine.renderer.frameBuffer.let { it.width to it.height }

        override fun resizeFramebuffer(width: Int, height: Int) = engine.resizeFrameBuffer(width, height)

        override fun update(dt: Float) = engine.update(dt)

        override fun present() {
            val frameBuffer = engine.renderer.frameBuffer
            presentRect = GameView.presentRect(frameBuffer.width, frameBuffer.height, presentRect)
            device.commandList().blit(frameBuffer.target, null, dstRect = presentRect, filter = Filter.LINEAR)
            onFrame?.invoke(Frame(engine, device, frameBuffer.width, frameBuffer.height))
            device.endFrame()
        }

        // The swap paces frames (EGL swap interval 1)
        override fun frameDone() = Unit

        override var pauseMenuOpen: Boolean
            get() = engine.systemManager.getSystem<PauseMenuSystem>()?.isOpen == true
            set(open) {
                val menu = engine.systemManager.getSystem<PauseMenuSystem>() ?: return
                if (open) menu.open() else menu.close()
            }

        override fun shutdown() = closeEngine(engine, device)
    }

    private fun closeEngine(engine: Engine, device: GlesDevice) {
        engine.destroy()
        device.close()
        RhiContext.device = null
    }

    /** Restart reloads the scene as it was at launch; Quit closes the activity. */
    private fun installGameUi(engine: Engine, host: AndroidPlatformHost, settings: GameSettingsStore) {
        val scene = engine.sceneManager.currentScene ?: return
        val packed = engine.assetsManager.assetsResolver.readAll(PackedStrings::isTable)
        if (packed.isEmpty()) {
            engine.logger.logGame("The pack has no string tables; UI text shows its keys", LogLevel.WARN)
        } else {
            engine.gameStrings.addStrings(PackedStrings.source(packed))
        }
        engine.gameLocale.attach(settings)
        val launchState = ScenePlaySnapshot.capture(scene, engine.serializer)
        engine.pauseActions.restart = {
            engine.sceneManager.currentScene?.let { launchState.restore(engine.sceneManager, engine.serializer, it) }
            engine.random.restart()
        }
        engine.pauseActions.quit = host::requestClose
    }

    /** The project's quality tiers, until a mobile tier exists. */
    private fun applyProjectGraphics(engine: Engine, project: Project) {
        LodSettings.pixelErrorScale = project.lodErrorScale?.let(GraphicsSettings::sanitizeLodScale)
        LodSettings.bias = project.lodBias?.let(GraphicsSettings::sanitizeLodBias)
        val quality = project.graphicsQuality.name
        TerrainStreamingSettings.applyQuality(quality)
        DebrisSettings.applyQuality(quality)
        ShadowSettings.quality = ShadowQualityLevel.fromName(quality)
        PostProcessQualityPreset.apply(
            PostProcessQuality.fromGraphicsQuality(quality),
            engine.renderer.renderResources.renderPasses.postProcess.getSettings(),
        )
        MsaaSettings.samples = project.msaaSamples.coerceIn(0, 8)
        TextureQualitySettings.apply(TextureQualityLevel.fromName(project.textureQuality.name), emptyList())
    }

    private val LogLevel.priority: Int
        get() = when (this) {
            LogLevel.ERROR -> Log.ERROR
            LogLevel.WARN -> Log.WARN
            LogLevel.INFO, LogLevel.ACTION -> Log.INFO
        }

    companion object {
        const val ENGINE_TAG = "SkateEngine"
        const val PLAYING_LOG = "Playing"
    }
}
