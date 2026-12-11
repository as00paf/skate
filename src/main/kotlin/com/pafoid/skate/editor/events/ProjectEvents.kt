package com.pafoid.skate.editor.events

import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.settings.ShadowQuality
import com.pafoid.skate.engine.settings.TextureQuality
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.platform.SteamSettings

sealed class ProjectEvent(eventName: String) : Event(eventName) {
    data class Opened(val project: Project) : ProjectEvent("editor.project_opened")
    /** Published (synchronously) before a project's scenes are saved and closed: Play stops here (EDT-45). */
    data class Closing(val project: Project) : ProjectEvent("editor.project_closing")
    data class Closed(val project: Project) : ProjectEvent("editor.project_closed")
    data class Created(val project: Project) : ProjectEvent("editor.project_created")
    data class Saved(val project: Project) : ProjectEvent("editor.project_saved")
    object OpenProjectFileRequested : ProjectEvent("project.action.open_project_file_requested")
    data class OpenProjectRequested(val projectPath: String) :
        ProjectEvent("project.action.open_project_requested")

    data class OpenProjectSucceeded(val projectPath: String?) : ProjectEvent("project.action.open_project_succeeded")
    data class OpenProjectFailed(val projectPath: String?, val reason: String) :
        ProjectEvent("project.action.open_project_failed")
    /** The wizard's request: [settings] are the template and the project settings of EDT-59 (creation-time ones are never stored). */
    data class CreateProjectRequested(
        val name: String,
        val folderPath: String,
        val settings: NewProjectSettings = NewProjectSettings(),
) : ProjectEvent("project.action.create_project_requested")

    /** Change the open project's graphics backend (EDT-43), as an undoable command. */
    data class SetGraphicsBackendRequested(val backend: GraphicsBackend) : ProjectEvent("project.action.set_graphics_backend")

    /** Change the open project's random seed (ECS-14), as an undoable command. */
    data class SetRandomSeedRequested(val seed: Long) : ProjectEvent("project.action.set_random_seed")
    /** Project Settings (EDT-57): the scene the project opens with, as an undoable command. */
    data class SetDefaultSceneRequested(val scenePath: String) : ProjectEvent("project.action.set_default_scene")
    /** Project Settings (EDT-57): physics steps per second, as an undoable command applied to the engine. */
    data class SetPhysicsRateRequested(val stepsPerSecond: Int) : ProjectEvent("project.action.set_physics_rate")
    /** Project Settings (PHY-40): constraint solver iterations per physics step, as an undoable command. */
    data class SetPhysicsSolverIterationsRequested(val iterations: Int) :
        ProjectEvent("project.action.set_physics_solver_iterations")
    /** Project Settings (PHY-30): the collision layer names and matrix, as an undoable command. */
    data class SetCollisionLayersRequested(val table: CollisionLayerTable) :
        ProjectEvent("project.action.set_collision_layers")
    /** Project Settings (NET-08): the networking tunables, as an undoable command. */
    data class SetNetConfigRequested(val config: NetConfig) : ProjectEvent("project.action.set_net_config")
    data class SetSteamSettingsRequested(val settings: SteamSettings) : ProjectEvent("project.action.set_steam_settings")
    /** Project Settings (EDT-57): the language the game starts in, as an undoable command. */
    data class SetGameLanguageRequested(val locale: String) : ProjectEvent("project.action.set_game_language")
    /** Change the open project's overall graphics quality preset (REN-30). */
    data class SetGraphicsQualityRequested(val quality: GraphicsQuality) : ProjectEvent("project.action.set_graphics_quality")
    /** Change the open project's MSAA sample count (REN-30). */
    data class SetMsaaSamplesRequested(val samples: Int) : ProjectEvent("project.action.set_msaa_samples")
    /** Change the open project's texture quality (REN-30). */
    data class SetTextureQualityRequested(val quality: TextureQuality) : ProjectEvent("project.action.set_texture_quality")
    /** Change the open project's shadow quality (REN-30). */
    data class SetShadowQualityRequested(val quality: ShadowQuality) : ProjectEvent("project.action.set_shadow_quality")

    /** REN-53: the project's terrain and water LOD overrides; null follows the graphics quality. */
    data class SetLodRequested(val errorScale: Float?, val bias: Int?) : ProjectEvent("project.action.set_lod")
    /** Change the open project's fullscreen setting (GUI-15). */
    data class SetFullscreenRequested(val enabled: Boolean) : ProjectEvent("project.action.set_fullscreen")
    /** Change the open project's VSync setting (GUI-15). */
    data class SetVsyncRequested(val enabled: Boolean) : ProjectEvent("project.action.set_vsync")

    /** Export dialog, Game section (EDT-91, AST-29); each becomes an undoable command. */
    data class SetProjectIconRequested(val iconPath: String) : ProjectEvent("project.action.set_icon")
    data class SetProjectSplashRequested(val splashPath: String, val seconds: Float) : ProjectEvent("project.action.set_splash")
    data class SetProjectTargetFpsRequested(val fps: Int) : ProjectEvent("project.action.set_target_fps")
    data class SetProjectPhysicsBackendRequested(val backend: PhysicsBackend) :
        ProjectEvent("project.action.set_physics_backend")
    data class CreateProjectSucceeded(val name: String, val folderPath: String) : ProjectEvent("project.action.create_project_succeeded")
    data class CreateProjectFailed(val name: String, val folderPath: String, val reason: String) : ProjectEvent("project.action.create_project_failed")
    /** Create a file or folder at [path]; a new file starts with [content] when given (EDT-80: shader template). */
    data class CreateFileRequested(val path: String, val isDirectory: Boolean, val content: String? = null) : ProjectEvent("project.action.create_file_requested")
    data class RenameFileRequested(val path: String, val newName: String) : ProjectEvent("project.action.rename_file_requested")
    data class MoveFileRequested(val path: String, val targetDir: String) : ProjectEvent("project.action.move_file_requested")
    data class DeleteFileRequested(val path: String) : ProjectEvent("project.action.delete_file_requested")
    object CloseProjectRequested : ProjectEvent("project.action.close_project_requested")
    object SaveRequested : ProjectEvent("project.action.save_project_requested")
    object SaveAsRequested : ProjectEvent("project.action.save_project_as_requested")
    object LoadLastProjectRequested : ProjectEvent("project.action.load_last_project_requested")
    /** The last project's load behind the loading screen ended (EDT-171); [opened] is false when there was none or it failed. */
    data class LoadLastProjectFinished(val opened: Boolean) : ProjectEvent("project.action.load_last_project_finished")

    /** Saves the project, then exports it in the background with [options] (EDT-09 export wizard). */
    data class ExportRequested(val options: ExportOptions = ExportOptions()) : ProjectEvent("project.action.export_project_requested")
    /** Published on the main thread for every export step while an export runs. */
    data class ExportProgressed(val progress: ExportProgress) : ProjectEvent("project.action.export_progressed")
    /** Published on the main thread when an export ends, successful or not. */
    data class ExportFinished(val result: ExportResult) : ProjectEvent("project.action.export_finished")
}
