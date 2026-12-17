package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.SaveProjectCommand
import com.pafoid.skate.editor.commands.project.SaveSceneCommand
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene

/**
 * Saving one scene or the project file, as the editor's Save buttons do. The tools' `save` writes everything
 * through [EditorSession.save].
 */
object SaveOps {
    /** [scene] is the editor's own tab (a prefab tab may share a name); tools address the scene by [name]. */
    data class SceneTarget(val name: String, val scene: Scene? = null)

    val saveScene = object : Operation<SceneTarget>(
        "scene.save", "Writes one open scene (or prefab) to its file", OpKind.FILE,
        listOf(OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")),
    ) {
        override fun parse(args: OpArgs) = SceneTarget(args.string("scene"))
        override fun run(session: EditorSession, args: SceneTarget): OpResult {
            val scene = args.scene ?: session.scene(args.name)
            session.execute(SaveSceneCommand(scene, session.projects, session.engine.sceneManager))
            return OpResult.Ok()
        }
    }

    val saveProject = object : Operation<Unit>(
        "project.save", "Writes the project file (settings, scene list); scenes are saved with scene.save", OpKind.FILE,
    ) {
        override fun parse(args: OpArgs) = Unit
        override fun run(session: EditorSession, args: Unit): OpResult {
            session.execute(SaveProjectCommand(session.projects))
            return OpResult.Ok()
        }
    }

    val all: List<Operation<*>> = listOf(saveScene, saveProject)
}

/**
 * The editor's entry point: runs [args] through the typed [Operation.run] and turns a reported failure into
 * [OpResult.Failed], so a handler never throws into the event bus. The failure is already shown by the command
 * ([com.pafoid.skate.editor.commands.ReportsFailure]) or logged here.
 */
fun <A> Operation<A>.runInEditor(session: EditorSession, args: A): OpResult = try {
    run(session, args)
} catch (e: OpFailure) {
    session.engine.logger.log("$id: ${e.message}", LogLevel.WARN)
    OpResult.Failed(e.message.orEmpty())
}
