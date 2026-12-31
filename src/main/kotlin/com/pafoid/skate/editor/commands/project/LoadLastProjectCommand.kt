package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.PreparedProject
import com.pafoid.skate.editor.systems.ProjectManager
import java.io.File

class LoadLastProjectCommand(
    private val projectManager: ProjectManager,
    private val settingsManager: EditorSettingsManager,
    private val prepared: PreparedProject? = null,
    private val projectFile: File? = null,
) : Command, DropsRedo {
    override val opKind: OpKind get() = OpKind.FILE
    override val errorTitleKey = "error.open_project.title"

    private var executeSucceeded = false

    override fun execute() {
        executeSucceeded = (projectFile ?: settingsManager.lastProjectFile())?.let { projectManager.openProjectFile(it, prepared) } ?: true
    }

    override fun undo() {
        projectManager.closeProject()
    }

    override fun getTargetName(): String? = null

    override fun wasSuccessful(): Boolean = executeSucceeded
    override fun getFailureReason(): String? = projectManager.lastError
}
