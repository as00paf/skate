package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.editor.systems.PreparedProject
import com.pafoid.skate.editor.systems.ProjectManager
import java.io.File

class OpenProjectFileCommand(
    private val projectManager: ProjectManager,
    private val projectFile: File,
    private val prepared: PreparedProject? = null,
) : Command, DropsRedo {
    override val opKind: OpKind get() = OpKind.FILE
    override val errorTitleKey = "error.open_project.title"

    private var executeSucceeded = false

    override fun execute() {
        executeSucceeded = projectManager.openProjectFile(projectFile, prepared)
    }

    override fun undo() {
        projectManager.closeProject()
    }

    override fun getTargetName(): String = projectFile.name

    override fun wasSuccessful(): Boolean = executeSucceeded
    override fun getFailureReason(): String? = projectManager.lastError
}
