package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.PhysicsRates
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.project.Project
import java.io.File

class RunProject(private val engine: Engine, project: Project) : AutoCloseable {
    private val projects = ProjectManager(engine)

    private val file = project.getProjectFile()
    private val scenes = project.scenesPath

    var project: Project = project
        private set

    val savesDir: File?

    init {
        if (!projects.openProjectFile(file, projects.prepareProject(project))) {
            throw OpFailure(projects.lastError ?: "Could not open ${file.path} to run it")
        }
        savesDir = RunSaves.redirect(engine, project.name)
        applyRunSettings(project)
    }

    fun canPlay(project: Project) = project.getProjectFile() == file && project.scenesPath == scenes

    fun use(project: Project) {
        this.project = project
        projects.useSettings(project)
        savesDir?.let { engine.openGameSaves(project.name, it) }
        applyRunSettings(project)
    }

    private fun applyRunSettings(project: Project) {
        engine.random.reseed(resolveSeed(project.randomSeed))
        engine.systemManager.fixedTimeStep = PhysicsRates.fixedStep(project.physicsFPS)
        engine.audioEngine.applyConfig(project.gameplaySettings.audio.toConfig())
    }

    override fun close() = RunSaves.delete(savesDir)
}

internal fun Project.copyForRun(serializer: Serializer): Project {
    val copy = ProjectFileReader.decode(serializer, serializer.encodeFile(FileKind.PROJECT, this), getProjectFile())
    copy.scenesPath = copy.scenesPath.filter { File(it).isFile }
    return copy
}
