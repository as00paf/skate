package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.PhysicsRates
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.GameSettings
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import java.io.File

class RunProject(
    private val engine: Engine,
    project: Project,
    private val quality: CaptureQuality = CaptureQuality.MEDIUM,
) : AutoCloseable {
    private val projects = ProjectManager(engine)

    private val file = project.getProjectFile()
    private val scenes = project.scenesPath
    private val graphics = quality.graphics(project)

    var project: Project = project
        private set

    val savesDir: File?

    private val settingsKeptAcrossRuns: GameSettingsStore

    init {
        graphics.applyToEngine()
        if (!projects.openProjectFile(file, projects.prepareProject(project))) {
            throw OpFailure(projects.lastError ?: "Could not open ${file.path} to run it")
        }
        savesDir = RunSaves.redirect(engine, project.name)
        val runFile = gameSettingsFileIn(savesDir ?: project.getProjectDirectory())
        settingsKeptAcrossRuns = GameSettingsStore(runFile, engine.logger)
        settingsKeptAcrossRuns.savesHeld = true
        settingsKeptAcrossRuns.update { GameSettings(locale = engine.gameStrings.locale) }
        applyRunSettings(project)
        engine.gameLocale.attach(settingsKeptAcrossRuns)
    }

    private var lastPlay: EnginePlayWorld? = null

    fun playWorld(loaded: Scene, otherScenes: List<ScenePlaySnapshot>): EnginePlayWorld {
        lastPlay?.restoreScenes()
        otherScenes.forEach(::update)
        return EnginePlayWorld(engine, loaded).also { lastPlay = it }
    }

    private fun update(current: ScenePlaySnapshot) {
        val manager = engine.sceneManager
        val open = manager.openScenes.firstOrNull { it.sourceFile == current.sourceFile } ?: return
        if (current.hasSameData(ScenePlaySnapshot.capture(open, engine.serializer))) return
        current.restore(manager, engine.serializer, open)
    }

    fun canPlay(project: Project, quality: CaptureQuality = this.quality) =
        project.getProjectFile() == file && project.scenesPath == scenes && quality.graphics(project) == graphics

    fun use(project: Project) {
        this.project = project
        graphics.applyToEngine()
        projects.useSettings(project)
        savesDir?.let { engine.openGameSaves(project.name, it) }
        applyRunSettings(project)
    }

    private fun applyRunSettings(project: Project) {
        engine.random.reseed(resolveSeed(project.randomSeed))
        engine.systemManager.fixedTimeStep = PhysicsRates.fixedStep(project.physicsFPS)
        engine.audioEngine.applyConfig(project.gameplaySettings.audio.toConfig())
        hideProjectRows(project)
    }

    private fun hideProjectRows(project: Project) {
        val projectFile = gameSettingsFileIn(project.getProjectDirectory())
        val projectSettings = GameSettingsStore(projectFile, engine.logger).settings
        settingsKeptAcrossRuns.update { it.withHiddenRowsOf(projectSettings) }
    }

    override fun close() = RunSaves.delete(savesDir)
}

internal fun Project.copyForRun(serializer: Serializer): Project {
    val copy = ProjectFileReader.decode(serializer, serializer.encodeFile(FileKind.PROJECT, this), getProjectFile())
    copy.scenesPath = copy.scenesPath.filter { File(it).isFile }
    return copy
}
