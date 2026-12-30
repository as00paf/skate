package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.SaveProjectCommand
import com.pafoid.skate.editor.commands.project.SaveSceneCommand
import com.pafoid.skate.engine.ecs.Scene

object SaveOps {
    data class SceneTarget(val name: String, val scene: Scene? = null)

    val saveScene = object : Operation<SceneTarget>(
        "scene.save", "Writes one open scene (or prefab) to its file", OpKind.FILE,
        listOf(OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")),
    ) {
        override fun parse(args: OpArgs) = SceneTarget(args.string("scene"))
        override fun run(session: EditorSession, args: SceneTarget): OpResult {
            val scene = args.scene ?: session.scene(args.name)
            session.disk.writeScene(scene) {
                session.execute(SaveSceneCommand(scene, session.projects, session.engine.sceneManager))
                session.finishHeadlessWrites(listOf(scene))
            }
            return OpResult.Ok()
        }
    }

    val saveProject = object : Operation<Unit>(
        "project.save", "Writes the project file (settings, scene list); scenes are saved with scene.save", OpKind.FILE,
    ) {
        override fun parse(args: OpArgs) = Unit
        override fun run(session: EditorSession, args: Unit): OpResult {
            session.disk.writeProject { session.execute(SaveProjectCommand(session.projects)) }
            return OpResult.Ok()
        }
    }

    val all: List<Operation<*>> = listOf(saveScene, saveProject)
}
