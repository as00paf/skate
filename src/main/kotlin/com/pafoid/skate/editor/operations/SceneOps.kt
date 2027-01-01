package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.CreateSceneCommand
import com.pafoid.skate.editor.commands.project.DeleteSceneCommand
import com.pafoid.skate.editor.commands.project.DuplicateSceneAsTestCommand
import com.pafoid.skate.editor.commands.project.OpenSceneFileCommand
import com.pafoid.skate.editor.commands.project.ProjectSceneList
import com.pafoid.skate.editor.commands.project.RenameSceneCommand
import com.pafoid.skate.editor.commands.project.SaveSceneAsCommand
import com.pafoid.skate.editor.commands.project.SaveSceneCommand
import com.pafoid.skate.editor.commands.project.SetSceneTestFlagCommand
import com.pafoid.skate.editor.commands.project.TestScenes
import com.pafoid.skate.editor.commands.project.changeSceneList
import com.pafoid.skate.editor.commands.project.sceneFileOf
import com.pafoid.skate.editor.commands.terrain.ClearTrailsCommand
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.utils.isValidFolderName
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

fun isValidSceneName(name: String): Boolean = name.isNotBlank() && isValidFolderName("$name.scene")

object SceneOps {
    private val sceneParam = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")

    data class Create(val name: String? = null)

    val create = object : Operation<Create>(
        "scene.create",
        "Creates a scene file in the project's scenes folder, adds it to the project's scene list and opens it",
        OpKind.FILE,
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
                name, scenesDir.path, session.engine.eventSystem, sceneManager, session.projects,
            )
            session.execute(command)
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
            if (args.newName.isBlank() || args.newName == scene.name) return OpResult.Ok()
            if (scene.prefabSource != null) throw OpFailure("Rename is not available for a prefab: rename its .prefab file")
            checkSceneName(args.newName)
            val sceneManager = session.engine.sceneManager
            val events = session.engine.eventSystem
            val rename = RenameSceneCommand(scene, args.newName, session.projects, sceneManager, events)
            session.disk.writeScene(scene) {
                session.execute(rename)
                session.finishHeadlessWrites(listOf(scene))
            }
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

    data class SaveAs(
        val name: String,
        val path: String,
        val scene: Scene? = null,
        val test: Boolean? = null,
        val overwrite: Boolean = false,
    )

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
            OpParam(
                "overwrite", OpParamType.BOOL, required = false,
                doc = "Replace a file that already exists (default false: the save is refused)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) = SaveAs(
            args.string("scene"), args.string("path"),
            test = args.optBool("test"), overwrite = args.bool("overwrite", false),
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
            val engine = session.engine
            if (!args.overwrite && engine.sceneManager.isTaken(file, scene)) {
                throw OpFailure("${file.path} already exists: choose another path, or set overwrite to replace it")
            }
            val toOwnFile = file.absoluteFile.normalize() == scene.sourceFile
            session.disk.writeScene(scene, overwrite = args.overwrite || !toOwnFile) {
                session.execute(SaveSceneAsCommand(scene, file.path, engine.sceneManager, engine.logger))
                session.finishHeadlessWrites(listOf(scene))
                if (inScenes) session.projects.changeSceneList { ProjectSceneList.add(it, file) }
                if (args.test != null && TestScenes.isTest(project, file) != args.test) {
                    session.execute(SetSceneTestFlagCommand(session.projects, file, args.test))
                }
            }
            return OpResult.Ok(JsonPrimitive(scene.name))
        }
    }

    data class DuplicateAsTest(val name: String, val scene: Scene? = null, val open: Boolean = true)

    val duplicateAsTest = object : Operation<DuplicateAsTest>(
        "scene.duplicateAsTest",
        "Saves an open scene and copies its file as <name>_Test, listed in the project and flagged as a test scene " +
            "(exports leave it out), and opens the copy: later calls edit it under the returned scene name",
        OpKind.FILE, listOf(sceneParam),
    ) {
        override fun parse(args: OpArgs) = DuplicateAsTest(args.string("scene"))
        override fun run(session: EditorSession, args: DuplicateAsTest): OpResult {
            val scene = args.scene ?: session.scene(args.name)
            if (scene.prefabSource != null) throw OpFailure("Duplicate as test is not available for a prefab")
            val project = session.project
            val file = sceneFileOf(project, scene)
            if (!ProjectSceneList.lists(project, file)) {
                throw OpFailure("Scene '${scene.name}' is not in the project's scene list")
            }
            val command = DuplicateSceneAsTestCommand(session.projects, file, session.engine.serializer.json)
            session.disk.writeScene(scene) {
                session.execute(SaveSceneCommand(scene, session.projects, session.engine.sceneManager))
                session.finishWrites(listOf(scene))
                if (!file.exists()) throw OpFailure("Scene '${scene.name}' has no file to copy")
                session.execute(command)
            }
            val copy = command.copy ?: throw OpFailure("Scene '${scene.name}' was not copied")
            val name = if (args.open) session.sceneRef(open(session, copy)) else copy.nameWithoutExtension
            return OpResult.Ok(buildJsonObject { put("scene", name); put("file", copy.path) })
        }

        private fun open(session: EditorSession, file: File): Scene {
            val decoded = OpenSceneFileCommand.decode(file, session.engine.serializer)
            val scene = decoded.getOrNull()
                ?: throw OpFailure("Could not open ${file.path}: ${decoded.exceptionOrNull()?.message ?: "no scene"}")
            session.engine.sceneManager.openScene(scene)
            return scene
        }
    }

    data class ClearMeshTrails(val name: String = "", val scene: Scene? = null)

    val clearMeshTrails = object : Operation<ClearMeshTrails>(
        "scene.clearMeshTrails",
        "Clears the trails (ruts, footprints) of every mesh with receiveTrails in a scene; " +
            "terrain.clearTrails clears a terrain's",
        OpKind.EDIT, listOf(sceneParam),
    ) {
        override fun parse(args: OpArgs) = ClearMeshTrails(args.string("scene"))
        override fun run(session: EditorSession, args: ClearMeshTrails): OpResult {
            val scene = args.scene ?: session.scene(args.name)
            val command = ClearTrailsCommand(scene.meshTrails.store, scene.name)
            if (!command.isNoOp) session.execute(command)
            return OpResult.Ok(buildJsonObject { put("changed", !command.isNoOp) })
        }
    }

    val all: List<Operation<*>> = listOf(create, rename, delete, saveAs, duplicateAsTest, clearMeshTrails)

    private fun checkSceneName(name: String) {
        if (!isValidSceneName(name)) {
            throw OpFailure(
                "Invalid scene name '$name': it must not be empty, contain < > : \" / \\ | ? * " +
                    "or be a Windows device name such as CON",
            )
        }
    }

    private fun freeSceneName(scenesDir: File): String =
        generateSequence(1) { it + 1 }.map { "NewScene_$it" }.first { !File(scenesDir, "$it.scene").exists() }
}
