package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetSettings
import com.pafoid.skate.engine.platform.PlatformSettings
import com.pafoid.skate.engine.platform.SteamSettings

class SetDefaultSceneCommand(private val project: Project, private val scenePath: String) : Command {
    private val before = project.defaultScene

    val isNoOp: Boolean get() = before == scenePath

    override fun execute() {
        project.defaultScene = scenePath
    }

    override fun undo() {
        project.defaultScene = before
    }

    override fun getDisplayName(): String = "Set Default Scene"
    override fun getTargetName(): String = project.name
}

/**
 * Sets [project]'s physics rate in steps per second and applies it through [apply] (the engine's fixed step); undo
 * restores and re-applies the previous rate.
 */
class SetPhysicsRateCommand(
    private val project: Project,
    private val stepsPerSecond: Int,
    private val apply: (Int) -> Unit,
) : Command {
    private val before = project.physicsFPS

    val isNoOp: Boolean get() = before == stepsPerSecond

    override fun execute() {
        project.physicsFPS = stepsPerSecond
        apply(stepsPerSecond)
    }

    override fun undo() {
        project.physicsFPS = before
        apply(before)
    }

    override fun getDisplayName(): String = "Set Physics Rate"
    override fun getTargetName(): String = project.name
}

/**
 * Sets [project]'s solver iterations, clamped to the factory's range, and applies them to
 * [Physics3DFactory.solverIterations], which the running world picks up on its next frame.
 */
class SetPhysicsSolverIterationsCommand(private val project: Project, iterations: Int) : Command {
    private val before = project.physicsSolverIterations
    private val after = SolverIterations.clamp(iterations)

    val isNoOp: Boolean get() = before == after

    override fun execute() = apply(after)

    override fun undo() = apply(before)

    private fun apply(value: Int) {
        project.physicsSolverIterations = value
        Physics3DFactory.solverIterations = value
    }

    override fun getDisplayName(): String = "Set Physics Solver Iterations"
    override fun getTargetName(): String = project.name
}

/**
 * Sets [project]'s collision layer names and matrix and applies them to [Physics3DFactory.collisionLayers], which the
 * running world re-applies to every body on its next frame.
 */
class SetCollisionLayersCommand(private val project: Project, private val after: CollisionLayerTable) : Command {
    private val before = project.collisionLayers

    val isNoOp: Boolean get() = before == after

    override fun execute() = apply(after)

    override fun undo() = apply(before)

    private fun apply(value: CollisionLayerTable) {
        project.collisionLayers = value
        Physics3DFactory.collisionLayers = value
    }

    override fun getDisplayName(): String = "Set Collision Layers"
    override fun getTargetName(): String = project.name
}

/**
 * Sets [project]'s networking tunables and applies them to [NetSettings], which sessions started afterwards use (the
 * loopback demo restarts on the change).
 */
class SetNetConfigCommand(private val project: Project, private val after: NetConfig) : Command {
    private val before = project.network

    val isNoOp: Boolean get() = before == after

    override fun execute() = apply(after)

    override fun undo() = apply(before)

    private fun apply(value: NetConfig) {
        project.network = value
        NetSettings.config = value
    }

    override fun getDisplayName(): String = "Set Network Settings"
    override fun getTargetName(): String = project.name
}

class SetSteamSettingsCommand(private val project: Project, private val after: SteamSettings) : Command {
    private val before = project.steam

    val isNoOp: Boolean get() = before == after

    override fun execute() = apply(after)

    override fun undo() = apply(before)

    private fun apply(value: SteamSettings) {
        project.steam = value
        PlatformSettings.steam = value
    }

    override fun getDisplayName(): String = "Set Steam Settings"
    override fun getTargetName(): String = project.name
}

class SetAndroidSettingsCommand(private val project: Project, private val after: AndroidSettings) : Command {
    private val before = project.android

    val isNoOp: Boolean get() = before == after

    override fun execute() {
        project.android = after
    }

    override fun undo() {
        project.android = before
    }

    override fun getDisplayName(): String = "Set Android Settings"
    override fun getTargetName(): String = project.name
}

/**
 * Sets the language the game starts in: [set] writes it to the project's `game.settings.json` and switches the
 * in-viewport game text.
 */
class SetGameLanguageCommand(
    private val projectName: String,
    private val before: String,
    private val locale: String,
    private val set: (String) -> Unit,
) : Command {
    val isNoOp: Boolean get() = before == locale

    override fun execute() = set(locale)

    override fun undo() = set(before)

    override fun getDisplayName(): String = "Set Game Language"
    override fun getTargetName(): String = projectName
}

object PhysicsRates {
    val CHOICES = listOf(30, 50, 60, 90, 120, 144, 240)

    /** The engine's fixed step for [stepsPerSecond]; anything below 1 falls back to 60 Hz. */
    fun fixedStep(stepsPerSecond: Int): Float = 1f / (if (stepsPerSecond >= 1) stepsPerSecond else 60)
}
