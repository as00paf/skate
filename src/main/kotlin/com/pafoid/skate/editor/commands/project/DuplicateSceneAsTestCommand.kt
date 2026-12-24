package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.engine.project.Project
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File

class DuplicateSceneAsTestCommand(
    private val project: Project,
    private val source: File,
    private val json: Json,
) : Command, KeepsChangedFiles {
    private var edits: FileEdits? = null
    private var before: ProjectSceneList.State? = null

    var copy: File? = null
        private set

    override val keptFiles: List<File> get() = edits?.keptFiles.orEmpty()

    override fun execute() {
        if (edits?.isStillKept == true) return
        val dir = source.absoluteFile.parentFile
        val base = source.nameWithoutExtension
        val target = generateSequence(1) { it + 1 }
            .map { File(dir, if (it == 1) "${base}_Test.scene" else "${base}_Test$it.scene") }
            .first { !it.exists() }
        target.writeText(renamed(source.readText(), target.nameWithoutExtension))
        SceneFileMoves.copyFoliage(source, target)
        before = ProjectSceneList.State.of(project)
        ProjectSceneList.add(project, target)
        TestScenes.setTest(project, target, true)
        copy = target
        edits = FileEdits.created(target)
    }

    private fun renamed(scene: String, name: String): String {
        val root = json.parseToJsonElement(scene).jsonObject
        return json.encodeToString(JsonObject.serializer(), JsonObject(root + (NAME_FIELD to JsonPrimitive(name))))
    }

    override fun undo() {
        if (copy == null || edits?.undo() != true) return
        before?.restore(project)
        copy = null
    }

    override fun getDisplayName(): String = "Duplicate Scene as Test"
    override fun getTargetName(): String? = source.nameWithoutExtension
}

private const val NAME_FIELD = "sceneName"
