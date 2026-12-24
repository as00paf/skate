package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.events.SceneAction
import java.io.File

class CreateSceneCommand(
    private val name: String,
    private val sceneDir: String,
    private val eventSystem: EventSystem,
    private val sceneManager: SceneManager,
    private val projects: ProjectManager,
) : ExecuteOnlyCommand, ReportsFailure {
    override val errorTitleKey = "error.create_scene.title"
    private var failure: String? = null

    private var createdScene: Scene? = null

    val sceneFile: File get() = File(sceneDir, "$name.scene")

    val scene: Scene? get() = createdScene

    override fun execute() {
        failure = null
        val scene = sceneManager.createNewScene(name, sceneDir)
        if (scene == null) {
            failure = "Scene file ${sceneFile.path} already exists"
            return
        }
        createdScene = scene
        projects.changeSceneList { ProjectSceneList.add(it, sceneFile) }
        eventSystem.publish(SceneAction.Created(scene))
    }

    override fun undo() = Unit

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure

    override fun getDisplayName(): String = "Create Scene"
    override fun getTargetName(): String? = name
}
