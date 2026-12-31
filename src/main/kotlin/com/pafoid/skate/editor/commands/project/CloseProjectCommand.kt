package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.project.Project

class CloseProjectCommand(
    private val projectManager: ProjectManager
) : Command, DropsRedo {
    override val opKind: OpKind get() = OpKind.FILE

    var backup: Project? = null

    override fun execute() {
        backup = projectManager.currentProject
        projectManager.closeProject()
    }

    override fun undo() {
        backup?.let { projectManager.openProject(it) }
    }

    override fun getTargetName(): String = backup?.name.orEmpty()
}
