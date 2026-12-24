package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.editor.commands.KeepsSceneData
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.project.Project
import java.io.File

class CreateSceneCommand(
    private val name: String,
    private val sceneDir: String,
    private val eventSystem: EventSystem,
    private val sceneManager: SceneManager,
    private val project: Project? = null,
) : KeepsSceneData, ReportsFailure, KeepsChangedFiles {
    override val errorTitleKey = "error.create_scene.title"
    private var failure: String? = null
    private var edits: FileEdits? = null

    override val keptFiles: List<File> get() = edits?.keptFiles.orEmpty()

    private var createdScene: Scene? = null
    private var previousScene: Scene? = null
    private var listBefore: ProjectSceneList.State? = null

    val sceneFile: File get() = File(sceneDir, "$name.scene")

    val scene: Scene? get() = createdScene

    override fun execute() {
        if (edits?.isStillKept == true) return
        previousScene = sceneManager.currentScene
        failure = null
        val scene = sceneManager.createNewScene(name, sceneDir)
        if (scene == null) {
            failure = "Scene file ${sceneFile.path} already exists"
            return
        }
        createdScene = scene
        edits = FileEdits.created(sceneFile)
        project?.let {
            listBefore = ProjectSceneList.State.of(it)
            ProjectSceneList.add(it, sceneFile)
        }
        eventSystem.publish(SceneAction.Created(scene))
    }

    override fun undo() {
        val scene = createdScene ?: return
        if (edits?.undo() != true) return
        sceneManager.closeScene(scene)
        project?.let { listBefore?.restore(it) }
        createdScene = null
        previousScene?.takeIf { it in sceneManager.openScenes }?.let { sceneManager.switchScene(it) }
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure

    override fun getDisplayName(): String = "Create Scene"
    override fun getTargetName(): String? = name
}
