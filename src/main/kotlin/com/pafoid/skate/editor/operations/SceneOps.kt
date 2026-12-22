package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.CreateSceneCommand
import com.pafoid.skate.editor.commands.project.DeleteSceneCommand
import com.pafoid.skate.editor.commands.project.DuplicateSceneAsTestCommand
import com.pafoid.skate.editor.commands.project.ProjectSceneList
import com.pafoid.skate.editor.commands.project.RenameSceneCommand
import com.pafoid.skate.editor.commands.project.SaveSceneAsCommand
import com.pafoid.skate.editor.commands.project.SaveSceneCommand
import com.pafoid.skate.editor.commands.project.SetSceneTestFlagCommand
import com.pafoid.skate.editor.commands.project.TestScenes
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.Scene
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

/**
 * Creating, renaming, deleting and saving scenes as another file. The editor passes the scene it acts on (a prefab
 * tab may share a scene's name); the tools address it by name.
 */
object SceneOps {
    private val sceneParam = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")

    /** [name] null: the first free `NewScene_<n>` in the project's scenes folder. */
    data class Create(val name: String? = null)

    val create = object : Operation<Create>(
        "scene.create",
        "Creates a scene file in the project's scenes folder, adds it to the project's scene list and opens it",
        OpKind.EDIT,
        listOf(OpParam("name", OpParamType.STRING, required = false, doc = "Scene name; default NewScene_<n>")),
    ) {
        override fun parse(args: OpArgs) = Create(args.optString("name"))
        override fun run(session: EditorSession, args: Create): OpResult {
            val projectDir = session.projects.getProjectDirectory() ?: throw OpFailure("Cannot create a scene: no project directory")
            val scenesDir = ProjectLayout.scenesDir(projectDir).apply { mkdirs() }
            val name = args.name?.also { checkSceneName(it) } ?: freeSceneName(scenesDir)
            if (File(scenesDir, "$name.scene").exists()) throw OpFailure("Scene file $name.scene already exists")
            val sceneManager = session.engine.sceneManager
            val command = CreateSceneCommand(
                name, scenesDir.path, session.engine.eventSystem, sceneManager, session.project,
            )
            session.execute(command)
            // The editor opens the new scene when it hears SceneAction.Created; a headless session has no listener.
            command.scene?.takeIf { it !in sceneManager.openScenes }?.let { sceneManager.openScene(it) }
            return OpResult.Ok(buildJsonObject { put("scene", name); put("file", command.sceneFile.path) })
        }
    }

    data class Rename(val name: String, val newName: String, val scene: Scene? = null)

    val rename = object : Operation<Rename>(
        "scene.rename", "Renames an open scene, its file and its entry in the project's scene list", OpKind.EDIT,
        listOf(sceneParam, OpParam("newName", OpParamType.STRING, required = true, doc = "New scene name")),
    ) {
        override fun parse(args: OpArgs) = Rename(args.string("scene"), args.string("newName"))
        override fun run(session: EditorSession, args: Rename): OpResult {
            val scene = args.scene ?: session.scene(args.name)
            val oldName = scene.name
            if (args.newName.isBlank() || args.newName == oldName) return OpResult.Ok()
            // A prefab stage is named after its .prefab; renaming would also save the stage to it.
            if (scene.prefabSource != null) throw OpFailure("Rename is not available for a prefab: rename its .prefab file")
            checkSceneName(args.newName)
            val sceneManager = session.engine.sceneManager
            session.execute(RenameSceneCommand(scene, args.newName, oldName, session.projects, sceneManager, session.engine.eventSystem))
            return OpResult.Ok(JsonPrimitive(args.newName))
        }
    }

    data class Delete(val name: String, val scene: Scene? = null)

    val delete = object : Operation<Delete>(
        "scene.delete",
        "Deletes an open scene, its file and its entry in the project's scene list (not the last open scene)",
        OpKind.FILE, listOf(sceneParam),
    ) {
        override fun parse(args: OpArgs) = Delete(args.string("scene"))
        override fun run(session: EditorSession, args: Delete): OpResult {
            val scene = args.scene ?: session.scene(args.name)
            val sceneManager = session.engine.sceneManager
            if (sceneManager.openScenes.size <= 1) throw OpFailure("Cannot delete the last remaining scene")
            session.execute(DeleteSceneCommand(scene, session.projects, sceneManager, session.engine.logger))
            return OpResult.Ok()
        }
    }

    /** [path] is the new `.scene` file; the scene takes its name. */
    data class SaveAs(val name: String, val path: String, val scene: Scene? = null, val test: Boolean? = null)

    val saveAs = object : Operation<SaveAs>(
        "scene.saveAs",
        "Writes an open scene to another .scene file and renames the scene after it; " +
            "a file in the scenes folder joins the project's scene list; " +
            "test flags it as a test scene, which exports leave out",
        OpKind.FILE,
        listOf(
            sceneParam,
            OpParam(
                "path", OpParamType.PATH, required = true,
                doc = "Target .scene file; a relative path is in the project folder",
            ),
            OpParam(
                "test", OpParamType.BOOL, required = false,
                doc = "Flag the new scene file as a test scene (needs a file in the scenes folder)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) = SaveAs(
            args.string("scene"), args.string("path"), test = args.optBool("test"),
        )
        override fun run(session: EditorSession, args: SaveAs): OpResult {
            val scene = args.scene ?: session.scene(args.name)
            if (scene.prefabSource != null) throw OpFailure("Save As is not available for a prefab: Save writes its .prefab")
            val target = File(args.path)
                .let { if (it.isAbsolute) it else File(session.projectFile.parentFile, it.path) }.normalize()
            if (target.extension == "prefab" || target.name.endsWith(".prefab.scene")) {
                throw OpFailure("Save As writes scenes: prefab.create writes an entity as a .prefab")
            }
            val file = if (target.extension == "scene") target else File(target.path + ".scene")
            val project = session.project
            val inScenes = file.absoluteFile.normalize() ==
                ProjectSceneList.sceneFile(project, file.nameWithoutExtension)
            if (args.test != null && !inScenes) {
                throw OpFailure("A test scene is a scene of the project: save it to ${ProjectLayout.SCENES_DIR}/")
            }
            file.absoluteFile.parentFile?.mkdirs()
            val engine = session.engine
            session.execute(SaveSceneAsCommand(scene, file.path, engine.serializer, engine.logger, engine.eventSystem))
            // The editor writes scenes to the scenes folder: a copy elsewhere is not a scene of the project.
            if (inScenes && !ProjectSceneList.lists(project, file)) {
                ProjectSceneList.add(project, file)
                session.projects.isProjectDirty = true
            }
            if (args.test != null && TestScenes.isTest(project, file) != args.test) {
                session.execute(SetSceneTestFlagCommand(project, file, args.test))
                session.projects.isProjectDirty = true
            }
            return OpResult.Ok(JsonPrimitive(scene.name))
        }
    }

    data class DuplicateAsTest(val name: String, val scene: Scene? = null)

    val duplicateAsTest = object : Operation<DuplicateAsTest>(
        "scene.duplicateAsTest",
        "Saves an open scene and copies its file as <name>_Test, listed in the project and flagged as a test scene " +
            "(exports leave it out); returns the copy's file",
        OpKind.FILE, listOf(sceneParam),
    ) {
        override fun parse(args: OpArgs) = DuplicateAsTest(args.string("scene"))
        override fun run(session: EditorSession, args: DuplicateAsTest): OpResult {
            val scene = args.scene ?: session.scene(args.name)
            if (scene.prefabSource != null) throw OpFailure("Duplicate as test is not available for a prefab")
            val project = session.project
            val file = ProjectSceneList.sceneFile(project, scene.name)
            if (!ProjectSceneList.lists(project, file)) {
                throw OpFailure("Scene '${scene.name}' is not in the project's scene list")
            }
            session.execute(SaveSceneCommand(scene, session.projects, session.engine.sceneManager))
            if (!file.exists()) throw OpFailure("Scene '${scene.name}' has no file to copy")
            val command = DuplicateSceneAsTestCommand(project, file)
            session.execute(command)
            session.projects.isProjectDirty = true
            return OpResult.Ok(JsonPrimitive(command.copy?.path))
        }
    }

    val all: List<Operation<*>> = listOf(create, rename, delete, saveAs, duplicateAsTest)

    private fun checkSceneName(name: String) {
        if (name.isBlank() || name.any { it in "/\\:*?\"<>|" }) throw OpFailure("Invalid scene name '$name'")
    }

    private fun freeSceneName(scenesDir: File): String =
        generateSequence(1) { it + 1 }.map { "NewScene_$it" }.first { !File(scenesDir, "$it.scene").exists() }
}
