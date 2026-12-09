package com.pafoid.skate.game

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.ecs.systems.FoliageSystem
import com.pafoid.skate.engine.platform.PlatformRuntime
import com.pafoid.skate.engine.platform.PlatformServices
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore

/**
 * The exported game's start-up steps that shape its pause menu, kept out of [main] so the parity test (GUI-12,
 * GUI-20) runs the same code as the game.
 */
object GameStartup {

    /**
     * Sets the locale the game starts in (GUI-15, GUI-20): the player's own choice, else the startup language the
     * export took from the editor ([com.pafoid.skate.engine.ui.GameSettings.startLocale]).
     */
    fun applyLanguage(project: Project, settings: GameSettingsStore) {
        settings.update {
            it.copy(supportedLanguages = project.supportedLanguages, locale = it.startLocale(project.supportedLanguages))
        }
    }

    /**
     * The frame cap: the project's target FPS (AST-29) unless the player picked another rate in the pause menu
     * (GUI-17). Replaces the engine's unpaced Frame rate row (ECS-18) in place, so the row keeps its position.
     */
    fun installFrameRate(options: GameOptions, limiter: FrameLimiter, project: Project, settings: GameSettingsStore) {
        val option = FrameRateOption.option(limiter, Project.normalizedTargetFps(project.targetFps))
        option.apply(FrameRateOption.saved(settings.settings))
        options.register(option)
    }

    /**
     * Starts the platform services (Steam, else the no-op fallback) from the project's Steam settings for the whole
     * run (NET-13). The engine shuts them down when the window closes.
     */
    fun startPlatform(project: Project, runtime: PlatformRuntime): PlatformServices = runtime.start(project.steam)

    /**
     * Terrain and water LOD (GPL-63, REN-53): the project's error scale and level bias, clamped as the editor clamps
     * them. A value the project leaves empty (or no project) clears the override, so the graphics quality's tier value
     * applies ([LodSettings.current]).
     */
    fun applyLod(project: Project?) {
        LodSettings.pixelErrorScale = project?.lodErrorScale?.let(GraphicsSettings::sanitizeLodScale)
        LodSettings.bias = project?.lodBias?.let(GraphicsSettings::sanitizeLodBias)
    }

    /**
     * Points [foliage] at the scene the game runs, its default scene as the pack names it (ECS-44), so the scene's
     * foliage sidecars (density masks, placement caches: `<scene>.foliage/`) load from the pack. Restart keeps it:
     * the scene is the same.
     */
    fun useScenePath(foliage: FoliageSystem, project: Project) {
        foliage.scenePath = project.defaultScene.takeIf { it.isNotBlank() }
    }
}
