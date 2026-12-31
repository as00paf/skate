package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.editor.systems.ProjectManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File

class DuplicateSceneAsTestCommand(
    private val projects: ProjectManager,
    private val source: File,
    private val json: Json,
) : Command {
    override val opKind: OpKind get() = OpKind.FILE

    var copy: File? = null
        private set

    override fun execute() {
        val dir = source.absoluteFile.parentFile
        val base = source.nameWithoutExtension
        val target = generateSequence(1) { it + 1 }
            .map { File(dir, if (it == 1) "${base}_Test.scene" else "${base}_Test$it.scene") }
            .first { !it.exists() }
        target.writeText(renamed(source.readText(), target.nameWithoutExtension))
        SceneFileMoves.copyFoliage(source, target)
        projects.changeSceneList {
            ProjectSceneList.add(it, target)
            TestScenes.setTest(it, target, true)
        }
        copy = target
    }

    private fun renamed(scene: String, name: String): String {
        val root = json.parseToJsonElement(scene).jsonObject
        return json.encodeToString(JsonObject.serializer(), JsonObject(root + (NAME_FIELD to JsonPrimitive(name))))
    }

    override fun undo() = Unit

    override fun getTargetName(): String? = source.nameWithoutExtension
}

private const val NAME_FIELD = "sceneName"
