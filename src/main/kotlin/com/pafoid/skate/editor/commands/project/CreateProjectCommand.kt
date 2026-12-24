package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.project.NewProject
import com.pafoid.skate.editor.systems.PreparedProject
import com.pafoid.skate.editor.systems.ProjectManager
import java.io.File

class CreateProjectCommand(
    private val event: NewProject,
    private val projectManager: ProjectManager,
    private val preparedDir: File? = null,
    private val prepared: PreparedProject? = null,
) : ExecuteOnlyCommand, DropsRedo, ReportsFailure {
    override val errorTitleKey = "error.create_project.title"

    private var executeSucceeded = false
    private var failureReason: String? = null

    override fun execute() {
        val result = prepared?.let(projectManager::openCreatedProject)
            ?: projectManager.createProject(event.name, File(event.folderPath), event.settings, preparedDir)
        executeSucceeded = result.isSuccess
        failureReason = result.exceptionOrNull()?.message
    }

    override fun undo() = Unit

    override fun getDisplayName(): String = "Create Project"
    override fun getTargetName(): String = event.name

    override fun wasSuccessful(): Boolean = executeSucceeded

    override fun getFailureReason(): String? = failureReason
}
