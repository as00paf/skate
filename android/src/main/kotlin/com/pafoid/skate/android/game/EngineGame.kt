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

/**
 * The exported game: the engine runtime on the host's GL ES context, playing the pack's default scene, as the
 * desktop's `GameMain` does with a window. The project's game module ([PlayerModule], from its dex) registers before
 * the scene opens and installs once the engine runs. No Steam (the platform runtime finds no provider and runs without). Input
 * and audio are the Android backends' services: `AndroidInputBackend` (gamepads, touch as the UI pointer) and
 * `AndroidAudioDevice` (OpenAL Soft).
 *
 * [openPack] is the APK's `game.bin` by default; tests read theirs. [onFrame] runs on the frame thread after each
 * frame is presented and before it is ended, with the device still able to read the window back.
 */
class EngineGame(
    private val openPack: (PlayerFiles) -> PackSource? = { it.openPack() },
    /** The precompiled scripts' and the game module's dex files, APK assets beside the pack. */
    private val readScriptAsset: (PlayerFiles, String) -> ByteArray? = { files, path -> files.readAsset(path) },
    private val onFrame: ((Frame) -> Unit)? = null,
    /** Caps the project's graphics settings; tests pass their own to measure another tier. */
    private val tier: MobileQualityTier = MobileGraphics.TIER,
) : PlayerGame {
    /** What a frame hook sees. [updateNs]: how long this frame's `Engine.update` (systems and render passes) took. */
    class Frame(val engine: Engine, val device: GlesDevice, val width: Int, val height: Int, val updateNs: Long)

    override fun run(host: AndroidPlatformHost, files: PlayerFiles) {
        val pack = checkNotNull(openPack(files)) { "the APK carries no game pack (${PlayerFiles.PACK_ASSET}, stored)" }
        pack.use { play(host, files, it) }
    }

    private fun play(host: AndroidPlatformHost, files: PlayerFiles, pack: PackSource) {
        val engine = Engine()
        // The UI keeps clear of the cutout and system bars, and scales physical-size canvases by the density
        host.display = engine.uiDisplay
        // Not a lambda over this game: a static that keeps the engine's logger must not reach onFrame
        engine.logger.consoleSink = ::logToLogcat
        val session = Session(engine)
        // The frame loop closes the session when it ends (Target.shutdown); this closes a game that failed to start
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

        // Before start: the renderer reads MSAA when it creates the scene frame buffer
        val graphics = MobileGraphics.apply(project, tier)
        Log.i(PlayerActivity.TAG, "Mobile quality tier: $graphics")
        // 0: no GLFW window; the input backend is the platform's (AndroidInputBackend)
        engine.start(0L, device)
        // Before the scene opens: its scripts load as it does
        engine.systemManager.getSystem<ScriptingSystem>()?.registerHost(
            DexScriptLoader.host(engine.serializer.assetPaths::readBytes) { path -> readScriptAsset(files, path) },
        )
        MobileTiming.apply(project, engine.systemManager)
        engine.foliageSystem.scenePath = project.defaultScene.takeIf { it.isNotBlank() }
        // The game module registers before the first scene, so the scenes' module components load
        val module = PlayerModule.register(project.name, game::readBytes, { path -> readScriptAsset(files, path) }, engine.serializer, engine.logger)
        session.module = module
        if (!ProjectRuntime(engine).openPacked(project, game.pack, game.atlas, game.headerSize)) {
            error("the pack's default scene '${project.defaultScene}' did not load")
        }
        // Its systems, options and event handlers, once the engine runs
        module?.startPlay(engine)
        engine.audioEngine.applyConfig(project.gameplaySettings.audio.toConfig())
        engine.runtimePlaying = true
        engine.openGameSaves(project.name, files.saves(project.name))
        session.platform = PlatformRuntime(
            addSystem = { engine.systemManager.addSystem(it) },
            removeSystem = { engine.systemManager.removeSystem(it) },
            onFallback = { engine.logger.logGame("Running without platform services: $it") },
            onWarning = { engine.logger.logGame(it, LogLevel.WARN) },
        ).also { it.start(project.steam) }
        engine.random.reseed(resolveSeed(project.randomSeed, settings.settings.randomSeed))
        installGameUi(engine, host, settings)

        // An exported game's install test waits for this line (ExportedApkTest)
        Log.i(PlayerActivity.TAG, "$PLAYING_LOG '${engine.sceneManager.currentScene?.name}'")
        PlayerSplash.runWithSplash(project, engine.renderer::showSplash) {
            host.run(GameLoop(host, Target(session, device, FramePresenter(project.display)), project.display))
        }
    }

    /**
     * What the game made, released once when it ends: the activity finishing leaves the process alive, and the next
     * launch must find nothing of this game in memory.
     */
    private class Session(val engine: Engine) {
        var device: GlesDevice? = null
        var platform: PlatformRuntime? = null
        var module: ProjectModuleHost? = null
        private var closed = false

        fun close() {
            if (closed) return
            closed = true
            release("platform services") { platform?.shutdown() }
            // The hook ledger is the process's: the next launch registers the module again
            release("game module") { module?.close() }
            // Project statics (asset sources, physics and net settings, save slots) hold the pack's readers and caches
            release("project") { ProjectRuntime(engine).reset() }
            // Also detaches the input backend: the activity's input state outlives the engine
            engine.destroy()
            // Engine-wide caches filled from this pack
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

        // With a FIXED aspect, touches on the bars fall outside the game's view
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

        // The swap paces frames (EGL swap interval 1)
        override fun frameDone() = Unit

        override fun pauseRequested(source: PauseSource) = engine.requestPause(source)

        override var pauseMenuOpen: Boolean
            get() = engine.systemManager.getSystem<PauseMenuSystem>()?.isOpen == true
            set(open) {
                val menu = engine.systemManager.getSystem<PauseMenuSystem>() ?: return
                if (open) menu.open() else menu.close()
            }

        override fun shutdown() = session.close()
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
