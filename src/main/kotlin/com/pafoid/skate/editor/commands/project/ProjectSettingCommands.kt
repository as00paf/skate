package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetSettings
import com.pafoid.skate.engine.net.online.OnlineConfig
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.platform.PlatformSettings
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.project.DisplaySettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu

/** Sets one of [project]'s settings; [write] also applies it where the engine reads it (on undo too). */
open class ProjectSettingCommand<T>(project: Project, before: T, after: T, write: Project.(T) -> Unit) :
    SetValueCommand<T>(before, after, { project.name }, { project.write(it) })

class SetDefaultSceneCommand(project: Project, scenePath: String) :
    ProjectSettingCommand<String>(project, project.defaultScene, scenePath, { defaultScene = it })

/** Sets [project]'s scene list and default scene together, as [ProjectSceneList] computed them. */
class SetProjectScenesCommand(project: Project, after: ProjectSceneList.State) :
    ProjectSettingCommand<ProjectSceneList.State>(
        project, ProjectSceneList.State.of(project), after, { it.restore(this) },
    )

/**
 * Sets [project]'s physics rate in steps per second and applies it through [apply] (the engine's fixed step); undo
 * restores and re-applies the previous rate.
 */
class SetPhysicsRateCommand(project: Project, stepsPerSecond: Int, apply: (Int) -> Unit) :
    ProjectSettingCommand<Int>(project, project.physicsFPS, stepsPerSecond, { physicsFPS = it; apply(it) })

/**
 * Sets [project]'s solver iterations, clamped to the factory's range, and applies them to
 * [Physics3DFactory.solverIterations], which the running world picks up on its next frame.
 */
class SetPhysicsSolverIterationsCommand(project: Project, iterations: Int) : ProjectSettingCommand<Int>(
    project, project.physicsSolverIterations, SolverIterations.clamp(iterations),
    { physicsSolverIterations = it; Physics3DFactory.solverIterations = it },
)

/**
 * Sets [project]'s collision layer names and matrix and applies them to [Physics3DFactory.collisionLayers], which the
 * running world re-applies to every body on its next frame.
 */
class SetCollisionLayersCommand(project: Project, after: CollisionLayerTable) : ProjectSettingCommand<CollisionLayerTable>(
    project, project.collisionLayers, after, { collisionLayers = it; Physics3DFactory.collisionLayers = it },
)

/**
 * Sets [project]'s networking tunables and applies them to [NetSettings], which sessions started afterwards use (the
 * loopback demo restarts on the change).
 */
class SetNetConfigCommand(project: Project, after: NetConfig) :
    ProjectSettingCommand<NetConfig>(project, project.network, after, { network = it; NetSettings.config = it })

class SetSteamSettingsCommand(project: Project, after: SteamSettings) :
    ProjectSettingCommand<SteamSettings>(project, project.steam, after, { steam = it; PlatformSettings.steam = it })

/** Sets [project]'s Online settings (service URL, game id, boards) and applies them to [OnlineConfig]. */
class SetOnlineSettingsCommand(project: Project, after: OnlineSettings) :
    ProjectSettingCommand<OnlineSettings>(project, project.online, after, { online = it; OnlineConfig.settings = it })

class SetAndroidSettingsCommand(project: Project, after: AndroidSettings) :
    ProjectSettingCommand<AndroidSettings>(project, project.android, after, { android = it })

/** Sets how the exported game fills its window: adaptive, or a FIXED letterboxed aspect with its bar colour. */
class SetDisplaySettingsCommand(project: Project, after: DisplaySettings) :
    ProjectSettingCommand<DisplaySettings>(project, project.display, after, { display = it })

class SetReplayOptionsCommand(project: Project, after: ReplayOptions, apply: (ReplayOptions) -> Unit = {}) :
    ProjectSettingCommand<ReplayOptions>(project, project.replay, after.normalized(), { replay = it; apply(it) })

class SetIncludeVideoExportCommand(project: Project, include: Boolean) :
    ProjectSettingCommand<Boolean>(project, project.includeVideoExport, include, { includeVideoExport = it })

/** Sets [project]'s random seed and hands it to [apply] (the running game's generators). */
class SetRandomSeedCommand(project: Project, seed: Long, apply: (Long) -> Unit = {}) :
    ProjectSettingCommand<Long>(project, project.randomSeed, seed, { randomSeed = it; apply(it) })

/**
 * Sets the language the game starts in: [set] writes it to the project's `game.settings.json` and switches the
 * in-viewport game text.
 */
class SetGameLanguageCommand(projectName: String, before: String, locale: String, set: (String) -> Unit) :
    SetValueCommand<String>(before, locale, { projectName }, set)

/**
 * Shows or hides one built-in pause menu row ([PauseMenu.HIDEABLE_ENTRIES]) by editing the project's
 * `game.settings.json` ([com.pafoid.skate.engine.ui.GameSettings.hiddenEntries]); editor Play and the export read it.
 */
class SetPauseMenuEntryShownCommand(store: GameSettingsStore, private val entry: String, shown: Boolean) :
    SetValueCommand<Set<String>>(
        store.settings.hiddenEntries,
        store.settings.hiddenEntries.let { if (shown) it - entry else it + entry },
        { entry },
        { hidden -> store.update { it.copy(hiddenEntries = hidden) } },
    ) {
    override val isNoOp: Boolean get() = entry !in PauseMenu.HIDEABLE_ENTRIES || before == after
}

/**
 * Shows or hides one game option row of the pause menu (a [com.pafoid.skate.engine.ui.GameOption] id such as
 * `engine.frameRate`) by editing the project's `game.settings.json`
 * ([com.pafoid.skate.engine.ui.GameSettings.hiddenOptions]); editor Play and the export read it.
 */
class SetPauseMenuOptionShownCommand(store: GameSettingsStore, private val optionId: String, shown: Boolean) :
    SetValueCommand<Set<String>>(
        store.settings.hiddenOptions,
        store.settings.withOptionShown(optionId, shown).hiddenOptions,
        { optionId },
        { hidden -> store.update { it.copy(hiddenOptions = hidden) } },
    ) {
    override val isNoOp: Boolean get() = optionId.isBlank() || before == after
}

object PhysicsRates {
    val CHOICES = listOf(30, 50, 60, 90, 120, 144, 240)

    /** The engine's fixed step for [stepsPerSecond]; anything below 1 falls back to 60 Hz. */
    fun fixedStep(stepsPerSecond: Int): Float = 1f / (if (stepsPerSecond >= 1) stepsPerSecond else 60)
}
