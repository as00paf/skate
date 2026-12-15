package com.pafoid.skate.editor.commands.project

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
