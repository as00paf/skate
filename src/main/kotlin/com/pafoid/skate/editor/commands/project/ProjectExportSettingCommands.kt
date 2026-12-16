package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend

/**
 * Sets [project]'s icon: a project image or an `engine:` reference; blank falls back to the engine icon at export (with
 * a warning).
 */
class SetProjectIconCommand(private val project: Project, private val iconPath: String) : Command {
    private val before = project.iconPath

    val isNoOp: Boolean get() = before == iconPath

    override fun execute() { project.iconPath = iconPath }
    override fun undo() { project.iconPath = before }
    override fun getDisplayName(): String = "Set Project Icon"
    override fun getTargetName(): String = project.name
}

/**
 * Sets the exported game's splash: [splashPath] (blank = the engine splash) shown for [seconds] (0 = no splash, clamped
 * by [Project.normalizedSplashSeconds]).
 */
class SetProjectSplashCommand(private val project: Project, private val splashPath: String, seconds: Float) : Command {
    private val seconds = Project.normalizedSplashSeconds(seconds)
    private val beforePath = project.splashPath
    private val beforeSeconds = project.splashSeconds

    val isNoOp: Boolean get() = beforePath == splashPath && beforeSeconds == seconds

    override fun execute() { project.splashPath = splashPath; project.splashSeconds = seconds }
    override fun undo() { project.splashPath = beforePath; project.splashSeconds = beforeSeconds }
    override fun getDisplayName(): String = "Set Splash Screen"
    override fun getTargetName(): String = project.name
}

/** Sets the exported game's frame cap: 0 is uncapped, else clamped to 15..240. */
class SetProjectTargetFpsCommand(private val project: Project, fps: Int) : Command {
    private val fps = Project.normalizedTargetFps(fps)
    private val before = project.targetFps

    val isNoOp: Boolean get() = before == fps

    override fun execute() { project.targetFps = fps }
    override fun undo() { project.targetFps = before }
    override fun getDisplayName(): String = "Set Target FPS"
    override fun getTargetName(): String = project.name
}

class SetProjectPhysicsBackendCommand(private val project: Project, private val backend: PhysicsBackend) : Command {
    private val before = project.physicsBackend

    val isNoOp: Boolean get() = before == backend

    override fun execute() { apply(backend) }
    override fun undo() { apply(before) }

    private fun apply(value: PhysicsBackend) {
        project.physicsBackend = value
        Physics3DFactory.defaultBackend = value
    }
    override fun getDisplayName(): String = "Set Physics Backend"
    override fun getTargetName(): String = project.name
}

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
