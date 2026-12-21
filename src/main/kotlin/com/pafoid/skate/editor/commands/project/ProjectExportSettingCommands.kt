package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.project.Project

/**
 * Sets [project]'s icon: a project image or an `engine:` reference; blank falls back to the engine icon at export (with
 * a warning).
 */
class SetProjectIconCommand(project: Project, iconPath: String) :
    ProjectSettingCommand<String>(project, project.iconPath, iconPath, { this.iconPath = it })

/**
 * Sets the exported game's splash: [splashPath] (blank = the engine splash) shown for [seconds] (0 = no splash, clamped
 * by [Project.normalizedSplashSeconds]).
 */
class SetProjectSplashCommand(project: Project, splashPath: String, seconds: Float) : ProjectSettingCommand<Pair<String, Float>>(
    project,
    project.splashPath to project.splashSeconds,
    splashPath to Project.normalizedSplashSeconds(seconds),
    { (path, time) -> this.splashPath = path; splashSeconds = time },
)

/** Sets [project]'s name, version and description together. */
class SetProjectMetadataCommand(project: Project, name: String, version: String, description: String) :
    ProjectSettingCommand<Triple<String, String, String>>(
        project,
        Triple(project.name, project.version, project.description),
        Triple(name, version, description),
        { (n, v, d) -> this.name = n; this.version = v; this.description = d },
    )

/** Sets the exported game's frame cap: 0 is uncapped, else clamped to 15..240. */
class SetProjectTargetFpsCommand(project: Project, fps: Int) :
    ProjectSettingCommand<Int>(project, project.targetFps, Project.normalizedTargetFps(fps), { targetFps = it })

class SetProjectPhysicsBackendCommand(project: Project, backend: PhysicsBackend) : ProjectSettingCommand<PhysicsBackend>(
    project, project.physicsBackend, backend, { physicsBackend = it; Physics3DFactory.defaultBackend = it },
)

object TargetFpsChoices {
    val PRESETS = listOf(0, 30, 60, 120, 144)

    fun isPreset(fps: Int): Boolean = fps in PRESETS
}

/**
 * Sets the languages the exported game offers and the one it starts in ([startup] must be one of [languages], which
 * must not be empty).
 */
class SetProjectLanguagesCommand(private val project: Project, private val languages: List<String>, private val startup: String) : Command {
    init {
        require(languages.isNotEmpty()) { "at least one language is required" }
        require(startup in languages) { "the startup language must be one of $languages" }
    }

    private val beforeLanguages = project.supportedLanguages
    private val beforeStartup = project.startupLanguage

    val isNoOp: Boolean get() = beforeLanguages == languages && beforeStartup == startup

    override fun execute() { project.supportedLanguages = languages; project.startupLanguage = startup }
    override fun undo() { project.supportedLanguages = beforeLanguages; project.startupLanguage = beforeStartup }
    override fun getDisplayName(): String = "Set Game Languages"
    override fun getTargetName(): String = project.name
}

/** Sets whether the exported game opens fullscreen and whether it waits for vsync; a null keeps the current value. */
class SetProjectDisplayModeCommand(project: Project, fullscreen: Boolean?, vsync: Boolean?) :
    ProjectSettingCommand<Pair<Boolean, Boolean>>(
        project,
        project.fullscreen to project.vsync,
        (fullscreen ?: project.fullscreen) to (vsync ?: project.vsync),
        { (full, sync) -> this.fullscreen = full; this.vsync = sync },
    )
