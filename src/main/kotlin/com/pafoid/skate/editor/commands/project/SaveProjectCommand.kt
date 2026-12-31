package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.project.Project

class SaveProjectCommand(
    private val projectManager: ProjectManager
) : Command {
    override val opKind: OpKind get() = OpKind.FILE
    override val errorTitleKey = "error.save_project.title"

    var backup: Project? = null
    private var saved = false

    override fun execute() {
        backup = projectManager.currentProject
        saved = projectManager.saveProject()
    }

    override fun wasSuccessful(): Boolean = saved
    override fun getFailureReason(): String? = projectManager.lastError

    override fun undo() {
        backup?.let {
            projectManager.closeProject()
            projectManager.openProject(it)
        }
    }

    override fun getTargetName(): String? = backup?.name
}
