package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.project.AndroidFormat
import com.pafoid.skate.editor.project.KeystorePasswords
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.settings.ShadowQuality
import com.pafoid.skate.engine.settings.TextureQuality
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.templates.NewProjectSettings
import java.io.File

sealed class ProjectEvent(eventName: String) : Event(eventName) {
    data class Opened(val project: Project) : ProjectEvent("editor.project_opened")

    /** Published (synchronously) before a project's scenes are saved and closed: Play stops here. */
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

    /** The wizard's request: [settings] are the template and the project settings (creation-time ones are never stored). */
    data class CreateProjectRequested(
        val name: String,
        val folderPath: String,
        val settings: NewProjectSettings = NewProjectSettings(),
) : ProjectEvent("project.action.create_project_requested")

    data class SetGraphicsBackendRequested(val backend: GraphicsBackend) : ProjectEvent("project.action.set_graphics_backend")

    data class SetRandomSeedRequested(val seed: Long) : ProjectEvent("project.action.set_random_seed")
    data class SetDefaultSceneRequested(val scenePath: String) : ProjectEvent("project.action.set_default_scene")
    data class SetPhysicsRateRequested(val stepsPerSecond: Int) : ProjectEvent("project.action.set_physics_rate")
    data class SetPhysicsSolverIterationsRequested(val iterations: Int) :
        ProjectEvent("project.action.set_physics_solver_iterations")
    data class SetCollisionLayersRequested(val table: CollisionLayerTable) :
        ProjectEvent("project.action.set_collision_layers")
    data class SetNetConfigRequested(val config: NetConfig) : ProjectEvent("project.action.set_net_config")
    data class SetSteamSettingsRequested(val settings: SteamSettings) : ProjectEvent("project.action.set_steam_settings")
    data class SetOnlineSettingsRequested(val settings: OnlineSettings) :
        ProjectEvent("project.action.set_online_settings")
    data class SetAndroidSettingsRequested(val settings: AndroidSettings) : ProjectEvent("project.action.set_android_settings")
    data class SetGameLanguageRequested(val locale: String) : ProjectEvent("project.action.set_game_language")

    /** Shows or hides a built-in pause menu row ([com.pafoid.skate.engine.ui.PauseMenu.HIDEABLE_ENTRIES]). */
    data class SetPauseMenuEntryShownRequested(val entry: String, val shown: Boolean) :
        ProjectEvent("project.action.set_pause_menu_entry_shown")

    /** Shows or hides a game option row of the pause menu ([com.pafoid.skate.engine.ui.GameSettings.hiddenOptions]). */
    data class SetPauseMenuOptionShownRequested(val option: String, val shown: Boolean) :
        ProjectEvent("project.action.set_pause_menu_option_shown")
    data class SetGraphicsQualityRequested(val quality: GraphicsQuality) : ProjectEvent("project.action.set_graphics_quality")
    data class SetMsaaSamplesRequested(val samples: Int) : ProjectEvent("project.action.set_msaa_samples")
    data class SetTextureQualityRequested(val quality: TextureQuality) : ProjectEvent("project.action.set_texture_quality")
    data class SetShadowQualityRequested(val quality: ShadowQuality) : ProjectEvent("project.action.set_shadow_quality")

    /** The project's terrain and water LOD overrides; null follows the graphics quality. */
    data class SetLodRequested(val errorScale: Float?, val bias: Int?) : ProjectEvent("project.action.set_lod")
    data class SetFullscreenRequested(val enabled: Boolean) : ProjectEvent("project.action.set_fullscreen")
    data class SetVsyncRequested(val enabled: Boolean) : ProjectEvent("project.action.set_vsync")

    data class SetProjectIconRequested(val iconPath: String) : ProjectEvent("project.action.set_icon")
    data class SetProjectSplashRequested(val splashPath: String, val seconds: Float) : ProjectEvent("project.action.set_splash")
    data class SetProjectMetadataRequested(val name: String, val version: String, val description: String) :
        ProjectEvent("project.action.set_metadata")
    data class SetProjectTargetFpsRequested(val fps: Int) : ProjectEvent("project.action.set_target_fps")
    data class SetProjectPhysicsBackendRequested(val backend: PhysicsBackend) :
        ProjectEvent("project.action.set_physics_backend")
    data class CreateProjectSucceeded(val name: String, val folderPath: String) : ProjectEvent("project.action.create_project_succeeded")
    data class CreateProjectFailed(val name: String, val folderPath: String, val reason: String) : ProjectEvent("project.action.create_project_failed")
    data class CreateFileRequested(val path: String, val isDirectory: Boolean, val content: String? = null) : ProjectEvent("project.action.create_file_requested")
    data class RenameFileRequested(val path: String, val newName: String) : ProjectEvent("project.action.rename_file_requested")
    data class MoveFileRequested(val path: String, val targetDir: String) : ProjectEvent("project.action.move_file_requested")
    data class DeleteFileRequested(val path: String) : ProjectEvent("project.action.delete_file_requested")
    object CloseProjectRequested : ProjectEvent("project.action.close_project_requested")
    object SaveRequested : ProjectEvent("project.action.save_project_requested")
    object SaveAsRequested : ProjectEvent("project.action.save_project_as_requested")

    /** File > Update AI files: runs project.updateAiFiles on the open project. */
    object UpdateAiFilesRequested : ProjectEvent("project.action.update_ai_files_requested")
    object LoadLastProjectRequested : ProjectEvent("project.action.load_last_project_requested")

    /** Start-up with --project (EditorLaunch): opens [file] like the last project; answered by [LoadLastProjectFinished]. */
    data class LaunchProjectRequested(val file: File) : ProjectEvent("project.action.launch_project_requested")
    data class LoadLastProjectFinished(val opened: Boolean) : ProjectEvent("project.action.load_last_project_finished")

    /** [keystorePasswords]: typed in the Export window for a project keystore; null reads the environment. */
    data class ExportRequested(
        val options: ExportOptions = ExportOptions(),
        val keystorePasswords: KeystorePasswords? = null,
        val androidFormat: AndroidFormat = AndroidFormat.APK,
    ) : ProjectEvent("project.action.export_project_requested")

    /** Published on the main thread for every export step while an export runs. */
    data class ExportProgressed(val progress: ExportProgress) : ProjectEvent("project.action.export_progressed")
    data class ExportFinished(val result: ExportResult) : ProjectEvent("project.action.export_finished")
    data class InstallAndroidRequested(val apk: File) : ProjectEvent("project.action.install_android_requested")

    /** [message]: adb's output, or why the install failed. */
    data class InstallAndroidFinished(val success: Boolean, val message: String) : ProjectEvent("project.action.install_android_finished")
}
