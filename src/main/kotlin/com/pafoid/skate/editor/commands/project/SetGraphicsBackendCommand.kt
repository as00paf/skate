package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.rhi.GraphicsBackend

class SetGraphicsBackendCommand(private val project: Project, private val backend: GraphicsBackend) : Command {
    private val before = project.graphicsBackend

    val isNoOp: Boolean get() = before == backend

    override fun execute() {
        project.graphicsBackend = backend
    }

    override fun undo() {
        project.graphicsBackend = before
    }

    override fun getDisplayName(): String = "Set Graphics Backend"
    override fun getTargetName(): String = project.name
}
