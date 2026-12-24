package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.project.Project
import java.io.File

class AddProjectSceneCommand(
    private val project: Project,
    private val file: File,
    private val test: Boolean?,
) : Command {
    private val wasListed = ProjectSceneList.lists(project, file)
    private val wasTest = TestScenes.isTest(project, file)

    val isNoOp: Boolean get() = wasListed && (test == null || test == wasTest)

    override fun execute() {
        ProjectSceneList.add(project, file)
        test?.let { TestScenes.setTest(project, file, it) }
    }

    override fun undo() {
        if (!wasListed) ProjectSceneList.remove(project, file)
        TestScenes.setTest(project, file, wasTest)
    }

    override fun getDisplayName(): String = "Add Scene to Project"
    override fun getTargetName(): String = file.nameWithoutExtension
}
