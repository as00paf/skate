package com.pafoid.skate.android.game

import android.util.Log
import com.pafoid.skate.android.PlayerActivity
import com.pafoid.skate.android.PlayerFiles
import com.pafoid.skate.android.PlayerGame
import com.pafoid.skate.android.createGlesDevice
import com.pafoid.skate.android.host.AndroidPlatformHost
import com.pafoid.skate.android.scripts.DexScriptLoader
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.launcher.GameLoop
import com.pafoid.skate.engine.platform.PlatformRuntime
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.render.MobileQualityTier
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.PauseSource
import com.pafoid.skate.engine.ui.isShowing

class EngineGame(
    private val openPack: (PlayerFiles) -> PackSource? = { it.openPack() },
    private val readScriptAsset: (PlayerFiles, String) -> ByteArray? = { files, path -> files.readAsset(path) },
    private val onFrame: ((Frame) -> Unit)? = null,
    private val tier: MobileQualityTier = MobileGraphics.TIER,
) : PlayerGame {
    class Frame(val engine: Engine, val device: GlesDevice, val width: Int, val height: Int, val updateNs: Long)

    override fun run(host: AndroidPlatformHost, files: PlayerFiles) {
        val pack = checkNotNull(openPack(files)) { "the APK carries no game pack (${PlayerFiles.PACK_ASSET}, stored)" }
        pack.use { play(host, files, it) }
    }

    private fun play(host: AndroidPlatformHost, files: PlayerFiles, pack: PackSource) {
        val engine = Engine()
        host.display = engine.uiDisplay
        engine.logger.consoleSink = ::logToLogcat
        val session = Session(engine)
        try {
            start(host, files, pack, session)
        } finally {
            session.close()
        }
    }

    private fun start(host: AndroidPlatformHost, files: PlayerFiles, pack: PackSource, session: Session) {
        val engine = session.engine
        val game = PackedGame.read(pack, engine.serializer)
        val project = game.project
        val device = host.createGlesDevice().also { session.device = it }
        Log.i(PlayerActivity.TAG, "Player on ${device.caps.backend} (${device.caps.version}): ${project.name}")
        val settings = GameSettingsStore(files.settings(), engine.logger)
        settings.update {
            it.copy(supportedLanguages = project.supportedLanguages, locale = it.startLocale(project.supportedLanguages))
        }

        val graphics = MobileGraphics.apply(project, tier)
        Log.i(PlayerActivity.TAG, "Mobile quality tier: $graphics")
        engine.start(0L, device)
        engine.systemManager.getSystem<ScriptingSystem>()?.registerHost(
            DexScriptLoader.host(engine.serializer.assetPaths::readBytes) { path -> readScriptAsset(files, path) },
        )
        MobileTiming.apply(project, engine.systemManager)
        engine.foliageSystem.scenePath = project.defaultScene.takeIf { it.isNotBlank() }
        val module = PlayerModule.register(project.name, game::readBytes, { path -> readScriptAsset(files, path) }, engine.serializer, engine.logger)
        session.module = module
        if (!ProjectRuntime(engine).openPacked(project, game.pack, game.atlas, game.headerSize)) {
            error("the pack's default scene '${project.defaultScene}' did not load")
        }
        module?.startPlay(engine)
        engine.audioEngine.applyConfig(project.gameplaySettings.audio.toConfig())
        engine.runtimePlaying = true
        engine.openGameSaves(project.name, files.saves(project.name))
        engine.replayVideo.store = files.videos(project.name)
        session.platform = PlatformRuntime(
            addSystem = { engine.systemManager.addSystem(it) },
            removeSystem = { engine.systemManager.removeSystem(it) },
            onFallback = { engine.logger.logGame("Running without platform services: $it") },
            onWarning = { engine.logger.logGame(it, LogLevel.WARN) },
        ).also { it.start(project.steam) }
        engine.random.reseed(resolveSeed(project.randomSeed, settings.settings.randomSeed))
        installGameUi(engine, host, settings)

        Log.i(PlayerActivity.TAG, "$PLAYING_LOG '${engine.sceneManager.currentScene?.name}'")
        PlayerSplash.runWithSplash(project, engine.renderer::showSplash) {
            host.run(GameLoop(host, Target(session, device, FramePresenter(project.display)), project.display))
        }
    }

    private class Session(val engine: Engine) {
        var device: GlesDevice? = null
        var platform: PlatformRuntime? = null
        var module: ProjectModuleHost? = null
        private var closed = false

        fun close() {
            if (closed) return
            closed = true
            release("platform services") { platform?.shutdown() }
            release("game module") { module?.close() }
            release("project") { ProjectRuntime(engine).reset() }
            engine.destroy()
            release("caches") { PackCaches.clear() }
            device?.close()
            RhiContext.device = null
        }

        private inline fun release(what: String, action: () -> Unit) {
            try {
                action()
            } catch (e: Exception) {
                Log.w(PlayerActivity.TAG, "Releasing the game's $what failed", e)
            }
        }
    }

    private inner class Target(
        private val session: Session,
        private val device: GlesDevice,
        private val presenter: FramePresenter,
    ) : GameLoop.Target {
        private val engine = session.engine
        private var updateNs = 0L

        override fun setPointerArea(width: Int, height: Int) =
            engine.inputProvider.mouseListener.setViewRect(ViewRect(0f, 0f, width.toFloat(), height.toFloat()))

        override fun setPointerRect(rect: ViewRect) = engine.inputProvider.mouseListener.setViewRect(rect)

        override fun framebufferSize() = engine.renderer.frameBuffer.let { it.width to it.height }

        override fun resizeFramebuffer(width: Int, height: Int) = engine.resizeFrameBuffer(width, height)

        override fun update(dt: Float) {
            val start = System.nanoTime()
            engine.update(dt)
            updateNs = System.nanoTime() - start
        }

        override fun present() {
            val frameBuffer = engine.renderer.frameBuffer
            present(IntRect(0, 0, frameBuffer.width, frameBuffer.height), IntRect(0, 0, 0, 0))
        }

        override fun present(window: IntRect, view: IntRect) {
            val frameBuffer = engine.renderer.frameBuffer
            presenter.present(device.commandList(), frameBuffer.target, window, view)
            onFrame?.invoke(Frame(engine, device, frameBuffer.width, frameBuffer.height, updateNs))
            device.endFrame()
        }

        override fun frameDone() = Unit

        override fun pauseRequested(source: PauseSource) = engine.requestPause(source)

        override var pauseMenuOpen: Boolean
            get() = engine.systemManager.getSystem<PauseMenuSystem>()?.isShowing == true
            set(open) {
                engine.systemManager.getSystem<PauseMenuSystem>()?.isShowing = open
            }

        override fun shutdown() = session.close()
    }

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

    companion object {
        const val ENGINE_TAG = "SkateEngine"
        const val PLAYING_LOG = "Playing"

        private fun logToLogcat(text: String, level: LogLevel) {
            val priority = when (level) {
                LogLevel.ERROR -> Log.ERROR
                LogLevel.WARN -> Log.WARN
                LogLevel.DEBUG -> Log.DEBUG
                LogLevel.INFO, LogLevel.ACTION -> Log.INFO
            }
            Log.println(priority, ENGINE_TAG, text)
        }
    }
}
