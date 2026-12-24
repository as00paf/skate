package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.project.Project

class SetProjectIconCommand(project: Project, iconPath: String) :
    ProjectSettingCommand<String>(project, project.iconPath, iconPath, { this.iconPath = it })

class SetProjectSplashCommand(project: Project, splashPath: String, seconds: Float) : ProjectSettingCommand<Pair<String, Float>>(
    project,
    project.splashPath to project.splashSeconds,
    splashPath to Project.normalizedSplashSeconds(seconds),
    { (path, time) -> this.splashPath = path; splashSeconds = time },
)

class SetProjectMetadataCommand(project: Project, name: String, version: String, description: String) :
    ProjectSettingCommand<Triple<String, String, String>>(
        project,
        Triple(project.name, project.version, project.description),
        Triple(name, version, description),
        { (n, v, d) -> this.name = n; this.version = v; this.description = d },
    )

class SetProjectTargetFpsCommand(project: Project, fps: Int) :
    ProjectSettingCommand<Int>(project, project.targetFps, Project.normalizedTargetFps(fps), { targetFps = it })

class SetProjectPhysicsBackendCommand(project: Project, backend: PhysicsBackend) : ProjectSettingCommand<PhysicsBackend>(
    project, project.physicsBackend, backend, { physicsBackend = it; Physics3DFactory.defaultBackend = it },
)

object TargetFpsChoices {
    val PRESETS = listOf(0, 30, 60, 120, 144)

    fun isPreset(fps: Int): Boolean = fps in PRESETS
}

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

class SetProjectDisplayModeCommand(project: Project, fullscreen: Boolean?, vsync: Boolean?) :
    ProjectSettingCommand<Pair<Boolean, Boolean>>(
        project,
        project.fullscreen to project.vsync,
        (fullscreen ?: project.fullscreen) to (vsync ?: project.vsync),
        { (full, sync) -> this.fullscreen = full; this.vsync = sync },
    )
