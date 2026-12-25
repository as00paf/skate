package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ValidationReport
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.editor.operations.findProjectFile
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.editor.operations.validateProject
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

object TestProjects {
    fun create(name: String, dir: File, settings: NewProjectSettings = NewProjectSettings(EmptyTemplate.ID)): File =
        projectFile(call(CliCommand.Create(name, dir.path, settings)))

    fun sample(id: String, dir: File): File = projectFile(call(CliCommand.Sample(dir.path, id)))

    fun call(command: CliCommand): JsonObject = open(command).use { it.invoke() }

    private fun open(command: CliCommand): Opened {
        val call = command.operationCall() ?: error("$command is not an alias")
        val session = call.project?.let { headlessEditorSession(File(it)) { _, _ -> } } ?: emptyHeadlessEditorSession { _, _ -> }
        return Opened(call, session)
    }

    private class Opened(private val call: OperationCall, private val session: EditorSession) : AutoCloseable {
        private fun operation() = checkNotNull(EditorOperations.find(call.op)) { "No operation ${call.op}" }

        fun invoke(): JsonObject = when (val r = operation().invoke(session, call.args)) {
            is OpResult.Ok -> r.data.jsonObject.also {
                if (session.projects.hasProject() && session.hasChanges) session.save()
            }
            is OpResult.Failed -> throw OpFailure(r.message)
        }

        override fun close() = session.close()
    }

    fun run(project: File, scene: String? = null, frames: Int = 2, dt: Float = 0.016f): JsonObject =
        call(CliCommand.Run(project.path, scene, frames, dt))

    fun validate(project: File): ValidationReport = validateProject(findProjectFile(project))

    fun scenes(project: File): List<Scene> {
        val projects = ProjectManager(Engine(referenceOnlyAssets = true))
        val prepared = projects.prepareProject(findProjectFile(project)) ?: error(projects.lastError ?: "Could not read $project")
        return prepared.scenes.scenes
    }

    private fun projectFile(result: JsonObject) = File(result.getValue("projectFile").jsonPrimitive.content)
}
