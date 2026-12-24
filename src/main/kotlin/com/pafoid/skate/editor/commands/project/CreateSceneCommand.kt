package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsSceneData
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
) : Command, KeepsSceneData {

    private var createdScene: Scene? = null
    private var previousScene: Scene? = null
    private var listBefore: ProjectSceneList.State? = null

    val sceneFile: File get() = File(sceneDir, "$name.scene")

    val scene: Scene? get() = createdScene

    override fun execute() {
        previousScene = sceneManager.currentScene
        val scene = sceneManager.createNewScene(name, sceneDir)
        createdScene = scene
        project?.let {
            listBefore = ProjectSceneList.State.of(it)
            ProjectSceneList.add(it, sceneFile)
        }
        eventSystem.publish(SceneAction.Created(scene))
    }

    override fun undo() {
        val scene = createdScene ?: return
        sceneManager.closeScene(scene)
        sceneFile.delete()
        project?.let { listBefore?.restore(it) }
        createdScene = null
        previousScene?.takeIf { it in sceneManager.openScenes }?.let { sceneManager.switchScene(it) }
    }

    override fun getDisplayName(): String = "Create Scene"
    override fun getTargetName(): String? = name
}
