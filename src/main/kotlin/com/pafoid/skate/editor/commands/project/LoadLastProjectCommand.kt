package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.PreparedProject
import com.pafoid.skate.editor.systems.ProjectManager
import java.io.File

class LoadLastProjectCommand(
    private val projectManager: ProjectManager,
    private val settingsManager: EditorSettingsManager,
    private val prepared: PreparedProject? = null,
    private val projectFile: File? = null,
) : ExecuteOnlyCommand, DropsRedo, ReportsFailure {
    override val errorTitleKey = "error.open_project.title"

    private var executeSucceeded = false

    override fun execute() {
        executeSucceeded = (projectFile ?: settingsManager.lastProjectFile())?.let { projectManager.openProjectFile(it, prepared) } ?: true
    }

    override fun undo() {
        projectManager.closeProject()
    }

    override fun getDisplayName(): String = "Load Last Project"
    override fun getTargetName(): String? = null

    override fun wasSuccessful(): Boolean = executeSucceeded
    override fun getFailureReason(): String? = projectManager.lastError
}
