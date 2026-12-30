package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.SaveProjectCommand
import com.pafoid.skate.editor.commands.project.SaveSceneCommand
import com.pafoid.skate.engine.ecs.Scene
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

object SaveOps {
    private val overwriteParam = OpParam(
        "overwrite", OpParamType.BOOL, required = false,
        doc = "Replace the file even when another program changed it since this session read it " +
            "(default false: the save is refused)",
    )

    data class SceneTarget(val name: String, val scene: Scene? = null, val overwrite: Boolean = false)

    val saveScene = object : Operation<SceneTarget>(
        "scene.save", "Writes one open scene (or prefab) to its file", OpKind.FILE,
        listOf(OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name"), overwriteParam),
    ) {
        override fun parse(args: OpArgs) =
            SceneTarget(args.string("scene"), overwrite = args.bool("overwrite", false))
        override fun run(session: EditorSession, args: SceneTarget): OpResult {
            val scene = args.scene ?: session.scene(args.name)
            session.disk.writeScene(scene, args.overwrite) {
                session.execute(SaveSceneCommand(scene, session.projects, session.engine.sceneManager))
                session.finishHeadlessWrites(listOf(scene))
            }
            return OpResult.Ok()
        }
    }

    data class ProjectTarget(val overwrite: Boolean = false)

    val saveProject = object : Operation<ProjectTarget>(
        "project.save", "Writes the project file (settings, scene list); scenes are saved with scene.save", OpKind.FILE,
        listOf(overwriteParam),
    ) {
        override fun parse(args: OpArgs) = ProjectTarget(args.bool("overwrite", false))
        override fun run(session: EditorSession, args: ProjectTarget): OpResult {
            session.disk.writeProject(args.overwrite) { session.execute(SaveProjectCommand(session.projects)) }
            return OpResult.Ok()
        }
    }

    data class Reload(val name: String)

    val reloadScene = object : Operation<Reload>(
        "scene.reload",
        "Loads an open scene (or prefab) again from its file, as another program saved it; the session's " +
            "unsaved changes to the scene are lost, and undo cannot bring them back",
        OpKind.FILE,
        listOf(OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")),
    ) {
        override fun parse(args: OpArgs) = Reload(args.string("scene"))
        override fun run(session: EditorSession, args: Reload): OpResult {
            session.disk.load(session.scene(args.name))
            return OpResult.Ok()
        }
    }

    val reloadProject = object : Operation<Unit>(
        "project.reload",
        "Loads the project file again, as another program saved it, and opens the scenes it added; the session's " +
            "unsaved project settings are lost. Open scenes stay as they are (scene.reload)",
        OpKind.FILE,
    ) {
        override fun parse(args: OpArgs) = Unit
        override fun run(session: EditorSession, args: Unit): OpResult {
            val listed = session.project.scenesPath.toSet()
            session.disk.loadProject()
            val open = session.scenes.mapNotNull { it.sourceFile }
            val added = session.project.scenesPath.filter { it !in listed }
            val missing = added.filter { File(it).absoluteFile.normalize() !in open }
            val result = buildJsonObject {
                put("scenes", JsonArray(session.scenes.map { JsonPrimitive(session.sceneRef(it)) }))
                if (missing.isNotEmpty()) put("notOpened", JsonArray(missing.map(::JsonPrimitive)))
            }
            return OpResult.Ok(result, hasErrors = missing.isNotEmpty())
        }
    }

    val all: List<Operation<*>> = listOf(saveScene, saveProject, reloadScene, reloadProject)
}
