package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.ecs.systems.FoliageSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.platform.Platform
import com.pafoid.skate.engine.platform.PlatformLaunch
import com.pafoid.skate.engine.platform.PlatformRuntime
import com.pafoid.skate.engine.platform.PlatformServices
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.FullscreenOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore

/** Kept out of [main] so the parity test runs the same code as the game. */
object GameStartup {

    /** The player's own choice, else the startup language the export took from the editor. */
    fun applyLanguage(project: Project, settings: GameSettingsStore) {
        settings.update {
            it.copy(supportedLanguages = project.supportedLanguages, locale = it.startLocale(project.supportedLanguages))
        }
    }

    /** The rate of physics and of the scripts' `onFixedUpdate`; one that is not positive keeps the default. */
    fun applyPhysicsRate(systems: SystemManager, project: Project) {
        if (project.physicsFPS > 0) systems.fixedTimeStep = 1f / project.physicsFPS
    }

    /** Replaces the engine's unpaced Frame rate row in place, so the row keeps its position. */
    fun installFrameRate(options: GameOptions, limiter: FrameLimiter, project: Project, settings: GameSettingsStore) {
        val option = FrameRateOption.option(limiter, Project.normalizedTargetFps(project.targetFps))
        option.apply(FrameRateOption.saved(settings.settings))
        options.register(option)
    }

    /**
     * Registers the pause menu's Display row ([FullscreenOption]) driving [switch]; not when the automation forces a
     * window (a size or a hidden window), where fullscreen cannot apply. True when it registered the row. The window
     * already starts in the saved state, so nothing is applied here.
     */
    fun installFullscreen(
        options: GameOptions,
        project: Project,
        switch: GameFullscreen,
        automation: GameAutomationConfig?,
    ): Boolean {
        if (automation?.forcesWindow == true) return false
        options.register(FullscreenOption.option(project.fullscreen, { switch.enabled }, switch::show))
        return true
    }

    /**
     * The engine shuts them down when the window closes. A launch from a Steam invite (`+connect_lobby <id>` in
     * [args]) joins that lobby once the session started.
     */
    fun startPlatform(project: Project, runtime: PlatformRuntime, args: List<String> = emptyList()): PlatformServices {
        val services = runtime.start(project.steam)
        PlatformLaunch.connectLobby(args)?.let { lobby -> Platform.session?.games?.joinLobby(lobby) }
        return services
    }

    /** An empty project value clears the override, so the graphics quality's tier value applies. */
    fun applyLod(project: Project?) {
        LodSettings.pixelErrorScale = project?.lodErrorScale?.let(GraphicsSettings::sanitizeLodScale)
        LodSettings.bias = project?.lodBias?.let(GraphicsSettings::sanitizeLodBias)
    }

    /** So the scene's foliage sidecars (`<scene>.foliage/`) load from the pack. */
    fun useScenePath(foliage: FoliageSystem, project: Project) {
        foliage.scenePath = project.defaultScene.takeIf { it.isNotBlank() }
    }

    /**
     * Starts the project's splash, then [run]s the game loop, so the splash covers the first frames; the game is held
     * until it is gone (`SpawnLoadingSystem`). The packed project carries the export's splash: a pack path or an
     * `engine:` reference, blank for none.
     * [showSplash] is `Renderer.showSplash`.
     */
    fun runWithSplash(project: Project, showSplash: (path: String, seconds: Float) -> Boolean, run: () -> Unit) {
        showSplash(project.splashPath, project.splashSeconds)
        run()
    }
}
